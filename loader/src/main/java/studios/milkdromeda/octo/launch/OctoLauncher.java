package studios.milkdromeda.octo.launch;

import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import studios.milkdromeda.octo.access.AccessRuleLoader;
import studios.milkdromeda.octo.access.AccessRuleTransformer;
import studios.milkdromeda.octo.access.AccessRules;
import studios.milkdromeda.octo.bridge.BridgeRegistry;
import studios.milkdromeda.octo.bridge.LoaderBridge;
import studios.milkdromeda.octo.bridge.forge.ForgeBuses;
import studios.milkdromeda.octo.compat.Era;
import studios.milkdromeda.octo.compat.TimeCapsule;
import studios.milkdromeda.octo.compat.api.Equivalents;
import studios.milkdromeda.octo.compat.mapping.MappingProvider;
import studios.milkdromeda.octo.compat.mapping.MappingRegistry;
import studios.milkdromeda.octo.compat.mapping.MappingSet;
import studios.milkdromeda.octo.bridge.forge.NeoRegistration;
import studios.milkdromeda.octo.discovery.Discovery;
import studios.milkdromeda.octo.discovery.ModDiscoverer;
import studios.milkdromeda.octo.hook.GameHooks;
import studios.milkdromeda.octo.mixin.MixinSupport;
import studios.milkdromeda.octo.mixin.MixinTargets;
import studios.milkdromeda.octo.mod.ModCandidate;
import studios.milkdromeda.octo.mod.ModFormat;
import studios.milkdromeda.octo.mod.ModSource;
import studios.milkdromeda.octo.mod.Side;
import studios.milkdromeda.octo.rebuild.MixinInterfaces;
import studios.milkdromeda.octo.rebuild.ModRebuilder;
import studios.milkdromeda.octo.report.GameWatch;
import studios.milkdromeda.octo.report.LoadingReport;
import studios.milkdromeda.octo.report.ReportWindow;
import studios.milkdromeda.octo.resolve.ModResolver;
import studios.milkdromeda.octo.resolve.Resolution;
import studios.milkdromeda.octo.runtime.BuiltinMods;
import studios.milkdromeda.octo.runtime.Lifecycle;
import studios.milkdromeda.octo.runtime.LoadedMod;
import studios.milkdromeda.octo.runtime.OctoRuntime;
import studios.milkdromeda.octo.transform.ByteScan;
import studios.milkdromeda.octo.rebuild.ClassRestorer;
import studios.milkdromeda.octo.transform.CallbackGuard;
import studios.milkdromeda.octo.transform.RegistrationEntryGuard;
import studios.milkdromeda.octo.transform.EagerHolderBinding;
import studios.milkdromeda.octo.transform.ExtraModelHooks;
import studios.milkdromeda.octo.transform.EntityPersistentData;
import studios.milkdromeda.octo.transform.GameEventHooks;
import studios.milkdromeda.octo.transform.PayloadHooks;
import studios.milkdromeda.octo.transform.ExtensibleEnums;
import studios.milkdromeda.octo.transform.ModPackHook;
import studios.milkdromeda.octo.transform.RegistrationIds;
import studios.milkdromeda.octo.transform.RegistrateSupport;
import studios.milkdromeda.octo.transform.FinalOverrides;
import studios.milkdromeda.octo.transform.StaticInitGuard;
import studios.milkdromeda.octo.transform.UnboundComponents;
import studios.milkdromeda.octo.transform.OpenTypes;
import studios.milkdromeda.octo.transform.OverrideGuard;
import studios.milkdromeda.octo.transform.ValueIoBridge;
import studios.milkdromeda.octo.transform.AbstractGaps;
import studios.milkdromeda.octo.transform.RegistryLoadGuard;
import studios.milkdromeda.octo.transform.NullTagGuard;
import studios.milkdromeda.octo.transform.GameMethodGuard;
import studios.milkdromeda.octo.transform.LegacyRendererBridge;
import studios.milkdromeda.octo.transform.RestoredBridges;
import studios.milkdromeda.octo.transform.SupertypeFit;
import studios.milkdromeda.octo.transform.VerifierFit;
import studios.milkdromeda.octo.transform.ProbeRewriter;
import studios.milkdromeda.octo.transform.ClassRelinker;
import studios.milkdromeda.octo.transform.GameExitTransformer;
import studios.milkdromeda.octo.transform.MemberIndex;
import studios.milkdromeda.octo.transform.MissingClassTransformer;
import studios.milkdromeda.octo.transform.MissingMemberTransformer;
import studios.milkdromeda.octo.transform.PhantomClasses;
import studios.milkdromeda.octo.transform.Shims;
import studios.milkdromeda.octo.transform.bridge.BridgeRelease;
import studios.milkdromeda.octo.transform.bridge.GameBridges;
import studios.milkdromeda.octo.transform.bridge.LibraryNames;
import studios.milkdromeda.octo.transform.bridge.ReleaseCalls;
import studios.milkdromeda.octo.transform.bridge.ReleaseHooks;
import studios.milkdromeda.octo.transform.bridge.ReleaseOverrides;
import studios.milkdromeda.octo.transform.bridge.ReleaseSupers;
import studios.milkdromeda.octo.transform.TransformPipeline;
import studios.milkdromeda.octo.transform.Transformer;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * Starts the game with every mod in the folder running, whatever they were built for.
 *
 * <p>The sequence is deliberately the same for all four ecosystems: discover,
 * resolve, translate, load, construct, then walk the lifecycle. Only the last
 * two steps consult the mod's format, and only through a bridge.
 */
public final class OctoLauncher {
    private static final OctoLog LOG = OctoLog.of(OctoLauncher.class);

    private final LaunchContext context;
    private final BridgeRegistry bridges;

    public OctoLauncher(LaunchContext context) {
        this(context, new BridgeRegistry());
    }

    public OctoLauncher(LaunchContext context, BridgeRegistry bridges) {
        this.context = context;
        this.bridges = bridges;
    }

    /**
     * Runs everything up to, but not including, the game's own main method.
     *
     * <p>Minecraft starts. Whatever happens here — a corrupt jar, metadata that
     * will not parse, a mod that throws where nothing should — the caller gets a
     * class loader it can hand the game to, and every failure along the way is
     * collected into a {@link LoadingReport} that is written to disk, printed to
     * the log, and put on screen as the game boots.
     *
     * <p>Both of the other answers have been tried here and both are worse.
     * Logging a line and carrying on is invisible: the player gets a game that
     * looks fine with nothing in it. Refusing to start is visible but useless: a
     * folder of forty mods on a Minecraft newer than any of them will always
     * have something to complain about, and almost none of it is a reason to be
     * unable to play. {@code -Docto.strict=true} still refuses, for automation
     * and for anyone who wants the launch to fail a build.
     */
    public LaunchResult load() {
        LOG.info("Octo Loader {} starting for Minecraft {} ({})", OctoRuntime.VERSION,
                context.minecraftVersion().isEmpty() ? "unknown" : context.minecraftVersion(), context.side());

        OctoRuntime runtime = OctoRuntime.initialise(context);
        BuiltinMods.create(context).forEach(runtime::register);
        PhantomClasses phantoms = new PhantomClasses();
        OctoClassLoader classLoader = new OctoClassLoader(gameUrls(), getClass().getClassLoader(),
                TransformPipeline.empty(), phantoms, context.compat(), report);

        if (Boolean.getBoolean("octo.safeMode")) {
            LOG.warn("safe mode: Minecraft will start with no mods at all");
            return new LaunchResult(runtime, new Resolution(), classLoader, List.of(), List.of());
        }

        try {
            LaunchResult result = loadMods(runtime, classLoader, phantoms);
            publish();
            return result;
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            OctoLog.detail(e);

            // Mod loading fell over somewhere it could not recover from. The
            // game still starts, because a Minecraft with no mods is worth more
            // than no Minecraft, and the reason is on screen either way.
            record(LoadingReport.Severity.ERROR, "Octo", "mod loading stopped early, so no mods are running",
                    Failures.describe(e));
            LOG.error("mod loading failed, so Minecraft is starting without mods: {}", Failures.describe(e));

            if (context.compat().strict()) {
                throw e instanceof ModLoadingException refusal ? refusal
                        : new ModLoadingException("Octo could not load your mods: " + Failures.describe(e),
                                List.of("The full stack trace is in " + logFile() + "."), e);
            }

            publish();
            return new LaunchResult(runtime, new Resolution(), classLoader, List.of(), List.of());
        }
    }

