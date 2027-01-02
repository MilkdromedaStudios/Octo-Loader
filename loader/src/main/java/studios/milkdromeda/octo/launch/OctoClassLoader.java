package studios.milkdromeda.octo.launch;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.objectweb.asm.ClassReader;

import studios.milkdromeda.octo.mod.ModSource;
import studios.milkdromeda.octo.rebuild.ClassRestorer;
import studios.milkdromeda.octo.report.LoadingReport;
import studios.milkdromeda.octo.runtime.LoadedMod;
import studios.milkdromeda.octo.transform.MemberIndex;
import studios.milkdromeda.octo.transform.PhantomClasses;
import studios.milkdromeda.octo.transform.Probes;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.TransformPipeline;
import studios.milkdromeda.octo.transform.OpenedLists;
import studios.milkdromeda.octo.transform.Transformer;
import studios.milkdromeda.octo.transform.bridge.BridgeRelease;
import studios.milkdromeda.octo.transform.Weaver;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * The class loader the game and every mod run inside.
 *
 * <p>It is parent-last, because a mod's classes have to be able to shadow what
 * is on the system class path, and because each mod's classes need to pass
 * through that mod's own transformer pipeline on the way in — a 1.7.10 mod and
 * a current one are loaded from the same folder by the same loader, but only
 * one of them gets remapped.
 *
 * <p>The exceptions are the loader itself and the four ecosystems' APIs, which
 * are delegated to the parent so that every mod shares one
 * {@code FabricLoader}, one {@code ModList}, and one runtime.
 */
public final class OctoClassLoader extends URLClassLoader implements Probes.StandIns {
    private static final OctoLog LOG = OctoLog.of(OctoClassLoader.class);

    static {
        registerAsParallelCapable();
    }

    /** Packages that must resolve to the single copy the loader holds. */
    private static final List<String> PARENT_FIRST_PREFIXES = List.of(
            "java.", "javax.", "jdk.", "sun.", "com.sun.", "org.w3c.", "org.xml.",
            "studios.milkdromeda.octo.",
            "net.fabricmc.api.", "net.fabricmc.loader.",
            "org.quiltmc.loader.", "org.quiltmc.qsl.base.api.entrypoint.",
            "net.minecraftforge.fml.", "net.minecraftforge.eventbus.", "net.minecraftforge.api.distmarker.",
            "net.minecraftforge.forgespi.",
            "net.neoforged.fml.", "net.neoforged.bus.", "net.neoforged.api.distmarker.",
            "net.neoforged.neoforgespi.",
            // Maven's version types, because Forge returns them from IModInfo and
            // mods cast between them: two copies is worse than none.
            "org.apache.maven.artifact.versioning.",
            // Mixin has to be the loader's single copy: the transformer that
            // applies a mod's mixins and the annotations that mod was compiled
            // against must be the same classes, or nothing matches.
            "org.spongepowered.asm.", "org.spongepowered.include.", "com.llamalad7.mixinextras.",
            "org.objectweb.asm.", "com.google.gson.", "com.electronwill.nightconfig.");

    /** Loaded from the parent even though they sit under a parent-first prefix. */
    private static final Set<String> PARENT_LAST_EXCEPTIONS = Set.of();

    private final Map<String, TransformPipeline> pipelinesByJar = new ConcurrentHashMap<>();
    private final Map<String, LoadedMod> modsByJar = Collections.synchronizedMap(new LinkedHashMap<>());
    /** Which class path entry has which file, so a lookup is not a search of every jar. */
    private final ClassPathIndex index = new ClassPathIndex();
    /** The mod and the pipeline of each entry that has one, by the entry itself. */
    private final Map<ClassPathIndex.Source, LoadedMod> modsBySource = new ConcurrentHashMap<>();
    private final Map<ClassPathIndex.Source, TransformPipeline> pipelinesBySource = new ConcurrentHashMap<>();
    /**
     * Whether a class is on the path, for the names already asked about. The
     * question is put for every class every translated class mentions, and the
     * path does not change between two askings; when it does, this is emptied.
     */
    private final Map<String, Boolean> existence = new ConcurrentHashMap<>();
    /**
     * Classes already through the transformers, waiting to be defined. Mixin
     * reads a class before the JVM asks for it, and both must be given the same
     * bytes; kept, the second asking costs nothing and cannot differ from the
     * first. Softly held, since a class mixin only ever reads is never claimed.
     */
    private final Map<String, SoftReference<byte[]>> prepared = new ConcurrentHashMap<>();
    private final Map<String, byte[]> phantomCache = new ConcurrentHashMap<>();
    private final PhantomClasses phantoms;
    private final TransformPipeline gamePipeline;
    private final LaunchContext.CompatOptions compat;
    private final LoadingReport report;
    /** Rewrites that apply to everything — the game included — after each mod's own. */
    private volatile TransformPipeline globalPipeline = TransformPipeline.empty();
    /** Mixin, which runs last and is deliberately not part of what mixin itself reads. */
    private volatile Weaver weaver;
    /** Brings back game classes mods from older versions name, before any stand-in is made for them. */
    private volatile ClassRestorer restorer;
    /** What a restored class passes through: it is old code, and gets the same bypass as translated mods. */
    private volatile Transformer restoredRepair;

