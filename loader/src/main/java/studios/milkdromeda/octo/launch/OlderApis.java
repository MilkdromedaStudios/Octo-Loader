package studios.milkdromeda.octo.launch;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import studios.milkdromeda.octo.mod.ModFormat;
import studios.milkdromeda.octo.mod.version.Version;
import studios.milkdromeda.octo.rebuild.ModRebuilder;
import studios.milkdromeda.octo.runtime.LoadedMod;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * What NeoForge and Forge used to have: the API mods from older releases were
 * built against, translated as the mods are, for what today's no longer does.
 *
 * <p>Today's API comes first, since it is the one written for this game. Most
 * of it still answers a mod from 1.20, but not all: a class it dropped used to
 * be an empty stand-in, so that a screen overlay was registered with nothing
 * and a brewing recipe was never made. Such a class now comes from the jar the
 * mod was compiled against, like a game class that is gone.
 *
 * <p>And where the two have a class of one name and nothing else in common,
 * the older one comes first as long as no mod is there for the newer: Forge
 * remade its events as records and its network channels from scratch, and a
 * listener for {@code TickEvent.ServerTickEvent} that reads its {@code phase}
 * can do nothing with a {@code TickEvent$ServerTickEvent$Pre}.
 */
final class OlderApis {
    private static final OctoLog LOG = OctoLog.of(OlderApis.class);

    static final OlderApis NONE = new OlderApis(List.of());

    private static final String FORGE = "net/minecraftforge/";
    private static final String NEO = "net/neoforged/neoforge/";
    private static final String NEO_CLIENT = NEO + "client/event/";

    /**
     * Parts of Forge's API that were remade, by something only the older kind
     * has: where the jar a mod was built against has that class, or that
     * method of it, its whole part comes from that jar.
     */
    private static final Map<String, List<String>> REMADE = Map.of(
            FORGE + "event/TickEvent$Phase", List.of(FORGE + "event/", FORGE + "client/event/"),
            FORGE + "network/NetworkHooks", List.of(FORGE + "network/"),
            FORGE + "common/capabilities/RegisterCapabilitiesEvent", List.of(FORGE + "common/capabilities/"),
            // Until 1.20.5 what a mod saved was written without the registries,
            // and everything that saves itself, tanks and item handlers
            // included, overrides the methods of that time.
            FORGE + "common/util/INBTSerializable#serializeNBT()", List.of(FORGE + "common/util/INBTSerializable.",
                    FORGE + "items/", FORGE + "energy/", FORGE + "fluids/"),
            // What a block holds was asked for by another capability, of an
            // IItemHandler and not a ResourceHandler, and that is what these
            // mods offer and ask for, the game's own chests included.
            NEO + "capabilities/Capabilities$ItemHandler", List.of(NEO + "capabilities/"),
            // What a screen, the world and a player were drawn with was handed
            // to a listener itself, and is a state read from it beforehand now;
            // keys and buttons were GLFW's numbers.
            NEO_CLIENT + "RenderLevelStageEvent$Stage", java.util.stream.Stream.of("RenderLevelStageEvent",
                    "InputEvent", "RenderHandEvent", "RenderArmEvent", "RenderPlayerEvent", "RenderLivingEvent",
                    "RenderNameTagEvent", "RenderTooltipEvent", "RenderGuiEvent", "RenderGuiLayerEvent",
                    "RenderBlockScreenEffectEvent", "RenderItemInFrameEvent", "ViewportEvent",
                    "CustomizeGuiOverlayEvent", "MovementInputUpdateEvent", "RegisterParticleProvidersEvent",
                    "RegisterItemDecorationsEvent", "RegisterColorHandlersEvent", "RegisterKeyMappingsEvent",
                    "RegisterClientTooltipComponentFactoriesEvent", "RegisterClientReloadListenersEvent",
                    "EntityRenderersEvent", "TextureAtlasStitchedEvent", "sound/").map(NEO_CLIENT::concat).toList(),
            // An item that draws itself, and the pictures of a fluid, were
            // asked of these, and are said in an item's or a fluid's own file.
            NEO + "client/extensions/IBakedModelExtension", List.of(NEO + "client/extensions/common/"),
            FORGE + "client/extensions/IForgeBakedModel", List.of(FORGE + "client/extensions/common/"));