    /**
     * Writes the report out, and puts it on screen when a mod is not running,
     * once, at the end of loading. Mods that only needed adjusting are in the
     * log and the report file, with no window.
     *
     * <p>Deliberately the last thing before the game is handed control: the
     * window is not modal and does not hold the launch up, so what the player
     * sees is Minecraft starting with a panel next to it saying what is missing.
     */
    private void publish() {
        if (report.isEmpty()) {
            LOG.info("no mod loading problems to report");
            return;
        }

        report.render().lines().forEach(line -> LOG.warn("{}", line));
        Path reportFile = writeReport();

        if (context.side() == Side.CLIENT && !Boolean.getBoolean("octo.noReportWindow")) {
            ReportWindow.show(report, reportFile == null ? logFile() : reportFile);
        }
    }

    private Path writeReport() {
        Path file = context.octoDir().resolve("logs").resolve("mod-report.txt");

        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, report.render());
            LOG.info("the mod report is in {}", file);
            return file;
        } catch (java.io.IOException e) {
            LOG.warn("could not write the mod report to {}: {}", file, e.toString());
            return null;
        }
    }

    /** What went wrong this launch, for the window and the report file. */
    private final LoadingReport report = new LoadingReport();

    public LoadingReport report() {
        return report;
    }

    /** The libraries each mod bundles, as they went on the class path. */
    private final Map<LoadedMod, List<Path>> bundledLibraries = new HashMap<>();

    private LaunchResult loadMods(OctoRuntime runtime, OctoClassLoader classLoader, PhantomClasses phantoms) {
        TimeCapsule timeCapsule = new TimeCapsule(context);
        installMappings(timeCapsule.runtimeEra());

        Discovery discovery = new ModDiscoverer(context.octoDir().resolve("nested"))
                .discover(context.modDirs());
        List<ModCandidate> candidates = discovery.candidates();
        LOG.info("found {} mod(s) in {} file(s) under {}", candidates.size(), discovery.filesInspected(),
                context.modDirs());
        discovery.describe().forEach(LOG::debug);

        // A jar that says it is a mod and could not be read is never acceptable
        // collateral: it is a mod the player chose, downloaded and installed, so
        // it is named individually rather than counted.
        for (Discovery.Inspection failure : discovery.failures()) {
            record(LoadingReport.Severity.ERROR, failure.file().getFileName().toString(),
                    failure.verdict() == Discovery.Verdict.BROKEN_METADATA
                            ? "its metadata could not be read, so it was not loaded"
                            : "the file could not be opened, so it was not loaded",
                    failure.detail());
        }

        if (candidates.isEmpty() && discovery.filesInspected() > 0) {
            record(LoadingReport.Severity.ERROR, "the mods folder",
                    "none of the " + discovery.filesInspected() + " file(s) here turned out to be a mod",
                    String.join(System.lineSeparator(), discovery.describe()));
        }

        if (candidates.isEmpty()) {
            LOG.warn("no mods were discovered; scanned {} (expected .jar, .zip, or .litemod files). "
                    + "This is unrelated to any later pack.mcmeta/resource-pack warnings",
                    context.modDirs());
        }

        Resolution resolution = new ModResolver(context).resolve(candidates);

        report(resolution);

        for (Resolution.Problem problem : resolution.fatalProblems()) {
            record(LoadingReport.Severity.ERROR, problem.modId(), problem.message(), "");
        }

        if (!candidates.isEmpty() && resolution.order().isEmpty()) {
            record(LoadingReport.Severity.ERROR, "the mods folder",
                    candidates.size() + " mod(s) were found and none passed dependency resolution",
                    resolution.problems().stream().map(Resolution.Problem::toString)
                            .collect(Collectors.joining(System.lineSeparator())));
        }

        List<LoadedMod> mods = new ArrayList<>();

        for (ModCandidate candidate : resolution.order()) {
            LoadedMod mod = new LoadedMod(candidate);
            candidate.notes().forEach(mod::recordFix);
            runtime.register(mod);
            mods.add(mod);
        }

        // Mods built for another Minecraft are rebuilt into this one's names
        // before a single class of them is loaded, and the rebuilt jar is what
        // goes on the class path. A rebuild is kept, so this costs a launch
        // once per mod per game version.
        mappings = new MappingProvider(context.octoDir().resolve("cache").resolve("mappings"));
        ModRebuilder rebuilder = new ModRebuilder(context, timeCapsule, mappings);

        Map<LoadedMod, TransformPipeline> pipelines = new HashMap<>();

        for (LoadedMod mod : mods) {
            TransformPipeline pipeline = TransformPipeline.empty();
            ModRebuilder.Result rebuilt = rebuilder.prepare(mod);

            if (rebuilt.rebuilt()) {
                mod.effectivePath(rebuilt.jar());
                mod.fromAnotherVersion(true);
                mod.recordFix("rebuilt for Minecraft " + context.minecraftVersion() + ": " + rebuilt.summary()
                        + (rebuilt.fromCache() ? " (from the cache)" : ""));
            } else {
                // Not rebuilt — nothing needed doing, or the rebuild failed — so
                // whatever translation applies happens as each class loads. A
                // jar that never names a game class has nothing to translate.
                pipeline = mod.candidate().namespace() == Era.MappingNamespace.UNKNOWN
                        ? TransformPipeline.empty() : timeCapsule.pipelineFor(mod);

                if (!pipeline.isEmpty()) {
                    mod.fromAnotherVersion(true);
                }
            }

            classLoader.addMod(mod, pipeline);
            pipelines.put(mod, pipeline);
        }

        // The libraries the mods brought with them. Before this they were
        // unpacked, found to contain no mod, and thrown away — which is why
        // Create loaded and then died on the Registrate it ships itself. Each
        // goes on as part of the mod that brought it, translated as that mod
        // is: it was built against the same game.
        List<Discovery.Library> libraries = discovery.ownedLibraries();
        bundledLibraries.clear();

        if (!libraries.isEmpty()) {
            LOG.info("{} bundled librarie(s) came with the mods and are on the class path", libraries.size());

            for (Discovery.Library library : libraries) {
                LoadedMod owner = mods.stream().filter(mod -> mod.id().equals(library.owner())).findFirst()
                        .orElse(null);
                Path jar = library.jar();
                TransformPipeline pipeline = TransformPipeline.empty();

                if (owner != null && isRebuilt(owner)) {
                    ModRebuilder.Result rebuilt = rebuilder.prepareLibrary(owner, jar);
                    jar = rebuilt.rebuilt() ? rebuilt.jar() : jar;
                } else if (owner != null) {
                    pipeline = pipelines.getOrDefault(owner, TransformPipeline.empty());
                }

                classLoader.addLibrary(jar, owner, pipeline);

                if (owner != null) {
                    bundledLibraries.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(jar);
                }
            }
        }

        // NeoForge and Forge mods link against the game-side half of their
        // loader, which ships with the loader rather than as a mod.
        apiLibraries = LoaderApiLibraries.resolve(context, mods);
        OlderApis older = apiLibraries.isEmpty() ? OlderApis.NONE : OlderApis.forMods(context, mods, rebuilder);
        older.attachFirst(classLoader);
        apiLibraries.forEach(classLoader::addLibrary);
        older.attachRest(classLoader);

        if (!mods.isEmpty()) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.SideOnly(context.side()));
        }

        // Past the release Octo bridges from, everything carried for older
        // mods is taken on from it, and the loader API they get with it.
        if (mods.stream().anyMatch(LoadedMod::isFromAnotherVersion)) {
            bridge = bridgeRelease();
            bridgedApi = bridge != null && !apiLibraries.isEmpty()
                    && LoaderApiLibraries.releaseFor(context, mods).equals(MappingProvider.BRIDGE);

            if (bridgedApi) {
                classLoader.addGlobalTransformer(new LibraryNames(bridge, LoaderApiLibraries.PACKAGES));
            }
        }

        studios.milkdromeda.octo.bridge.ModPacks.libraries(apiLibraries);

        if (!apiLibraries.isEmpty() && !context.compat().strict()) {
            classLoader.addGlobalTransformer(new RegistrationEntryGuard());
        }

        // What the loaders' patched game does with an entry as it is
        // registered, which their mods count on while registering the next.
        if (!apiLibraries.isEmpty()) {
            classLoader.addGlobalTransformer(new EagerHolderBinding());
        }

        // Forge's views of the game's registries, which its patches keep in step.
        if (apiLibraries.stream().anyMatch(jar -> jar.getFileName().toString().startsWith("forge-"))) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ForgeRegistriesHook());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.OldForgeNetworkHook());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.AttachedCapabilitiesHook());
        }

        if (!apiLibraries.isEmpty()) {
            studios.milkdromeda.octo.bridge.forge.GameEvents.in(classLoader);
            // The game events the loaders' patches fire: ticks, server life,
            // commands, levels and players.
            classLoader.addGlobalTransformer(new GameEventHooks());
            // And their packets, written, read and handled.
            classLoader.addGlobalTransformer(new PayloadHooks());
            // And the mod data every entity carries.
            classLoader.addGlobalTransformer(new EntityPersistentData());
        }

        if (apiLibraries.stream().anyMatch(jar -> jar.getFileName().toString().startsWith("neoforge-"))) {
            readEnumExtensions(mods);
            classLoader.addGlobalTransformer(new ExtensibleEnums());
            // And the capability listeners its level keeps.
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ServerLevelCapabilities());

            // And the fluid types its patch gives the game's water, lava and empty fluid.
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.VanillaFluidTypes());

            // And the model data store its client level keeps, which Sodium
            // reads for every chunk section it builds.
            if (context.side() == Side.CLIENT) {
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ClientLevelModelData());
                // And the part collection by position its block models have.
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.DynamicModelParts());
            }
        }

        // Client assets from before 1.21.4, whatever loader the mod is for: item
        // definitions for item models that have none, and block items' names.
        if (context.side() == Side.CLIENT && !mods.isEmpty()) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LegacyClientAssetsHook());
        }

        // Their data and assets, which only reach the game as packs.
        if (mods.stream().anyMatch(mod -> mod.format() == ModFormat.NEOFORGE || mod.format() == ModFormat.FORGE)) {
            classLoader.addGlobalTransformer(new ModPackHook());

            // And their menus opened with extra data, which their loaders' patched
            // ServerPlayer opens and their menu types are built from.
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.NeoMenuHooks());

            // And on a client, the screen events their patched client fires: the
            // buttons mods add to the game's screens, the screens they swap in,
            // and what they draw over screens.
            if (context.side() == Side.CLIENT) {
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ScreenEventHooks());
                // And their HUD layers, drawn after the game's own HUD.
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ModHudLayersHook());
            }

            // And the models they ask for by name, which their loaders'
            // patched client loads with the game's.
            if (context.side() == Side.CLIENT) {
                classLoader.addGlobalTransformer(new ExtraModelHooks());
                // One renderer that cannot be made costs only itself.
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.RendererProviderGuard());
                // And the model layers their mobs' models are built from.
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ModLayersHook());
            }
        }

        // The API jars expect the game their installer patched; what they
        // publish about that shape is applied before the game loads a class.
        apiPatches = LoaderApiPatches.read(apiLibraries, bridgedApi ? bridge.since() : MappingSet.EMPTY);
        Transformer rebaser = apiPatches.rebaser();

        if (rebaser != null) {
            classLoader.addGlobalTransformer(rebaser);
        }

        // All of these rewrite the game itself on behalf of the mods, so they are
        // installed before a single class is loaded and apply to every jar —
        // including the mixin configuration plugins mixin loads during its own
        // bootstrap, which is where a mod first calls into the loader's API.
        installApiGapCover(classLoader);
        installVersionAdapters(phantoms, classLoader);
        installGameGapBypass(mods, classLoader);
        installAccessRules(mods, classLoader);

        // After the rules, which give the game's classes the loaders' extensions.
        if (memberIndex != null) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ExtensionBodies(memberIndex));
        }

        installExitCover(classLoader);

        // Anything read about a class while the transformers were still being
        // installed was read through only some of them: before the access
        // rules, a widened member still looked as narrow as the game ships it.
        if (memberIndex != null) {
            memberIndex.forgetAll();
        }

        // Planned before mixin starts: mixin reads its targets through the class
        // loader, and a mixin config plugin is the first thing in a launch to
        // touch a class that may not be there.
        if (context.compat().stubMissingApi()) {
            planPhantoms(mods, phantoms, classLoader, timeCapsule);
        }

        installMixins(mods, classLoader);

        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(classLoader);

        try {
            // Before any mod runs, not after: a mod's initialiser is entitled to
            // register a block or read a tag, and both need the game's registries
            // to exist.
            reportBootstrap(GameBootstrap.run(classLoader));

            construct(mods, classLoader);

            // The client phases belong inside the game's own construction, so
            // they are handed to the hook when the hook can reach them.
            List<Lifecycle> deferred = deferredPhases(classLoader);

            // Told they are constructed before anything is registered, as
            // FML tells them: Create Dragons Plus puts every DeferredRegister
            // it has on the bus from FMLConstructModEvent, and told after,
            // none of its fluids, items or recipe serializers existed.
            for (Lifecycle phase : List.of(Lifecycle.PRE_LAUNCH, Lifecycle.CONSTRUCT)) {
                if (!deferred.contains(phase)) {
                    dispatch(phase, mods);
                }
            }

            // NeoForge registers between constructing mods and setting them
            // up; that is when every DeferredRegister puts its content in.
            if (!apiLibraries.isEmpty() && mods.stream().anyMatch(mod -> mod.format() == ModFormat.NEOFORGE)) {
                NeoRegistration.run(classLoader);
            }

            // And Forge's, where NeoForge's did not already fill its mods'
            // registers on the way: a Forge mod's content is in the game.
            if (studios.milkdromeda.octo.bridge.forge.ForgeRegistration.hasWork()) {
                studios.milkdromeda.octo.bridge.forge.ForgeRegistration.run(classLoader);
            }

            if (!apiLibraries.isEmpty()) {
                studios.milkdromeda.octo.bridge.forge.AttachedCapabilities.register();
            }

            for (Lifecycle phase : Lifecycle.values()) {
                if (phase.compareTo(Lifecycle.CONSTRUCT) > 0 && !deferred.contains(phase)) {
                    dispatch(phase, mods);
                }
            }

            // Their packets last, as NeoForge closes the network once the mods
            // are set up: MCreator's mods add theirs in common setup, and
            // refuse them, as they should, once they were asked for the lot.
            // Without them in NeoForge's table, the first packet a mod sends
            // cannot be written and drops the player.
            if (!apiLibraries.isEmpty() && mods.stream().anyMatch(mod -> mod.format() == ModFormat.NEOFORGE)) {
                studios.milkdromeda.octo.bridge.forge.ModPayloads.setup(classLoader);
            }

            if (!deferred.isEmpty()) {
                LOG.info("holding {} until the game has started", describe(deferred));
                // Fabric and Quilt run their client initialisers as the client
                // starts being built; Forge's client setup comes once it exists.
                List<LoadedMod> fabricFamily = mods.stream()
                        .filter(mod -> mod.format().family() == ModFormat.Family.FABRIC).toList();
                List<LoadedMod> others = mods.stream()
                        .filter(mod -> mod.format().family() != ModFormat.Family.FABRIC).toList();

                if (deferred.contains(Lifecycle.SIDED_SETUP) && !fabricFamily.isEmpty()) {
                    GameHooks.armEarly(() -> dispatch(Lifecycle.SIDED_SETUP, fabricFamily));
                }

                GameHooks.arm(() -> deferred.forEach(phase -> dispatch(phase,
                        phase == Lifecycle.SIDED_SETUP ? others : mods)));
            }
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }

        List<LoadedMod> failed = mods.stream().filter(LoadedMod::isFailed).toList();
        List<LoadedMod> loaded = mods.stream().filter(mod -> !mod.isFailed()).toList();

        LOG.info("{} mod(s) ready{}", loaded.size(), failed.isEmpty() ? "" : ", " + failed.size() + " failed");

        // Named individually, because "3 failed" at the end of a two-hundred-line
        // startup log is not something anyone can act on.
        for (LoadedMod mod : failed) {
            LOG.warn("{} did not load: {}", mod.id(), Failures.describe(mod.failure()));
        }

        // And the ones that did, so "are my mods actually loading?" is a question
        // the log answers rather than one the player has to infer from the game.
        if (!loaded.isEmpty()) {
            LOG.info("running: {}", loaded.stream().map(LoadedMod::id).sorted().collect(Collectors.joining(", ")));
        }

        // Not a failure, but the most useful thing in the log for anyone working
        // on Octo: the exact list of API this mod folder wanted and did not find.
        if (apiGaps != null && !apiGaps.gaps().isEmpty()) {
            // Some of these were reached in another shape — static where it was
            // an instance method, a class where it was an interface — and some
            // answered a default; the line logged for each when it happened
            // says which.
            LOG.warn("{} loader API member(s) mods asked for are not in Octo as they asked, and were repaired "
                    + "or answered with a default:", apiGaps.gaps().size());
            apiGaps.gaps().forEach(gap -> LOG.warn("  {}", gap));
            record(LoadingReport.Severity.WARNING, "Octo",
                    apiGaps.gaps().size() + " loader API member(s) were not in Octo as mods asked for them, "
                            + "and were repaired or answered with a default",
                    String.join(System.lineSeparator(), apiGaps.gaps()));
        }

        // Not a failure either, and worth saying out loud: a mod that is running
        // against a differently-named class is running, but it is not running
        // against what its author tested.
        if (substitutions != null && !substitutions.substitutions().isEmpty()) {
            LOG.info("{} class(es) this Minecraft does not have were answered by an equivalent:",
                    substitutions.substitutions().size());
            substitutions.substitutions().forEach(entry -> LOG.info("  {}", entry));
        }

        if (mixinTargets != null && !mixinTargets.adjustments().isEmpty()) {
            LOG.info("{} mixin target(s) did not match this version and were re-aimed or skipped:",
                    mixinTargets.adjustments().size());
            mixinTargets.adjustments().forEach(entry -> LOG.info("  {}", entry));
        }

        if (relinker != null && !relinker.relinked().isEmpty()) {
            LOG.info("{} class(es) mods from other versions named have moved, and were found:",
                    relinker.relinked().size());
            relinker.relinked().forEach(entry -> LOG.info("  {}", entry));
        }

        if (restorer != null && !restorer.restored().isEmpty()) {
            LOG.info("{} class(es) this Minecraft no longer has were added back from older releases:",
                    restorer.restored().size());
            restorer.restored().forEach(entry -> LOG.info("  {}", entry));
        }

        if (gapsSinceBridge != null && !gapsSinceBridge.gaps().isEmpty()) {
            LOG.info("{} member(s) Minecraft {} had and {} does not, which nothing Octo carries answers for:",
                    gapsSinceBridge.gaps().size(), MappingProvider.BRIDGE, context.minecraftVersion());
            gapsSinceBridge.gaps().forEach(gap -> LOG.info("  {}", gap));
        }

        if (gameGaps != null && !gameGaps.gaps().isEmpty()) {
            // Mods from other versions and the loader API jars, which expect a
            // game their installer patched; what each one was answered with —
            // the member's new shape, or a default — is on its own line above.
            LOG.info("{} game member(s) asked for are not here as asked, and were redirected or bypassed:",
                    gameGaps.gaps().size());
            gameGaps.gaps().forEach(gap -> LOG.info("  {}", gap));
        }

        warnAboutOtherVersions(mods);

        for (LoadedMod mod : failed) {
            record(LoadingReport.Severity.ERROR, mod.id(), "it failed while starting up, so it is not running",
                    Failures.describe(mod.failure()));
        }

        return new LaunchResult(runtime, resolution, classLoader, loaded, failed);
    }

    /**
     * Tells the player, plainly and every time, that mods from another version
     * are running.
     *
     * <p>A translated mod is a mod running against a game its author never
     * tested. Most of what can go wrong is a feature that quietly does nothing,
     * but some of it is not: a block that saves under one name and loads under
     * another, an entity whose data no longer means what it meant, a world
     * generator writing chunks the game cannot read back. Those end up in the
     * save. So this is not left to the log — it is in the report and on screen,
     * with the advice that actually prevents the damage: back up first.
     */
    private void warnAboutOtherVersions(List<LoadedMod> mods) {
        List<LoadedMod> translated = mods.stream()
                .filter(mod -> mod.isFromAnotherVersion() && !mod.isFailed())
                .toList();

        if (translated.isEmpty()) {
            return;
        }

        StringBuilder detail = new StringBuilder();
        detail.append("These mods were made for a different Minecraft version. Octo rebuilt them to run on ")
                .append(context.minecraftVersion().isBlank() ? "this version" : context.minecraftVersion())
                .append(", stood in for what this version no longer has, and skipped what it could not carry over.")
                .append(System.lineSeparator())
                .append("They may misbehave, crash, or save data this version cannot read back, which can corrupt ")
                .append("or break a world. BACK UP YOUR WORLDS before playing with them, and try them on a new ")
                .append("world first.")
                .append(System.lineSeparator()).append(System.lineSeparator());

        for (LoadedMod mod : translated) {
            detail.append("  ").append(mod.id()).append(' ').append(mod.metadata().version())
                    .append(" - built for ").append(builtForDescription(mod)).append(System.lineSeparator());
        }

        LOG.warn("================================================================================");
        LOG.warn(" {} mod(s) from other Minecraft versions are running translated.", translated.size());
        LOG.warn(" They may break or corrupt worlds. BACK UP YOUR WORLDS before playing.");
        LOG.warn("================================================================================");

        record(LoadingReport.Severity.WARNING, "Your worlds",
                translated.size() + " mod(s) from other Minecraft versions are running translated and could damage "
                        + "a world - back up your worlds first",
                detail.toString().strip());
    }

    private String builtForDescription(LoadedMod mod) {
        String declared = mod.metadata().declaredMinecraftVersion().orElse(null);

        if (declared != null && !declared.isBlank()) {
            return "Minecraft " + declared;
        }

        return mod.metadata().minecraftDependency()
                .filter(dependency -> !dependency.versions().isAny())
                .map(dependency -> "Minecraft " + dependency.versions())
                .orElse("an older Minecraft (" + mod.era() + " era)");
    }

    /**
     * Says so when the game's own start-up did not finish.
     *
     * <p>Worth a line of its own in the report because of what it looks like
     * when it is not reported: the launch carries on, the registries are short of
     * whatever the failed step would have added, and the game dies later with a
     * null default entry that names nothing and nobody. Here the cause is on
     * screen before the game gets that far.
     */
    private void reportBootstrap(GameBootstrap.Outcome outcome) {
        // A bootstrap that returned without filling the registries is the failure
        // that reaches the player as a null default entry minutes later, naming
        // nothing. Named here, while there is still something to name.
        if (!outcome.registryProblems().isEmpty()) {
            record(LoadingReport.Severity.ERROR, "Minecraft",
                    outcome.registryProblems().size()
                            + " of the game's registries did not finish building, so the game will very "
                            + "likely stop while it starts",
                    String.join(System.lineSeparator(), outcome.registryProblems())
                            + System.lineSeparator()
                            + "A mod ran during the game's own start-up and stopped part of it. Start once "
                            + "with -Docto.safeMode=true to confirm it is a mod, and once with "
                            + "-Docto.noEarlyBootstrap=true to rule out Octo's own early start-up."
                            + System.lineSeparator()
                            + "The full launch log is in " + logFile() + ".");
        }

        if (outcome.failure() == null) {
            return;
        }

        String next = outcome.retried()
                ? "Minecraft will try the same start-up again itself, so it may still start."
                : "Minecraft skips its own attempt once this one has been made, so parts of the game may "
                        + "be missing.";

        record(LoadingReport.Severity.ERROR, "Minecraft",
                "the game's own start-up did not finish before the mods ran",
                Failures.describe(outcome.failure()) + System.lineSeparator() + next + System.lineSeparator()
                        + "The full stack trace is in " + logFile() + ".");
    }

    /**
     * Notes something that went wrong, without stopping.
     *
     * <p>Every path that could end a launch comes through here, so "what does
     * Octo do about a mod that will not load" is answered in one place: it
     * writes it down and keeps going, and the player is shown the list when the
     * game starts. Under {@code -Docto.strict=true} the first error is thrown
     * instead, which is what a build or a server operator wants.
     */
    private void record(LoadingReport.Severity severity, String source, String summary, String detail) {
        report.add(severity, source, summary, detail);

        if (severity == LoadingReport.Severity.ERROR) {
            LOG.error("{}: {}", source, summary);
        } else {
            LOG.warn("{}: {}", source, summary);
        }

        if (severity == LoadingReport.Severity.ERROR && context.compat().strict()) {
            throw new ModLoadingException(source + ": " + summary,
                    detail == null || detail.isBlank() ? List.of() : detail.lines().toList());
        }
    }

    private Path logFile() {
        return context.octoDir().resolve("logs").resolve("octo-loader.log");
    }

    /**
     * Loads the loader, then starts the game.
     *
     * @return what was loaded, once the game's main method returns
     */
    public LaunchResult launch() throws Exception {
        LaunchResult result = load();
        String mainClass = context.mainClass();

        if (mainClass == null || mainClass.isBlank()) {
            LOG.warn("no main class was given, so the game was not started ({})", result.summary());
            return result;
        }

        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(result.classLoader());

        // From here on the game owns the process, and the process is how the
        // report is shown. If Minecraft dies it takes the JVM — and the window —
        // with it, so the watcher has to be in place before that can happen.
        if (context.side() == Side.CLIENT && !Boolean.getBoolean("octo.noReportWindow")) {
            GameWatch.arm(report, context.gameDir(), logFile());
        }

        try {
            Class<?> type = Class.forName(mainClass, false, result.classLoader());
            Method main = type.getMethod("main", String[].class);
            LOG.info("handing over to {}", mainClass);
            main.invoke(null, (Object) context.launchArguments().toArray(new String[0]));
        } catch (Throwable e) {
            // Minecraft normally catches its own crashes and exits before this
            // ever runs; when it does not, this is the only place the failure
            // exists. Either way it belongs in the window, not only in a
            // launcher dialog reading "Exit code: -1".
            GameWatch.crashed(e);
            throw e;
        } finally {
            // If the game came and went without the hook firing, the mods that
            // were waiting on it should still get their turn — a server run, or a
            // client whose entry point Octo did not recognise.
            GameHooks.runIfPending("the game's main method returned");
            Thread.currentThread().setContextClassLoader(previous);
        }

        return result;
    }

    /**
     * The phases to hold back until the game calls in.
     *
     * <p>Only on a client, and only when the class the hook attaches to is
     * actually present: with nothing to attach to there would be no callback, and
     * mods that never get initialised are worse than mods initialised early.
     */
    private List<Lifecycle> deferredPhases(OctoClassLoader classLoader) {
        if (context.side() != Side.CLIENT || !classLoader.classExists("net/minecraft/client/Minecraft")) {
            return List.of();
        }

        return List.of(Lifecycle.SIDED_SETUP, Lifecycle.INTER_MOD, Lifecycle.LOAD_COMPLETE);
    }

    private static String describe(List<Lifecycle> phases) {
        return phases.stream().map(Enum::name).collect(Collectors.joining(", "));
    }

    /**
     * Prints what resolution found, without printing it fifty times.
     *
     * <p>A modern mod folder produces one "built for another loader version" note
     * per Fabric API module and one "found more than once" note per nested
     * library — sixty lines that say two things. Anything that stopped a mod
     * loading is still named individually; the rest is counted, and the detail is
     * in the log at debug.
     */
    private void report(Resolution resolution) {
        for (Resolution.Problem problem : resolution.fatalProblems()) {
            LOG.warn("{}", problem);
        }

        summarise(resolution.problems(Resolution.Kind.DUPLICATE),
                "supplied more than once; the newest of each was kept");
        summarise(resolution.problems(Resolution.Kind.PLATFORM_VERSION),
                "declare a Minecraft or loader version other than this one; loaded anyway");

        for (Resolution.Problem problem : resolution.problems(Resolution.Kind.GENERAL)) {
            LOG.info("{}", problem);
        }
    }

    private void summarise(List<Resolution.Problem> problems, String description) {
        if (problems.isEmpty()) {
            return;
        }

        LOG.info("{} mod(s) {}", problems.size(), description);
        problems.forEach(problem -> LOG.debug("{}", problem));
    }

    /**
     * Opens up the parts of the game the mods were compiled against.
     *
     * <p>Fabric mods carry {@code .accesswidener} files and Forge mods carry
     * {@code accesstransformer.cfg}; until now Octo read both and applied
     * neither, which is why a mod that reaches a private game method got an
     * {@code IllegalAccessError} at the first call and one that subclasses a
     * final game class failed to link at all.
     */
    /**
     * Makes a call into a corner of the four APIs that Octo has not implemented
     * return a default instead of killing the launch.
     *
     * <p>Octo implements the mod-facing half of four loaders, and "the mod-facing
     * half" has no edge — every large mod reaches somewhere nobody anticipated.
     * Before this, one such call was a {@code NoSuchMethodError} at class-load
     * time, which is fatal wherever it happens and happens most often inside a
     * mixin plugin, before any mod has run.
     */
    private void installApiGapCover(OctoClassLoader classLoader) {
        apiGaps = new MissingMemberTransformer(getClass().getClassLoader());
        classLoader.addGlobalTransformer(apiGaps);
    }

    /** What the mods asked Octo for and did not get, collected over the launch. */
    private MissingMemberTransformer apiGaps;

    /**
     * The last resort for mods from another Minecraft: a call to something this
     * game no longer has is not made, and a default stands in for its result.
     *
     * <p>Renaming, the rule packs and stand-in classes come first and answer
     * most of it. What gets here is a method that exists in no form at all, and
     * the choice is between a mod that loses that one call and a mod that dies
     * the first time it reaches it. Only mods carried across from another
     * version are touched; a current mod calling something absent has a real
     * problem that should be seen.
     */
    /** The namespaces these mods have item textures under ({@code assets/<namespace>/textures/item/}). */
    static Set<String> assetNamespaces(List<LoadedMod> mods) {
        Set<String> out = new LinkedHashSet<>();

        for (LoadedMod mod : mods) {
            for (Path jar : mod.rootJars()) {
                if (jar == null || !Files.isRegularFile(jar)) {
                    continue;
                }

                try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                    zip.stream().map(java.util.zip.ZipEntry::getName).forEach(name -> {
                        int textures = name.indexOf("/textures/item/");

                        if (name.startsWith("assets/") && textures > "assets/".length()
                                && name.indexOf('/', "assets/".length()) == textures) {
                            out.add(name.substring("assets/".length(), textures));
                        }
                    });
                } catch (java.io.IOException e) {
                    LOG.debug("could not list {}'s assets: {}", mod.id(), e.toString());
                }
            }
        }

        return out;
    }

    /** The constants NeoForge mods give the game's enums, by the file their metadata names. */
    private static void readEnumExtensions(List<LoadedMod> mods) {
        for (LoadedMod mod : mods) {
            for (Path jar : mod.format() == ModFormat.NEOFORGE ? mod.rootJars() : List.<Path>of()) {
                if (jar == null || !Files.isRegularFile(jar)) {
                    continue;
                }

                try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                    java.util.zip.ZipEntry metadata = zip.getEntry(ModFormat.NEOFORGE.metadataPath());
                    String named = metadata == null ? null : studios.milkdromeda.octo.mod.format.ForgeMetadataParser
                            .enumExtensions(zip.getInputStream(metadata).readAllBytes());
                    java.util.zip.ZipEntry file = named == null ? null : zip.getEntry(named);

                    if (file != null) {
                        studios.milkdromeda.octo.bridge.EnumExtensions.read(mod.id(), new String(
                                zip.getInputStream(file).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    }
                } catch (java.io.IOException | RuntimeException e) {
                    LOG.warn("{} extends enums of the game in a file that could not be read: {}", mod.id(),
                            e.toString());
                }
            }
        }
    }

    private void installGameGapBypass(List<LoadedMod> mods, OctoClassLoader classLoader) {
        boolean translated = mods.stream().anyMatch(LoadedMod::isFromAnotherVersion);

        // Whatever the mods, and with none: the world guard is what keeps a
        // world whole when the mod set it was saved with is not all there.
        classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.WorldGuardHooks());

        if (bridge == null && MappingProvider.isPastBridge(context.minecraftVersion())) {
            classLoader.addGlobalTransformer(new ReleaseHooks(GameBridges.read(classLoader.installWorldRescue(),
                    classLoader::providedBytes)));
        }

        // The call a block got as an entity's fall stopped on it, gone in 26.x:
        // Create's millstone and basin take dropped items there. Only a mod
        // from an older Minecraft overrides it.
        if (translated) {
            // What the game refuses that they do in good faith: a block
            // property added twice over, a registry entry added in set-up.
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LegacyRegistryHooks());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.EntityLandingHook());
            // Items that say where they are worn, as Equipable and ArmorItem did:
            // Create's goggles and diving gear. 26.x asks only a component.
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ItemEquipmentHook());

            // Their item textures, which their block models use (Create's
            // goggles and packages): with the blocks, as before 26.x.
            if (context.side() == Side.CLIENT) {
                studios.milkdromeda.octo.bridge.client.ModelAtlases.legacyNamespaces(assetNamespaces(
                        mods.stream().filter(LoadedMod::isFromAnotherVersion).toList()));
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ModelAtlasesHook());
                // And the items catnip draws into screens and the HUD.
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LegacyGuiItemsHook());
            }
        }

        if (!translated && apiLibraries.isEmpty() || !context.compat().stubMissingApi()) {
            return;
        }

        // Classes that moved first, so that what is left for the bypass is only
        // what this version has in no form at all.
        if (translated) {
            relinker = ClassRelinker.over(List.of(classLoader.getURLs()), classLoader::classExists);
            classLoader.addGlobalTransformer(relinker);

            // And after start-up, one failing callback costs that callback,
            // not the server it runs in.
            if (!context.compat().strict()) {
                classLoader.addGlobalTransformer(new CallbackGuard());
            }
        }

        // A mod asking whether a class exists gets told the truth about
        // stand-ins, so it does not take one for another mod being installed.
        if (context.compat().stubMissingApi()) {
            classLoader.addGlobalTransformer(new ProbeRewriter());
        }

        MemberIndex index = new MemberIndex(classLoader::rawClassBytes);
        memberIndex = index;
        MixinInterfaces.collect(mods, index);
        BridgeRelease release = bridge;
        // What the old mods are answered with is written for the bridged
        // release, so what it needs to know of the game is asked of that one;
        // the last step, from there to the game itself, follows it.
        MemberIndex shape = release == null ? index : index.asOf(release::classBytes);
        List<String> apiPackages = apiLibraries.isEmpty() ? List.of() : LoaderApiLibraries.PACKAGES;

        // Before anything asks whether a member is there: a wider type has it.
        if (translated) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.WidenedTypes(shape));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ConcreteForms(shape));
        }

        // The loader API jars too, unless they are the running game's own.
        gameGaps = MissingMemberTransformer.forTranslatedMods(shape,
                release == null || bridgedApi ? apiPackages : List.of())
                .withEquivalents(equivalents);
        List<Transformer> sinceBridge = release == null ? List.of()
                : bridges(release, classLoader, shape, index, apiPackages);

        // Older screens draw through the GuiGraphics Octo carries for 26.x:
        // before the bypass, which would otherwise skip every old drawing call.
        if (translated && context.side() == Side.CLIENT) {
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LegacyScreenBridge(shape));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.KeyNumbers(shape));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LateMinecraft());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.LegacyInputBridge(shape));
        }

        // What a bridge answers for is not left to the bypass.
        List<Transformer> beforeGaps = release == null ? List.of() : List.of(
                ReleaseSupers.early(shape, gameBridges), ReleaseCalls.early(shape, gameBridges));
        beforeGaps.forEach(classLoader::addGlobalTransformer);
        classLoader.addGlobalTransformer(gameGaps);

        if (translated) {
            classLoader.addGlobalTransformer(new RegistrationIds());
            classLoader.addGlobalTransformer(new RegistrateSupport());
            classLoader.addGlobalTransformer(new UnboundComponents());
            classLoader.addGlobalTransformer(new ValueIoBridge(shape));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.SynchedDataBridge(shape));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.InteractionBridge(shape));

            if (context.side() == Side.CLIENT) {
                classLoader.addGlobalTransformer(new LegacyRendererBridge());
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.GlContextGuard(
                        release != null));
            }

            sinceBridge.forEach(classLoader::addGlobalTransformer);
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.FinalFieldWrites(index));

            classLoader.addGlobalTransformer(new AbstractGaps(index));

            if (!context.compat().strict()) {
                classLoader.addGlobalTransformer(new RegistryLoadGuard());

                if (release != null) {
                    classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.WorldDataHook());
                    studios.milkdromeda.octo.bridge.WorldData.read();
                }

                classLoader.addGlobalTransformer(new NullTagGuard());
                classLoader.addGlobalTransformer(new GameMethodGuard());
                classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.RecipeGuard());
            }

            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.TextureBounds());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.CraftingSizeHook());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ModAttributesHook());
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.EntityRendererGuard());
            classLoader.addGlobalTransformer(new FinalOverrides(index));
            classLoader.addGlobalTransformer(new studios.milkdromeda.octo.transform.ApiNests());
            openTypes = new OpenTypes(extendedByMods(mods));
            classLoader.addGlobalTransformer(openTypes);
            classLoader.addGlobalTransformer(new SupertypeFit(index, false));
            classLoader.addGlobalTransformer(new VerifierFit(index, false));

            if (!context.compat().strict()) {
                classLoader.addGlobalTransformer(new StaticInitGuard());
                classLoader.addGlobalTransformer(new OverrideGuard(index));
            }
        }

        if (!translated) {
            sinceBridge.forEach(classLoader::addGlobalTransformer);
        }

        // Then the classes that are gone outright: added back from the release
        // the mod came from where that release has them, so a stand-in is only
        // ever what is left over.
        if (translated && mappings != null && !Boolean.getBoolean("octo.noRestore")) {
            restorer = ClassRestorer.forMods(mods, mappings, context.side(),
                    context.octoDir().resolve("cache").resolve("restored"), context.gameJars(),
                    context.minecraftVersion());

            if (restorer != null) {
                Transformer fit = new SupertypeFit(index, true);
                Transformer verify = new VerifierFit(index, true);
                Transformer finals = new FinalOverrides(index);
                Transformer bypass = gameGaps;
                classLoader.installRestorer(restorer, new Transformer() {
                    @Override
                    public String name() {
                        return "restored-repair";
                    }

                    @Override
                    public byte[] transform(String className, byte[] bytes,
                            studios.milkdromeda.octo.transform.TransformContext context) {
                        // The block renderer and its kin front a model system
                        // 26.x replaced: named as the mods' own references are,
                        // and answered with this game's models.
                        if (RestoredBridges.bridges(className)) {
                            byte[] named = relinker == null ? bytes : relinker.transform(className, bytes, context);
                            return RestoredBridges.transform(className, named);
                        }

                        byte[] named = relinker == null ? bytes
                                : relinker.aroundRestored(className, bytes, context);

                        // FinalOverrides as well: ItemNameBlockItem, added
                        // back for Farmer's Delight, overrides a method 26.x
                        // made final, and could not be defined.
                        byte[] fitted = finals.transform(className, fit.transform(className, named, context), context);

                        for (Transformer step : beforeGaps) {
                            fitted = step.transform(className, fitted, context);
                        }

                        byte[] bridged = bypass.transform(className, fitted, context);

                        for (Transformer step : sinceBridge) {
                            bridged = step.transform(className, bridged, context);
                        }

                        return verify.transform(className, bridged, context);
                    }
                });
                index.forgetAbsent();
                LOG.debug("classes gone since {} can be added back", restorer.releases());
            }
        }
    }

    /**
     * The release Octo bridges from, when the game is a later one: its jar,
     * and what was renamed since.
     */
    private BridgeRelease bridgeRelease() {
        if (mappings == null || !MappingProvider.isPastBridge(context.minecraftVersion())) {
            return null;
        }

        try {
            Path jar = mappings.clientJar(MappingProvider.BRIDGE).orElse(null);
            MappingSet since = jar == null ? null : mappings.sinceBridge(context.gameJars(),
                    context.minecraftVersion(), context.side() == Side.SERVER ? "server" : "client").orElse(null);

            if (since != null) {
                return new BridgeRelease(jar, since);
            }
        } catch (java.io.IOException | RuntimeException e) {
            LOG.warn("Minecraft {} could not be read: {}", MappingProvider.BRIDGE, Failures.describe(e));
        }

        LOG.warn("Octo knows older mods by Minecraft {}, which it could not get; much of what they need from "
                + "Minecraft {} will be missing", MappingProvider.BRIDGE, context.minecraftVersion());
        return null;
    }

    /**
     * The step from the bridged release to the game: what it is answered with
     * is compiled against the game itself (src/bridge264).
     */
    private List<Transformer> bridges(BridgeRelease release, OctoClassLoader classLoader, MemberIndex then,
            MemberIndex now, List<String> apiPackages) {
        Shims.bridgeFrom(release);
        List<Transformer> steps = new ArrayList<>();
        List<String> carried = classLoader.installBridge(release, new Transformer() {
            @Override
            public String name() {
                return "provided-repair";
            }

            @Override
            public byte[] transform(String className, byte[] bytes,
                    studios.milkdromeda.octo.transform.TransformContext context) {
                byte[] out = bytes;

                for (Transformer step : steps) {
                    out = step.transform(className, out, context);
                }

                return out;
            }
        });
        GameBridges table = GameBridges.read(carried, classLoader::providedBytes);
        gameBridges = table;


        if (mixinTargets != null) {
            mixinTargets.useBridges(table, now);
        }

        gapsSinceBridge = MissingMemberTransformer.forTranslatedMods(now, apiPackages).withEquivalents(equivalents);
        List<String> covered = bridgedApi ? apiPackages : List.of();
        classLoader.addGlobalTransformer(new ReleaseHooks(table));
        steps.add(new ReleaseSupers(table, covered));
        steps.add(new ReleaseOverrides(then, now, table, covered));
        steps.add(new ReleaseCalls(now, table, covered));
        steps.add(gapsSinceBridge);
        return List.copyOf(steps);
    }

    /** The release Octo bridges from, when the game is a later one and a mod is not. */
    private BridgeRelease bridge;

    /** Whether the loader API jars are that release's as well. */
    private boolean bridgedApi;

    /** What the bridged release had and this game does not, which nothing answers for; collected over the launch. */
    private MissingMemberTransformer gapsSinceBridge;

    /** The final and sealed game classes opened for the mods that extend them. */
    private OpenTypes openTypes;

    /** What the game's and the mods' classes declare, as the transformers leave them. */
    private MemberIndex memberIndex;

    /** Which classes translated mods named that moved, collected over the launch. */
    private ClassRelinker relinker;

    /** Which game classes were added back from older releases, collected over the launch. */
    private ClassRestorer restorer;

    /** The published name tables, shared by the rebuild and the restorer. */
    private MappingProvider mappings;

    /** The NeoForge and Forge API jars fetched for this launch. */
    private List<Path> apiLibraries = List.of();

    /** What those jars expect of the game, applied to it. */
    private LoaderApiPatches apiPatches = LoaderApiPatches.NONE;

    /** What translated mods called that this game does not have, collected over the launch. */
    private MissingMemberTransformer gameGaps;

    /** The classes translated mods' own classes extend, which the game may have made final since. */
    private static Set<String> extendedByMods(List<LoadedMod> mods) {
        Set<String> out = new java.util.HashSet<>();

        for (LoadedMod mod : mods) {
            if (mod.isFromAnotherVersion()) {
                for (var scanned : mod.candidate().bytecode().classes()) {
                    if (scanned.superName() != null) {
                        out.add(scanned.superName());
                    }
                }
            }
        }

        return out;
    }

    /** Whether the jar on the class path is a rebuilt copy rather than the one that was found. */
    private static boolean isRebuilt(LoadedMod mod) {
        return !mod.effectivePath().equals(mod.candidate().path());
    }

    /**
     * Teaches the launch what this Minecraft has instead of what the mods expect.
     *
     * <p>Three things, all versions of one problem — a mod naming something the
     * running game spells differently or does not have at all:
     *
     * <ul>
     *   <li>a class that survives under another name is redirected to it;</li>
     *   <li>a class that is gone outright may be stood in for, if the table says
     *       so;</li>
     *   <li>a mixin aimed at a member that moved is re-aimed, and one aimed at a
     *       member that is genuinely gone is made optional instead of fatal.</li>
     * </ul>
     *
     * <p>None of it happens until the original has actually been looked for and
     * not found, which is what lets the same rules be right on every Minecraft
     * version: on one that has everything, all three are inert.
     */
    private void installVersionAdapters(PhantomClasses phantoms, OctoClassLoader classLoader) {
        equivalents = Equivalents.load(context.octoDir().resolve("api"));

        if (apiGaps != null) {
            apiGaps.withEquivalents(equivalents);
        }

        if (!equivalents.isEmpty()) {
            LOG.debug("{} version-equivalence entrie(s) available", equivalents.size());
            phantoms.useEquivalents(equivalents);
            substitutions = new MissingClassTransformer(equivalents);
            classLoader.addGlobalTransformer(substitutions);
        }

        // Installed whether or not the table has anything in it: most of what
        // re-aims a mixin is read off the target class, not out of a table.
        mixinTargets = new MixinTargets(equivalents, classLoader::rawClassBytes)
                .knowing(name -> relinker == null ? null : relinker.replacementFor(name));
        classLoader.addGlobalTransformer(mixinTargets);
    }

    /** What answers for what the running release of the game lost, or {@code null} when it lost nothing. */
    private GameBridges gameBridges;

    /** What this Minecraft has instead of what the mods expect; read once per launch. */
    private Equivalents equivalents = Equivalents.EMPTY;

    /** Which absent classes were answered by a different one, collected over the launch. */
    private MissingClassTransformer substitutions;

    /** Which mixins had to be re-aimed or given up on, collected over the launch. */
    private MixinTargets mixinTargets;

    /**
     * Gives the crash window somewhere to open that is not a dying JVM.
     *
     * <p>Minecraft ends a crash with {@code System.exit(-1)}, and everything
     * after that call happens in a JVM that is shutting down — where a window
     * can be created and then taken off the screen by AWT's own shutdown,
     * leaving a player with a launcher dialog and nothing to read. Routing the
     * game's exits through the loader first moves the whole of that work back
     * into a JVM that is still running.
     */
    private void installExitCover(OctoClassLoader classLoader) {
        classLoader.addGlobalTransformer(new GameExitTransformer());
    }

    private void installAccessRules(List<LoadedMod> mods, OctoClassLoader classLoader) {
        AccessRules.Builder builder = AccessRules.builder().merge(AccessRuleLoader.collect(mods))
                .merge(apiPatches.accessRules());

        // An id built from its two halves, which every mod did until 1.21 and
        // the game now keeps to itself. Most such calls are sent to the
        // factory that replaced it; the ones in code too tangled to follow
        // were left calling a private constructor, and failed where they stood.
        if (mods.stream().anyMatch(LoadedMod::isFromAnotherVersion)) {
            builder.widenMethod("net/minecraft/resources/Identifier", "<init>",
                    "(Ljava/lang/String;Ljava/lang/String;)V", studios.milkdromeda.octo.access.Access.PUBLIC);
        }

        AccessRules rules = builder.build();

        if (!rules.isEmpty()) {
            Transformer opened = new AccessRuleTransformer(rules);
            classLoader.addGlobalTransformer(opened);

            if (bridge != null) {
                bridge.openedBy(opened);
            }
        }
    }

    /**
     * Starts mixin over whichever mods use it.
     *
     * <p>Mixin is not optional for a modern mod folder — Sodium, Create, Iris and
     * the whole Fabric API are written as mixins — and a loader that runs their
     * initialisers without applying their mixins gives them a game that is
     * missing exactly the methods they are about to call.
     */
    private void installMixins(List<LoadedMod> mods, OctoClassLoader classLoader) {
        try {
            classLoader.installWeaver(MixinSupport.bootstrap(classLoader, mods, context.side(),
                    apiPatches.mixinConfigs()));
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            OctoLog.detail(e);

            // Without mixin, Sodium, Create, Iris and the whole Fabric API load
            // and then fail at their first call into something a mixin was meant
            // to have added, so this is reported as the cause rather than left
            // for ten unrelated-looking mod failures to imply.
            record(LoadingReport.Severity.ERROR, "Octo",
                    "mixin could not start, so no mod's mixins were applied",
                    Failures.describe(e) + System.lineSeparator()
                            + "The full stack trace is in " + logFile() + ".");
        }
    }

    private void installMappings(Era runtimeEra) {
        Path directory = context.octoDir().resolve("mappings");
        MappingRegistry registry = MappingRegistry.load(directory, MappingRegistry.namespaceOf(runtimeEra));
        MappingRegistry.install(registry);

        if (registry.isEmpty()) {
            LOG.debug("no mapping tables in {}; old mods will be translated by API rules alone", directory);
        }
    }

    /**
     * Everything the loader's class loader owns: the game, and the libraries it
     * came with.
     *
     * <p>The libraries matter as much as the game does. A class the loader does
     * not own is loaded by the class loader that started Octo, which means no
     * mod's mixin can touch it and no interface a mod adds to it exists on the
     * copy the game actually uses. Fabric API's dimension module adds an
     * interface to DataFixerUpper's {@code TaggedChoice} and casts to it from a
     * Minecraft class; with the library outside and Minecraft inside, that cast
     * is between two unrelated classes with the same name, and the game dies in
     * its own static initialiser before drawing anything.
     */
    private List<URL> gameUrls() {
        List<URL> urls = new ArrayList<>();
        Set<Path> seen = new LinkedHashSet<>();

        for (Path jar : context.gameJars()) {
            if (!Files.exists(jar)) {
                LOG.warn("game jar {} does not exist", jar);
                continue;
            }

            add(urls, seen, jar);
        }

        for (Path jar : context.libraryJars()) {
            if (Files.exists(jar)) {
                add(urls, seen, jar);
            }
        }

        LOG.debug("the loader owns {} class path entrie(s)", urls.size());
        return urls;
    }

    private void add(List<URL> urls, Set<Path> seen, Path jar) {
        Path normalised = jar.toAbsolutePath().normalize();

        if (!seen.add(normalised)) {
            return;
        }

        try {
            urls.add(normalised.toUri().toURL());
        } catch (MalformedURLException e) {
            LOG.warn("could not use {}: {}", normalised, e.toString());
        }
    }

    /**
     * Reads every mod's classes, so the loader knows in advance which of the
     * classes they reference are not there and what shape a stand-in has to be.
     *
     * <p>Knowing the shape is the whole value of doing this in advance. A
     * stand-in invented at the moment a class fails to load can only be an empty
     * interface, because nothing at that point knows what the mod wanted from it;
     * one planned from the mod's own bytecode has the constructors the mod calls
     * and the methods it invokes, with the right descriptors. That is the
     * difference between {@code new ItemStackHandler(9)} working and failing.
     *
     * <p>What each mod is answered for differs. A mod older than the runtime is
     * answered for everything, because the game moved out from under it and that
     * is what the time capsule is for. A mod built for this version is answered
     * only where Octo is responsible: the four loaders' APIs, and the classes the
     * compatibility table names. Standing in for anything else there would turn a
     * mod with a genuine problem into a mod that loads and silently does nothing.
     */
    private void planPhantoms(List<LoadedMod> mods, PhantomClasses phantoms, OctoClassLoader classLoader,
            TimeCapsule timeCapsule) {
        Equivalents table = equivalents;

        // A current mod's classes are only worth parsing if they mention one of
        // the packages Octo answers for. That is a byte scan rather than an ASM
        // parse, which is the difference between this being free on a folder of
        // two hundred mods and it being a second of startup nobody asked for.
        ByteScan worthReading = new ByteScan(answerablePrefixes(table));

        for (LoadedMod mod : mods) {
            boolean fromAnotherEra = mod.isFromAnotherVersion()
                    || mod.era().isKnown() && mod.era().isOlderThan(timeCapsule.runtimeEra());
            java.util.function.Predicate<String> answerable = fromAnotherEra
                    ? name -> true
                    : name -> isOctosToAnswerFor(name, table);
            // A rebuilt jar is already in today's names; only a mod translated
            // as it loads needs its classes put through the translation first.
            TransformPipeline pipeline = fromAnotherEra && !isRebuilt(mod) ? timeCapsule.pipelineFor(mod)
                    : TransformPipeline.empty();

            // The libraries it bundles are its code too, already translated
            // with it where it was rebuilt.
            List<Path> jars = new ArrayList<>(List.of(mod.effectivePath()));
            jars.addAll(bundledLibraries.getOrDefault(mod, List.of()));

            for (Path jar : jars) {
                try (ModSource source = ModSource.open(jar)) {
                    for (String entry : source.entries()) {
                        if (!entry.endsWith(".class")) {
                            continue;
                        }

                        byte[] bytes = source.read(entry).orElse(null);

                        if (bytes == null || (!fromAnotherEra && !worthReading.matches(bytes))) {
                            continue;
                        }

                        // Look at the class as it will be after translation, not
                        // as it is on disk: remapping resolves most missing
                        // references.
                        byte[] translated = pipeline.apply(entry.substring(0, entry.length() - 6), bytes,
                                studios.milkdromeda.octo.transform.TransformContext.of(null,
                                        classLoader::classExists));
                        phantoms.observe(translated, classLoader::classExists, answerable);
                    }
                } catch (Throwable e) {
                    Failures.rethrowIfFatal(e);
                    LOG.debug("could not scan {} for missing references: {}", jar.getFileName(), e.toString());
                }
            }
        }

        // A class that will be added back from an older release extends what
        // it extended then, which this game may have made final: known now,
        // while that superclass can still be opened.
        if (restorer != null && openTypes != null) {
            for (String missing : List.copyOf(phantoms.specs().keySet())) {
                openTypes.open(restorer.superclassOf(missing));
            }
        }

        if (!phantoms.specs().isEmpty()) {
            LOG.info("{} referenced class(es) are not in this runtime; stand-ins are ready",
                    phantoms.specs().size());
            phantoms.specs().values().forEach(spec -> LOG.debug("  stand-in ready for {}", spec));
        }
    }

    /**
     * Whether a class a current mod is missing is Octo's to manufacture.
     *
     * <p>The loader packages are, unconditionally: Octo implements the mod-facing
     * half of four loaders and every gap in that is Octo's own. Anything else has
     * to be named in the compatibility table, which is where the judgement about
     * a particular class belongs.
     */
    private static boolean isOctosToAnswerFor(String internalName, Equivalents table) {
        for (String prefix : OctoClassLoader.STAND_IN_PACKAGES) {
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }

        Equivalents.ClassEntry entry = table.classEntry(internalName);
        return entry != null && entry.stub() != Equivalents.Stub.NONE;
    }

    /** The names whose presence in a class file makes it worth parsing at all. */
    private static List<String> answerablePrefixes(Equivalents table) {
        List<String> out = new ArrayList<>(OctoClassLoader.STAND_IN_PACKAGES);
        out.addAll(table.mentionedClasses());
        return out;
    }

    private void construct(List<LoadedMod> mods, OctoClassLoader classLoader) {
        for (LoadedMod mod : mods) {
            LoaderBridge bridge = bridges.forFormat(mod.format());

            if (bridge == null) {
                LOG.warn("{}: no bridge handles {} mods", mod.id(), mod.format());
                continue;
            }

            ForgeBuses.setActive(mod.id());

            try {
                bridge.construct(mod, classLoader);
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                LOG.error("{}: construction failed, skipping this mod: {}", mod.id(), Failures.describe(e));
                OctoLog.detail(e);
                mod.fail(e);
            } finally {
                ForgeBuses.setActive(null);
            }
        }
    }

    private void dispatch(Lifecycle phase, List<LoadedMod> mods) {
        OctoRuntime.get().phase(phase);

        for (LoadedMod mod : mods) {
            if (mod.isFailed()) {
                continue;
            }

            LoaderBridge bridge = bridges.forFormat(mod.format());

            if (bridge == null) {
                continue;
            }

            // Which mod is running right now, for the whole of its turn rather
            // than only while it is being constructed. A Forge mod registering a
            // config from inside FMLCommonSetupEvent — which is where the
            // documentation tells it to — was until now registering it against
            // "minecraft", because the marker had already been cleared.
            ForgeBuses.setActive(mod.id());

            try {
                bridge.dispatch(phase, mod);
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                LOG.error("{}: {} failed, skipping this mod: {}", mod.id(), phase, Failures.describe(e));
                OctoLog.detail(e);
                mod.fail(e);
            } finally {
                ForgeBuses.setActive(null);
            }
        }
    }
}