    public OctoClassLoader(List<URL> urls, ClassLoader parent, TransformPipeline gamePipeline,
            PhantomClasses phantoms, LaunchContext.CompatOptions compat, LoadingReport report) {
        super("octo", urls.toArray(new URL[0]), parent);
        this.gamePipeline = gamePipeline;
        this.phantoms = phantoms;
        this.compat = compat;
        this.report = report;

        for (URL url : urls) {
            try {
                index.add(Path.of(url.toURI()), url);
            } catch (Exception e) {
                LOG.debug("{} is searched rather than indexed: {}", url, e.toString());
                unindexed = true;
            }
        }

        phantoms.useRealClasses(this::rawClassBytes);
    }

    /** Set when something on the path could not be indexed, so the path itself is searched for what the index lacks. */
    private volatile boolean unindexed;

    /** Puts a jar or directory on the class path and in the index. */
    private void attach(Path path) throws IOException {
        URL url = path.toUri().toURL();
        addURL(url);
        index.add(path, url);
        pathChanged();
    }

    /** What was worked out about the path as it stood is no longer known. */
    private void pathChanged() {
        existence.clear();
        prepared.clear();
    }

    private boolean searchesPath() {
        return unindexed || index.isIncomplete();
    }

    @Override
    public URL findResource(String name) {
        ClassPathIndex.Source source = index.find(name);

        if (source != null) {
            URL url = source.resource(name);

            if (url != null) {
                return url;
            }
        }

        return source != null || searchesPath() ? super.findResource(name) : null;
    }

    @Override
    public Enumeration<URL> findResources(String name) throws IOException {
        if (searchesPath()) {
            return super.findResources(name);
        }

        List<URL> urls = new ArrayList<>();

        for (ClassPathIndex.Source source : index.findAll(name)) {
            URL url = source.resource(name);

            if (url != null) {
                urls.add(url);
            }
        }

        return Collections.enumeration(urls);
    }

    /**
     * Attaches some of a library's classes, as part of the mod it is for.
     *
     * @param part  what to call them, since the rest of the jar may go elsewhere on the path
     * @param names which of the jar's files they are
     */
    public void addPart(Path jar, LoadedMod owner, String part, java.util.function.Predicate<String> names) {
        Path path = jar.toAbsolutePath().normalize();

        try {
            ClassPathIndex.Source source = index.add(path, path.toUri().toURL(), "#" + part, names);

            if (source != null) {
                modsBySource.put(source, owner);
            }

            pathChanged();
            LOG.debug("added the {} of {} to the class path", part, path.getFileName());
        } catch (IOException e) {
            LOG.error("could not add the {} of {} to the class path: {}", part, path, e.toString());
        }
    }

    /** Whether a class of this name is among Octo's own, which the loader itself runs on. */
    public boolean runsOn(String internalName) {
        ClassLoader parent = getParent();
        return parent != null && parent.getResource(internalName + ".class") != null;
    }

    /** Whether Octo carries a class of this name itself, among its own classes or the ones it provides. */
    public boolean carries(String internalName) {
        ClassLoader parent = getParent();
        return parent != null && (runsOn(internalName)
                || parent.getResource(PROVIDED + internalName + ".bin") != null
                || parent.getResource(PROVIDED_SINCE + internalName + ".bin") != null);
    }

    /** Attaches a mod's jar and the pipeline its classes must pass through. */
    public void addMod(LoadedMod mod, TransformPipeline pipeline) {
        Path path = mod.effectivePath().toAbsolutePath().normalize();

        try {
            attach(path);
        } catch (IOException e) {
            LOG.error("could not add {} to the class path: {}", path, e.toString());
            return;
        }

        own(path, mod, pipeline);
    }

    private void own(Path path, LoadedMod mod, TransformPipeline pipeline) {
        String key = key(path);
        ClassPathIndex.Source source = index.sourceOf(path);

        if (mod != null) {
            modsByJar.put(key, mod);

            if (source != null) {
                modsBySource.put(source, mod);
            }
        }

        if (!pipeline.isEmpty()) {
            pipelinesByJar.put(key, pipeline);

            if (source != null) {
                pipelinesBySource.put(source, pipeline);
            }
        }
    }