    /** One older API, translated. */
    private record Api(Path jar, LoadedMod owner, String release, List<String> first) {
    }

    private final List<Api> apis;

    private OlderApis(List<Api> apis) {
        this.apis = apis;
    }

    static OlderApis forMods(LaunchContext context, List<LoadedMod> mods, ModRebuilder rebuilder) {
        List<Api> out = new ArrayList<>();

        for (ModFormat format : List.of(ModFormat.FORGE, ModFormat.NEOFORGE)) {
            List<LoadedMod> ofKind = mods.stream().filter(mod -> mod.format() == format && !mod.isBuiltin()).toList();
            boolean allOlder = ofKind.stream().allMatch(LoadedMod::isFromAnotherVersion);
            Map<String, LoadedMod> releases = new TreeMap<>(Comparator.comparing(Version::parse).reversed());

            for (LoadedMod mod : ofKind) {
                String release = mod.isFromAnotherVersion() ? ModRebuilder.builtFor(mod) : null;

                // Older than 1.17 their classes go by other names, and newer
                // than 26 they differ from today's by little.
                if (release != null && Version.parse(release).part(0) == 1 && Version.parse(release).part(1) >= 17) {
                    releases.putIfAbsent(release, mod);
                }
            }

            releases.forEach((release, mod) -> {
                Optional<Path> original = LoaderApiLibraries.builtAgainst(context, format, release);

                if (original.isEmpty()) {
                    return;
                }

                ModRebuilder.Result translated = rebuilder.prepareLibrary(mod, original.get());

                if (translated.rebuilt()) {
                    out.add(new Api(translated.jar(), mod, release, allOlder ? remade(original.get()) : List.of()));
                }
            });
        }

        return out.isEmpty() ? NONE : new OlderApis(out);
    }

    /** The parts of an API that its jar has in the older kind. */
    private static List<String> remade(Path jar) {
        List<String> out = new ArrayList<>();

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            REMADE.forEach((mark, packages) -> {
                if (has(zip, mark)) {
                    out.addAll(packages);
                }
            });
        } catch (IOException e) {
            LOG.warn("could not read {}: {}", jar.getFileName(), e.toString());
        }

        return out;
    }

    /** @param mark a class, or a class, a {@code #} and how a method of it starts */
    private static boolean has(ZipFile zip, String mark) {
        int method = mark.indexOf('#');
        ZipEntry entry = zip.getEntry((method < 0 ? mark : mark.substring(0, method)) + ".class");

        if (entry == null || method < 0) {
            return entry != null;
        }

        boolean[] found = { false };

        try (InputStream in = zip.getInputStream(entry)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                        String[] exceptions) {
                    found[0] |= (name + descriptor).startsWith(mark.substring(method + 1));
                    return null;
                }
            }, ClassReader.SKIP_CODE);
        } catch (IOException e) {
            return false;
        }

        return found[0];
    }

    /** Puts what comes before today's API on the class path. */
    void attachFirst(OctoClassLoader loader) {
        for (Api api : apis) {
            if (!api.first().isEmpty()) {
                loader.addPart(api.jar(), api.owner(), "remade API", name -> name.endsWith(".class")
                        && api.first().stream().anyMatch(name::startsWith) && !isOcto(loader, name, true));
                LOG.info("mods for Minecraft {} get the {} they were built against", api.release(),
                        api.first().stream().map(part -> part.replaceFirst("^net/(minecraftforge|neoforged/neoforge)/",
                                "").replaceFirst("[/.]$", "").replace('/', '.')).sorted().toList());
            }
        }
    }

    /** Puts the rest behind it, for what it no longer has. */
    void attachRest(OctoClassLoader loader) {
        for (Api api : apis) {
            loader.addPart(api.jar(), api.owner(), "older API", name -> name.endsWith(".class")
                    && LoaderApiLibraries.PACKAGES.stream().anyMatch(name::startsWith) && !isOcto(loader, name, false));
        }
    }

    /**
     * Whether Octo has its own class of this name.
     *
     * @param ownOnly whether only those it runs on count, and not those it
     *                provides in the place of ones an API dropped
     */
    private static boolean isOcto(OctoClassLoader loader, String file, boolean ownOnly) {
        String name = file.substring(0, file.length() - ".class".length());
        return ownOnly ? loader.runsOn(name) : loader.carries(name);
    }
}