    /**
     * Attaches a jar that is not a mod but that a mod needs.
     *
     * <p>Jar-in-jar payloads with no metadata are libraries — Create ships
     * Registrate this way, Fabric API ships a dozen — and they belong on the
     * class path without going anywhere near the mod machinery: there is no
     * metadata to resolve, no entrypoint to construct and no lifecycle to
     * dispatch. They pass through the game pipeline like any other class.
     */
    public void addLibrary(Path jar) {
        addLibrary(jar, null, TransformPipeline.empty());
    }

    /**
     * Attaches a library as part of the mod that bundles it, so whatever is
     * done for that mod's own classes — the bypass for a mod from another
     * version, the guards around its callbacks — is done for the library's.
     */
    public void addLibrary(Path jar, LoadedMod owner, TransformPipeline pipeline) {
        Path path = jar.toAbsolutePath().normalize();

        try {
            attach(path);
            LOG.debug("added the bundled library {} to the class path", path.getFileName());
        } catch (IOException e) {
            LOG.error("could not add the library {} to the class path: {}", path, e.toString());
            return;
        }

        own(path, owner, pipeline);
    }

    /**
     * Adds a rewrite that every class passes through, whichever jar it came from.
     *
     * <p>Access widening and mixin both work this way: they are not a property of
     * the mod being loaded but of the mods that asked for them, and they have to
     * reach the game's own classes, which belong to no mod at all. Order matters —
     * these run after a mod's own translation, so a mod from 2013 is already
     * speaking today's names by the time a mixin tries to match against it.
     */
    public void addGlobalTransformer(Transformer transformer) {
        globalPipeline = globalPipeline.with(transformer);
        prepared.clear();
    }

    /**
     * Installs the mixin weaver, which runs after everything else.
     *
     * <p>It is held apart from the other global rewrites because mixin has to be
     * able to read a class as it stands <em>before</em> mixins are applied — that
     * is what {@link #rawClassBytes} returns — and folding it into the same
     * pipeline would mean asking mixin to weave the class it is in the middle of
     * weaving. It is also the one rewrite that can be asked for a class nothing
     * has, because some of the classes mixin produces exist nowhere else.
     */
    public void installWeaver(Weaver weaver) {
        this.weaver = weaver;
    }

    /**
     * Installs the restorer that adds back game classes a mod from another
     * version names and this one lacks.
     *
     * @param repair what each restored class passes through before it is
     *               defined — the same bypass translated mods get, since a
     *               restored class is old code calling into a new game
     */
    public void installRestorer(ClassRestorer restorer, Transformer repair) {
        this.restoredRepair = repair;
        this.restorer = restorer;
        prepared.clear();
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);

            if (loaded != null) {
                if (resolve) {
                    resolveClass(loaded);
                }

                return loaded;
            }

            if (isParentFirst(name)) {
                try {
                    return super.loadClass(name, resolve);
                } catch (ClassNotFoundException e) {
                    // Octo implements the mod-facing half of four loaders, not the
                    // whole of any of them. What it does not have may still be on
                    // this loader's own path — a loader API library a mod bundles,
                    // or the real NeoForge or Forge API jar — and the real class
                    // beats any stand-in, so that is asked next.
                    try {
                        Class<?> found = findClass(name);

                        if (resolve) {
                            resolveClass(found);
                        }

                        return found;
                    } catch (ClassNotFoundException notHereEither) {
                        // Fall through to the stand-in machinery.
                    }

                    // A mod reaching for a corner none of the bridges covers —
                    // some FML internal, say — used to fail here and take the mod
                    // with it, even though the reference was one the mod would
                    // never have called. Falling through lets the stand-in
                    // machinery answer instead.
                    Class<?> phantom = definePhantom(name, true);

                    if (phantom == null) {
                        throw e;
                    }

                    if (resolve) {
                        resolveClass(phantom);
                    }

                    return phantom;
                }
            }

            try {
                Class<?> found = findClass(name);

                if (resolve) {
                    resolveClass(found);
                }

                return found;
            } catch (ClassNotFoundException e) {
                try {
                    return super.loadClass(name, resolve);
                } catch (ClassNotFoundException parentMissedItToo) {
                    Class<?> phantom = definePhantom(name, true);

                    if (phantom == null) {
                        throw parentMissedItToo;
                    }

                    if (resolve) {
                        resolveClass(phantom);
                    }

                    return phantom;
                }
            }
        }
    }

    private static boolean isParentFirst(String name) {
        if (PARENT_LAST_EXCEPTIONS.contains(name)) {
            return false;
        }

        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }

    /**
     * @param mayInvent whether a loader-API class nobody planned for may be
     *                  declared here. Only true once the parent has been asked
     *                  and come back empty: Octo ships plenty of these classes
     *                  itself, and inventing an empty stand-in for one that
     *                  exists costs the mod the real thing.
     * @return the stand-in for a class nothing on the path has, or {@code null}
     */
    private Class<?> definePhantom(String name, boolean mayInvent) {
        byte[] phantom = phantomFor(name, mayInvent);

        if (phantom == null) {
            return null;
        }

        return defineClass(name, phantom, 0, phantom.length,
                new ProtectionDomain(new CodeSource(null, (Certificate[]) null), null, this, null));
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String path = name.replace('.', '/') + ".class";

        if (!isOnPath(path)) {
            // A name nothing on the path has can still be a class that really
            // exists: mixin invents one for every inner class it moves into a
            // target, and the only copy of it is inside mixin. Asked for first,
            // because a class mixin actually made beats standing in for it.
            Class<?> generated = defineWoven(name);

            if (generated != null) {
                return generated;
            }

            // Loader API the loaders' own jars no longer ship, carried by
            // Octo: the real thing, written to the contract mods built against.
            byte[] provided = providedBytes(name.replace('.', '/'));

            if (provided != null) {
                String internal = name.replace('.', '/');

                // One the game or a loader had is one a mod may have mixed into.
                if (!internal.startsWith("octo/") && !internal.startsWith("studios/")) {
                    provided = weave(provided, internal, TransformContext.of(null, this::classExists));
                }

                return defineClass(name, provided, 0, provided.length);
            }

            // A class the game used to have, from the release the mod was
            // built for: the real thing, where a stand-in could only guess.
            Class<?> restored = defineRestored(name);

            if (restored != null) {
                return restored;
            }

            // Planned stand-ins only. Anything invented on demand waits until
            // loadClass has given the parent its turn.
            Class<?> phantom = definePhantom(name, false);

            if (phantom != null) {
                return phantom;
            }

            throw new ClassNotFoundException(name);
        }

        String internalName = name.replace('.', '/');
        byte[] ready = claimPrepared(internalName);
        Located located;

        try {
            // Already through the transformers for mixin's benefit: only whose
            // it is still has to be known, not its bytes again.
            located = ready != null ? owner(path) : locate(path);
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }

        if (located == null) {
            throw new ClassNotFoundException(name);
        }

        URL jar = located.origin();
        TransformContext context = TransformContext.of(located.mod(), this::classExists);

        if (ready == null) {
            ready = globalPipeline.apply(internalName,
                    located.pipeline().apply(internalName, located.bytes(), context), context);
        }

        byte[] transformed = weave(ready, internalName, context);
        planSuperclass(transformed);

        definePackageFor(name, jar);

        CodeSource codeSource = new CodeSource(jar, (Certificate[]) null);
        return defineClass(name, transformed, 0, transformed.length,
                new ProtectionDomain(codeSource, null, this, null));
    }

    /**
     * Defines a game class this version no longer has, added back from an older
     * release.
     *
     * <p>Only for names a translated mod was seen to reference — the names a
     * stand-in was planned for. The game probing for a class it knows may be
     * absent must keep getting "absent".
     *
     * @return the class, or {@code null} when it is not one to add back
     */
    private Class<?> defineRestored(String name) {
        ClassRestorer current = restorer;
        String internalName = name.replace('.', '/');

        if (current == null || !(phantoms.canGenerate(internalName) || current.isNamedByRestored(internalName))) {
            return null;
        }

        byte[] bytes;

        try {
            bytes = current.restore(internalName);
        } catch (RuntimeException e) {
            LOG.warn("could not add back {}: {}", name, e.toString());
            return null;
        }

        if (bytes == null) {
            return null;
        }

        TransformContext context = TransformContext.of(null, this::classExists);
        Transformer repair = restoredRepair;

        if (repair != null) {
            try {
                bytes = repair.transform(internalName, bytes, context);
            } catch (RuntimeException e) {
                LOG.debug("could not repair the restored {}: {}", name, e.toString());
            }
        }

        bytes = weave(globalPipeline.apply(internalName, bytes, context), internalName, context);
        definePackageFor(name, null);
        return defineClass(name, bytes, 0, bytes.length,
                new ProtectionDomain(new CodeSource(null, (Certificate[]) null), null, this, null));
    }

    /**
     * A class added back from an older release, as it will be defined, for
     * whatever reads classes rather than loading them: a translated class
     * returning one has to be checked against what it is now, not what it was.
     */
    private byte[] restoredBytes(String internalName) {
        ClassRestorer current = restorer;
        Transformer repair = restoredRepair;

        if (current == null || !(phantoms.canGenerate(internalName) || current.isNamedByRestored(internalName))) {
            return null;
        }

        try {
            byte[] bytes = current.restore(internalName);
            return bytes == null || repair == null ? bytes
                    : repair.transform(internalName, bytes, TransformContext.of(null, this::classExists));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A planned stand-in as it will be defined, for the same readers. */
    private byte[] standInBytes(String internalName) {
        if (!compat.stubMissingApi() || !phantoms.canGenerate(internalName)) {
            return null;
        }

        byte[] cached = phantomCache.get(internalName);

        try {
            return cached != null ? cached : phantoms.generate(internalName);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void definePackageFor(String className, URL jar) {
        int lastDot = className.lastIndexOf('.');

        if (lastDot <= 0) {
            return;
        }

        String packageName = className.substring(0, lastDot);

        if (getDefinedPackage(packageName) == null) {
            try {
                definePackage(packageName, null, null, null, null, null, null, null);
            } catch (IllegalArgumentException ignored) {
                // Another thread won the race; that is fine.
            }
        }
    }

    /** Generates a stand-in for a class a mod expects and this runtime lacks. */
    private byte[] phantomFor(String name, boolean mayInvent) {
        if (!compat.stubMissingApi()) {
            return null;
        }

        String internalName = name.replace('.', '/');
        PhantomClasses.Spec spec = phantoms.canGenerate(internalName) ? phantoms.spec(internalName) : null;

        if (spec == null && mayInvent) {
            spec = declareLoaderApiStandIn(internalName);
        }

        if (spec == null) {
            return null;
        }

        return phantomCache.computeIfAbsent(internalName, ignored -> {
            LOG.info("standing in for missing class {}", name);
            return phantoms.generate(internalName);
        });
    }

    /**
     * Plans the stand-in for a missing loader-API superclass before the class
     * extending it is defined, which is when the JVM will ask for it.
     *
     * <p>Invented on demand, such a stand-in is an interface, since most of
     * what mods take from a loader API is one, and a class whose superclass is
     * an interface fails to load along with everything that touches it.
     * Planned from the class extending it, it is a class, with the
     * constructors that class's own constructors call.
     */
    private void planSuperclass(byte[] bytes) {
        String superName;

        try {
            superName = new ClassReader(bytes).getSuperName();
        } catch (RuntimeException e) {
            return;
        }

        if (superName == null || phantoms.canGenerate(superName) || !isStandInPackage(superName)
                || classExists(superName)) {
            return;
        }

        phantoms.observe(bytes, this::classExists, OctoClassLoader::isStandInPackage);
    }

    private static boolean isExceptionName(String internalName) {
        return internalName.endsWith("Exception") || internalName.endsWith("Error")
                || internalName.endsWith("Throwable");
    }

    private static boolean isStandInPackage(String internalName) {
        for (String prefix : STAND_IN_PACKAGES) {
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Whether a class is one of this loader's stand-ins rather than the real
     * thing, for {@link studios.milkdromeda.octo.transform.Probes} to answer
     * a mod asking whether that class exists.
     */
    @Override
    public boolean isStandIn(Class<?> type) {
        return type.getClassLoader() == this && phantomCache.containsKey(type.getName().replace('.', '/'));
    }

    /**
     * The packages where a class Octo does not have is Octo's gap, not the mod's.
     *
     * <p>A mod referencing a Minecraft class that no longer exists is the time
     * capsule's business and is planned in advance from the mod's bytecode. A mod
     * referencing part of a loader API that Octo simply never implemented has
     * nowhere else to be answered, and refusing it costs the whole mod.
     */
    static final List<String> STAND_IN_PACKAGES = List.of(
            "net/neoforged/", "net/minecraftforge/", "net/fabricmc/", "org/quiltmc/",
            "cpw/mods/fml/", "com/mumfrey/liteloader/");

    private PhantomClasses.Spec declareLoaderApiStandIn(String internalName) {
        // The compatibility table first: it knows whether the class is one mods
        // implement or one they construct, and it is the only thing that may
        // authorise standing in for a class outside the loader packages.
        PhantomClasses.Spec declared = phantoms.declareFromTable(internalName);

        if (declared != null) {
            LOG.warn("this Minecraft has no {} and no equivalent of it; standing in for it "
                    + "so the mod can still load", internalName.replace('/', '.'));
            return declared;
        }

        for (String prefix : STAND_IN_PACKAGES) {
            if (internalName.startsWith(prefix)) {
                LOG.warn("Octo does not implement {}; standing in for it so the mod can still load",
                        internalName.replace('/', '.'));
                // An exception is caught and thrown, which only a Throwable can be.
                return isExceptionName(internalName) ? phantoms.declareThrowable(internalName)
                        : phantoms.declareInterface(internalName);
            }
        }

        return null;
    }

    /**
     * A class's bytes as mixin needs to see them: after the mod's own
     * translation, before any mixin is applied.
     *
     * <p>Mixin reads its target classes and its mixin classes this way rather
     * than loading them, which is what lets it modify a class before the JVM
     * ever sees the original. Feeding it the translated form is what allows a
     * mixin to target a class from a mod built for another Minecraft version.
     *
     * @param internalName e.g. {@code net/minecraft/client/Minecraft}
     * @return the class file, or {@code null} when nothing on the path has it
     */
    public byte[] rawClassBytes(String internalName) {
        // A class read for its shape alone is read without the transformers
        // that would ask for shapes in turn, so it is not what gets defined.
        boolean shapeOnly = MemberIndex.isReading();

        if (!shapeOnly) {
            SoftReference<byte[]> kept = prepared.get(internalName);
            byte[] ready = kept == null ? null : kept.get();

            if (ready != null) {
                return ready;
            }
        }

        String path = internalName + ".class";
        Located located;

        try {
            located = locate(path);

            if (located == null) {
                ClassLoader parent = getParent();
                URL resource = parent == null ? null : parent.getResource(path);

                if (resource == null) {
                    byte[] provided = providedBytes(internalName);

                    if (provided != null) {
                        return provided;
                    }

                    byte[] restored = restoredBytes(internalName);
                    return restored != null ? restored : standInBytes(internalName);
                }

                try (InputStream in = resource.openConnection().getInputStream()) {
                    located = new Located(ModSource.readFully(in), null, null, gamePipeline);
                }
            }
        } catch (IOException e) {
            return null;
        }

        TransformContext context = TransformContext.of(located.mod(), this::classExists);
        byte[] transformed = globalPipeline.apply(internalName,
                located.pipeline().apply(internalName, located.bytes(), context), context);

        if (!shapeOnly) {
            prepared.put(internalName, new SoftReference<>(transformed));
        }

        return transformed;
    }

    /** A class file found on this loader's own path, with what it takes to turn it into a class. */
    private record Located(byte[] bytes, URL origin, LoadedMod mod, TransformPipeline pipeline) {
    }

    /** Whether this loader's own path has a file, without reading it. */
    private boolean isOnPath(String path) {
        return index.find(path) != null || searchesPath() && super.findResource(path) != null;
    }

    /**
     * Reads a file from this loader's own path.
     *
     * @return the file and whose it is, or {@code null} when nothing on the path has it
     */
    private Located locate(String path) throws IOException {
        ClassPathIndex.Source source = index.find(path);

        if (source != null) {
            byte[] bytes = source.read(path);

            if (bytes != null) {
                return new Located(bytes, source.url(), modsBySource.get(source),
                        pipelinesBySource.getOrDefault(source, gamePipeline));
            }
        }

        if (source == null && !searchesPath()) {
            return null;
        }

        // Something the index could not list: found the slow way, as before.
        URL resource = super.findResource(path);

        if (resource == null) {
            return null;
        }

        byte[] bytes;
        URLConnection connection = resource.openConnection();

        try (InputStream in = connection.getInputStream()) {
            bytes = ModSource.readFully(in);
        }

        URL jar = originOf(resource);
        String key = jar == null ? null : key(jar);
        return new Located(bytes, jar, key == null ? null : modsByJar.get(key),
                key == null ? gamePipeline : pipelinesByJar.getOrDefault(key, gamePipeline));
    }

    /** Whose a file on the path is, without reading it where the index knows. */
    private Located owner(String path) throws IOException {
        ClassPathIndex.Source source = index.find(path);
        return source == null ? locate(path) : new Located(null, source.url(), modsBySource.get(source),
                pipelinesBySource.getOrDefault(source, gamePipeline));
    }

    /** Takes a class the transformers have already been through, if one is waiting. */
    private byte[] claimPrepared(String internalName) {
        SoftReference<byte[]> kept = prepared.remove(internalName);
        return kept == null ? null : kept.get();
    }

    /**
     * Whether this thread is already inside the weaver.
     *
     * <p>Mixin loads classes of its own while it works — configuration plugins,
     * and whatever those plugins touch — and those loads come straight back
     * here. Calling mixin again from inside itself is the "re-entrance detected
     * during prepare phase, this will cause serious problems" error, and the
     * problems are real: the class that was being woven comes out unwoven, and
     * mods whose mixins silently did not apply fail much later with something
     * that looks unrelated.
     */
    private final ThreadLocal<Boolean> weaving = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /**
     * Defines a class that exists only because mixin made it.
     *
     * <p>When a mixin uses an inner class, the code that refers to it is copied
     * into a game class in a different package, so mixin renames the inner class
     * into the target's package — {@code ChiseledBookShelfBlockEntityMixin$1}
     * becomes {@code ChiseledBookShelfBlockEntity$Anonymous$<hash>} — and holds
     * its bytes until the new name is asked for. It is asked for by the JVM, the
     * first time the woven method runs, and until this existed the answer was
     * {@code ClassNotFoundException}: Fabric API's mixin applied cleanly, and
     * then the game class it applied to could not be initialised at all.
     *
     * @return the class, or {@code null} when the name is not one of mixin's
     */
    private Class<?> defineWoven(String name) {
        Weaver current = weaver;

        if (current == null) {
            return null;
        }

        String internalName = name.replace('.', '/');
        byte[] bytes;

        try {
            bytes = current.generate(internalName);
        } catch (Throwable e) {
            // Nothing else can answer for this name, so the load is lost either
            // way; what is worth keeping is which class it was, because the
            // failure surfaces inside whichever game class the mixin touched.
            Failures.rethrowIfFatal(e);
            LOG.error("mixin could not produce the class it invented for {}: {}", name, Failures.describe(e));
            OctoLog.detail(e);
            return null;
        }

        if (bytes == null) {
            return null;
        }

        LOG.debug("{} is a class mixin invented; defining it from mixin's own bytes", name);
        definePackageFor(name, null);

        // No code source: this class came from no jar. It shares a package and a
        // class loader with its target, which is what the JVM's access checks
        // between the two are actually based on.
        return defineClass(name, bytes, 0, bytes.length,
                new ProtectionDomain(new CodeSource(null, (Certificate[]) null), null, this, null));
    }

    /** Applies mixins, if any mod uses them, and never lets one failing class stop a load. */
    private byte[] weave(byte[] bytes, String internalName, TransformContext context) {
        Transformer current = weaver;

        if (current == null) {
            return bytes;
        }

        if (weaving.get()) {
            // Mixin is asking for this class itself. Handing it back untouched is
            // right: mixin does not weave its own plugins, and it is the only
            // answer that does not re-enter the transformer.
            LOG.debug("not weaving {}: mixin is loading it itself", internalName.replace('/', '.'));
            return bytes;
        }

        weaving.set(Boolean.TRUE);

        try {
            byte[] result = current.transform(internalName, bytes, context);
            return OpenedLists.weave(internalName, result == null ? bytes : result);
        } catch (NoClassDefFoundError e) {
            // Mixin refuses to hand back a class that lives in a mod's declared
            // mixin package, because loading one directly means the mod has a
            // bug. That refusal is the useful answer, so it is passed on rather
            // than papered over with the untransformed class.
            throw e;
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            String className = internalName.replace('/', '.');
            LOG.error("mixins for {} could not be applied: {}", className, Failures.describe(e));
            OctoLog.detail(e);

            // Handing this back unwoven is a real loss — the mod that owns the
            // mixin runs, the change it exists to make does not, and what breaks
            // is usually some other mod much later. So the game still starts,
            // but the mod is named in the report rather than left to be guessed.
            // A warning, not an error: the mod is running, it is just missing
            // the one change this mixin made. Listing it as "not running" next
            // to a mod that genuinely did not load makes both harder to read.
            String culprit = culpritOf(e);
            report.warning(culprit, "one of its mixins does not fit this version of "
                    + className.replace('/', '.') + ", so that part of it is inactive", Failures.describe(e));

            if (compat.strict()) {
                throw new ModLoadingException(culprit + ": mixins could not be applied to " + className,
                        List.of(Failures.describe(e)), e);
            }

            return bytes;
        } finally {
            weaving.set(Boolean.FALSE);
        }
    }

    /**
     * Names the mod whose mixin config mixin was complaining about.
     *
     * <p>"mixins could not be applied to net.minecraft.SharedConstants" names
     * the victim, and the victim is never the thing to go and fix. Mixin's own
     * message usually contains the offending config's file name, which is
     * enough to get from there to a mod id.
     */
    private static String culpritOf(Throwable error) {
        String owner = studios.milkdromeda.octo.mixin.MixinSupport
                .ownerOfConfigIn(Failures.describe(error));
        return owner == null ? "a mod" : owner;
    }

    /** Whether this loader has already defined a class, without trying to load it. */
    public boolean isClassLoaded(String binaryName) {
        return findLoadedClass(binaryName) != null;
    }

    /** Whether a real class of this name can be resolved, without initialising it; a stand-in is not one. */
    public boolean classExists(String internalName) {
        Boolean known = existence.get(internalName);

        // A class on the path is real and stays there.
        if (Boolean.TRUE.equals(known)) {
            return true;
        }

        // A stand-in Octo has defined is not the class: asked again later, the
        // answer has to be the same as before it was made, or a class that
        // moved is relinked to its new name only until the first stand-in for
        // the old one, and a removed field is answered only until then too.
        if (findLoadedClass(internalName.replace('/', '.')) != null) {
            return !phantomCache.containsKey(internalName);
        }

        if (known != null) {
            return false;
        }

        boolean exists = isOnPath(internalName + ".class");

        if (!exists) {
            ClassLoader parent = getParent();
            exists = parent != null && (parent.getResource(internalName + ".class") != null
                    || parent.getResource(PROVIDED + internalName + ".bin") != null
                    || bridgeRelease != null && parent.getResource(PROVIDED_SINCE + internalName + ".bin") != null);
        }

        existence.put(internalName, exists);
        return exists;
    }

    /** Where Octo's jar carries the loader API it provides, as resources so only this loader defines them. */
    private static final String PROVIDED = "octo/provided/";

    /** And where what only a game past the bridged release needs is. */
    private static final String PROVIDED_SINCE = "octo/provided-26.4/";

    /** The bridged release, on a game past it. */
    private BridgeRelease bridgeRelease;
    private volatile boolean worldRescue;

    /** Takes a provided class from that release's shape to the game's. */
    private volatile Transformer providedRepair;

    /** The provided classes as they are defined, which a shape read and the load both ask for. */
    private final Map<String, byte[]> providedReady = new ConcurrentHashMap<>();

    /**
     * Has what Octo provides answer a game past the release it is written for.
     *
     * @param release what is provided for 26.x is written in its names
     * @param repair  takes a class written against its shape to the game's
     * @return the names of the classes provided for such a game alone
     */
    public List<String> installBridge(BridgeRelease release, Transformer repair) {
        this.bridgeRelease = release;
        this.providedRepair = repair;
        providedReady.clear();
        existence.clear();
        ClassLoader parent = getParent();

        try (InputStream in = parent == null ? null : parent.getResourceAsStream(PROVIDED_SINCE + "index.txt")) {
            return in == null ? List.of()
                    : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /**
     * Provides what looks after saved worlds to a game past the bridged
     * release whose mods need no bridge, or that has none.
     *
     * @return the names of those classes
     */
    public List<String> installWorldRescue() {
        this.worldRescue = true;
        existence.clear();
        ClassLoader parent = getParent();

        try (InputStream in = parent == null ? null : parent.getResourceAsStream(PROVIDED_SINCE + "index.txt")) {
            return in == null ? List.of()
                    : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
                            .filter(OctoClassLoader::isWorldRescue).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** What the classes of the world net are written with. */
    private static final Set<String> RESCUE_NEEDS = Set.of("octo/game/Hidden", "octo/game/data/Access",
            "octo/game/data/Running");

    private static boolean isWorldRescue(String internalName) {
        return internalName.startsWith("octo/game/world/") || RESCUE_NEEDS.contains(internalName);
    }

    /** The class file of a provided class, or {@code null} when Octo provides no class of this name. */
    public byte[] providedBytes(String internalName) {
        BridgeRelease release = bridgeRelease;

        if (release == null) {
            return worldRescue && isWorldRescue(internalName) ? providedResource(PROVIDED_SINCE, internalName)
                    : providedResource(PROVIDED, internalName);
        }

        byte[] ready = providedReady.get(internalName);

        if (ready != null) {
            return ready;
        }

        byte[] bytes = providedResource(PROVIDED_SINCE, internalName);

        if (bytes == null) {
            bytes = providedResource(PROVIDED, release.nameThen(internalName));
            Transformer repair = providedRepair;

            if (bytes == null) {
                return null;
            }

            bytes = release.renamed(bytes);

            // Read for its shape alone, it is read as it is: what the repair
            // changes is the calls it makes.
            if (MemberIndex.isReading()) {
                return bytes;
            }

            if (repair != null) {
                bytes = repair.transform(internalName, bytes, TransformContext.of(null, this::classExists));
            }
        }

        providedReady.put(internalName, bytes);
        return bytes;
    }

    private byte[] providedResource(String root, String internalName) {
        ClassLoader parent = getParent();

        if (parent == null) {
            return null;
        }

        try (InputStream in = parent.getResourceAsStream(root + internalName + ".bin")) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    /** {@code jar:file:/mods/x.jar!/com/example/Foo.class} to {@code file:/mods/x.jar}. */
    private static URL originOf(URL resource) {
        String text = resource.toString();

        if (!text.startsWith("jar:")) {
            return null;
        }

        int separator = text.indexOf("!/");

        if (separator < 0) {
            return null;
        }

        try {
            return new java.net.URI(text.substring(4, separator)).toURL();
        } catch (Exception e) {
            return null;
        }
    }

    private static String key(URL jar) {
        try {
            return key(Path.of(jar.toURI()));
        } catch (Exception e) {
            return jar.toString();
        }
    }

    private static String key(Path path) {
        return path.toAbsolutePath().normalize().toString();
    }

    /** The mods attached to this loader, in the order they were added. */
    public Map<String, LoadedMod> mods() {
        synchronized (modsByJar) {
            return new LinkedHashMap<>(modsByJar);
        }
    }
}
