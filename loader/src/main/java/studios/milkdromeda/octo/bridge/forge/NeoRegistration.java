package studios.milkdromeda.octo.bridge.forge;

import studios.milkdromeda.octo.bridge.DataRegistries;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * NeoForge's registration, run once its mods are constructed.
 *
 * <p>FML does this between constructing mods and setting them up: NeoForge's
 * own registries are declared, every mod's new registries are created, the
 * game's registries are unfrozen, each registry's {@code RegisterEvent} is
 * posted — which is when every {@code DeferredRegister} puts its blocks and
 * items in — and the registries are frozen again. Without it, a NeoForge mod
 * constructed perfectly and none of its content was ever in the game: Create's
 * cogwheel was an unknown block. The steps are NeoForge's own, from its
 * library, called in the order it calls them; each is allowed to fail without
 * stopping the next, and what was unfrozen is always frozen again.
 */
public final class NeoRegistration {
    private static final OctoLog LOG = OctoLog.of(NeoRegistration.class);

    /** The id NeoForge's own listeners are registered under. */
    public static final String NEOFORGE = "neoforge";

    private static final String REGISTRIES = "net.neoforged.neoforge.registries.";

    private NeoRegistration() {
    }

    /** @return whether registration ran */
    public static boolean run(ClassLoader loader) {
        Class<?> gameData = find(loader, REGISTRIES + "GameData");

        if (gameData == null) {
            return false;
        }

        step("record the vanilla registries", () -> call(gameData, "vanillaSnapshot"));
        step("declare NeoForge's registries", () -> find(loader, REGISTRIES + "NeoForgeRegistriesSetup")
                .getMethod("setup", net.neoforged.bus.api.IEventBus.class)
                .invoke(null, ForgeBuses.neoBusFor(NEOFORGE)));
        step("register NeoForge's own content", () -> registerNeoForgeContent(loader));
        step("create the mods' registries", () -> call(find(loader, REGISTRIES + "RegistryManager"),
                "postNewRegistryEvent"));
        step("take the mods' registries filled from data", () -> DataRegistries.collect(loader));
        boolean unfrozen = step("unfreeze the registries", () -> call(gameData, "unfreezeData"));
        step("register the mods' content", () -> call(gameData, "postRegisterEvents"));
        // Forge mods' content too, while the registries are open.
        step("register Forge mods' content", () -> ForgeRegistration.fill(loader));
        studios.milkdromeda.octo.bridge.RegistrationContext.clear();

        // Frozen the way the game's bootstrap freezes them, not the way
        // NeoForge's patched game does: NeoForge binds every registry's tags
        // first, which this game's freeze refuses.
        if (unfrozen) {
            step("freeze the registries", () -> freezeAll(loader));
            step("bake the registries", () -> bakeAll(loader));
        }

        StateIds.assign(loader);
        step("number the mods' entity data", () -> numberEntityData(loader));

        // Capabilities next, as NeoForge registers them once the registries
        // are frozen and before setup: each mod says what its blocks, block
        // entities, entities and items offer — Create's tanks a fluid
        // handler, its depots an item handler — and every query for one
        // finds nothing if this never ran.
        step("register the mods' capabilities", () -> call(find(loader,
                "net.neoforged.neoforge.capabilities.CapabilityHooks"), "init"));

        // And on a client, their entity renderers: Registrate, and most mods,
        // register them when NeoForge asks, and nothing asked. Create's
        // contraptions — everything a bearing turns — had none, and the
        // first to come into view ended the game.
        if (studios.milkdromeda.octo.runtime.OctoRuntime.isRunning()
                && studios.milkdromeda.octo.runtime.OctoRuntime.get().side() == studios.milkdromeda.octo.mod.Side.CLIENT) {
            // Their models' shapes first: a renderer bakes the one it draws with.
            step("register the mods' model layers", () -> net.neoforged.fml.ModLoader.postEventWrapContainerInModOrder(
                    (net.neoforged.bus.api.Event) find(loader,
                            "net.neoforged.neoforge.client.event.EntityRenderersEvent$RegisterLayerDefinitions")
                            .getConstructor().newInstance()));
            step("register the mods' entity renderers", () -> net.neoforged.fml.ModLoader.postEventWrapContainerInModOrder(
                    (net.neoforged.bus.api.Event) find(loader,
                            "net.neoforged.neoforge.client.event.EntityRenderersEvent$RegisterRenderers")
                            .getConstructor().newInstance()));

            // And their menus' screens: NeoForge's patched MenuScreens asks for them
            // with the game's own table, which this hands over. Without it every
            // mod menu opened to nothing: "no screen is registered for the menu".
            step("register the mods' menu screens", () -> {
                Object map = screenTable(loader);
                net.neoforged.fml.ModLoader.postEventWrapContainerInModOrder((net.neoforged.bus.api.Event) find(loader,
                        "net.neoforged.neoforge.client.event.RegisterMenuScreensEvent")
                        .getConstructor(java.util.Map.class).newInstance(map));
                Class<?> registry = find(loader, "octo.game.client.ClientContents");

                // No table of its own since 26.4: a registry, filled through the bridge.
                if (map instanceof CollectedScreens && registry != null) {
                    registry.getMethod("menus", java.util.Map.class).invoke(null, map);
                }

                LOG.info("{} menu screen(s) registered", ((java.util.Map<?, ?>) map).size());
            });

            // And what they draw over the game: Create's goggles overlay among
            // them. NeoForge's patched HUD asks for these; the game's does not.
            step("register the mods' HUD layers", () -> {
                int added = studios.milkdromeda.octo.bridge.client.ModHudLayers.register(loader,
                        event -> net.neoforged.fml.ModLoader.postEventWrapContainerInModOrder(
                                (net.neoforged.bus.api.Event) event));
                LOG.info("{} HUD layer(s) registered", added);
            });
        }

        LOG.info("NeoForge registration ran: {}", summary(loader));
        return true;
    }

    /**
     * The kinds of data mods' entities share with the client, as the game
     * numbers its own. NeoForge keeps them in a registry its patched game asks;
     * this one knows only what it numbered itself, and refused every entity
     * with another: Create's trains could not be made at all.
     */
    private static void numberEntityData(ClassLoader loader) throws ReflectiveOperationException {
        Object registry = find(loader, REGISTRIES + "NeoForgeRegistries").getField("ENTITY_DATA_SERIALIZERS").get(null);
        Class<?> serializer = loader.loadClass("net.minecraft.network.syncher.EntityDataSerializer");
        Class<?> numbers = loader.loadClass("net.minecraft.network.syncher.EntityDataSerializers");
        java.lang.reflect.Method number = numbers.getMethod("getSerializedId", serializer);
        java.lang.reflect.Method add = numbers.getMethod("registerSerializer", serializer);
        // By name, so that a server and its clients count them alike.
        java.util.Map<String, Object> byName = new java.util.TreeMap<>();

        for (Object entry : (java.util.Set<?>) registry.getClass().getMethod("entrySet").invoke(registry)) {
            java.util.Map.Entry<?, ?> named = (java.util.Map.Entry<?, ?>) entry;
            byName.put(String.valueOf(named.getKey()), named.getValue());
        }

        for (Object value : byName.values()) {
            if ((int) number.invoke(null, value) < 0) {
                add.invoke(null, value);
            }
        }

        LOG.debug("{} kind(s) of entity data numbered", byName.size());
    }

    /** What the event collected, where the game keeps no table to collect it in. */
    private static final class CollectedScreens extends java.util.LinkedHashMap<Object, Object> {
    }

    /** The game's own table of menu screens, or one to be handed to its registry. */
    private static Object screenTable(ClassLoader loader) throws ReflectiveOperationException {
        try {
            java.lang.reflect.Field table = find(loader, "net.minecraft.client.gui.screens.MenuScreens")
                    .getDeclaredField("SCREENS");
            table.setAccessible(true);
            return table.get(null);
        } catch (NoSuchFieldException e) {
            return new CollectedScreens();
        }
    }

    /**
     * What NeoForge itself registers from its mod class: the fluid types of
     * water, lava and empty, its attributes, ingredient and condition types.
     * NeoForge's mod is not constructed here, so its registers are handed
     * the bus directly; without them every holder for one stayed unbound,
     * and Create's setup stopped at the first — lava's fluid type — with
     * everything it registers after that never registered.
     */
    private static void registerNeoForgeContent(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> mod = find(loader, "net.neoforged.neoforge.common.NeoForgeMod");
        Class<?> register = find(loader, REGISTRIES + "DeferredRegister");

        if (mod == null || register == null) {
            return;
        }

        java.lang.reflect.Method onBus = register.getMethod("register", net.neoforged.bus.api.IEventBus.class);
        net.neoforged.bus.api.IEventBus bus = ForgeBuses.neoBusFor(NEOFORGE);
        int registered = 0;

        for (java.lang.reflect.Field field : mod.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers()) || !register.isAssignableFrom(field.getType())) {
                continue;
            }

            try {
                field.setAccessible(true);
                Object deferred = field.get(null);

                if (deferred != null) {
                    onBus.invoke(deferred, bus);
                    registered++;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOG.warn("NeoForge's {} could not be registered: {}", field.getName(),
                        Failures.describe(Failures.unwrap(e)));
            }
        }

        LOG.debug("{} of NeoForge's own registers handed the bus", registered);
    }

    /** How many blocks and items each mod has in the game now: what registration actually achieved. */
    private static String summary(ClassLoader loader) {
        try {
            Class<?> builtIn = find(loader, "net.minecraft.core.registries.BuiltInRegistries");
            java.util.Map<String, int[]> counts = new java.util.TreeMap<>();
            String[] registries = { "BLOCK", "ITEM" };

            for (int i = 0; i < registries.length; i++) {
                Object registry = builtIn.getField(registries[i]).get(null);

                for (Object id : (Iterable<?>) registry.getClass().getMethod("keySet").invoke(registry)) {
                    String namespace = (String) id.getClass().getMethod("getNamespace").invoke(id);

                    if (!namespace.equals("minecraft")) {
                        counts.computeIfAbsent(namespace, ignored -> new int[2])[i]++;
                    }
                }
            }

            if (counts.isEmpty()) {
                return "no mod added a block or an item";
            }

            java.util.List<String> parts = new java.util.ArrayList<>();
            counts.forEach((namespace, count) -> parts.add(namespace + " " + count[0] + " block(s), " + count[1]
                    + " item(s)"));
            return String.join("; ", parts);
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            return "the registries could not be read back";
        }
    }

    /** The registry of registries first, then each registry in it, each on its own. */
    private static void freezeAll(ClassLoader loader) throws Exception {
        Class<?> builtIn = find(loader, "net.minecraft.core.registries.BuiltInRegistries");
        Object root = builtIn.getField("REGISTRY").get(null);
        java.lang.reflect.Method freeze = find(loader, "net.minecraft.core.Registry").getMethod("freeze");
        freeze.invoke(root);
        int failed = 0;

        for (Object registry : (Iterable<?>) root) {
            try {
                Registries.settle(registry);
                freeze.invoke(registry);
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                failed++;
                LOG.warn("could not freeze {}: {}", registry, Failures.describe(Failures.unwrap(e)));
            }
        }

        if (failed > 0) {
            LOG.warn("{} registr(ies) stayed unfrozen", failed);
        }
    }

    /**
     * Runs each registry's bake callbacks, as NeoForge's patched freeze does.
     * Mods build their look-up tables from a finished registry there: Create
     * sorts its fan processing types when its registry is baked, and with
     * nothing baked no fan washed, smelted, smoked or haunted anything.
     * The game's own registries are left as they were.
     */
    private static void bakeAll(ClassLoader loader) throws Exception {
        Class<?> base = find(loader, REGISTRIES + "BaseMappedRegistry");
        Class<?> callback = find(loader, REGISTRIES + "callback.BakeCallback");

        if (base == null || callback == null) {
            return;
        }

        java.lang.reflect.Field callbacks = base.getDeclaredField("bakeCallbacks");
        callbacks.setAccessible(true);
        java.lang.reflect.Method onBake = callback.getMethod("onBake", find(loader, "net.minecraft.core.Registry"));
        Object root = find(loader, "net.minecraft.core.registries.BuiltInRegistries").getField("REGISTRY").get(null);
        int baked = 0;

        for (Object registry : (Iterable<?>) root) {
            // The game's own registries were never baked here, and Octo gives
            // block states their ids itself: only the mods' registries are.
            if (!base.isInstance(registry) || String.valueOf(registry.getClass().getMethod("key").invoke(registry))
                    .contains("minecraft:root / minecraft:")) {
                continue;
            }

            for (Object each : new java.util.ArrayList<>((java.util.List<?>) callbacks.get(registry))) {
                try {
                    onBake.invoke(each, registry);
                    baked++;
                } catch (Throwable e) {
                    Failures.rethrowIfFatal(e);
                    LOG.warn("baking {} failed: {}", registry, Failures.describe(Failures.unwrap(e)));
                }
            }
        }

        LOG.debug("{} registry bake callback(s) run", baked);
    }

    private interface Step {
        void run() throws Exception;
    }

    private static boolean step(String what, Step step) {
        try {
            step.run();
            return true;
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            Throwable cause = Failures.unwrap(e);
            LOG.warn("NeoForge registration could not {}: {}", what, Failures.describe(cause));
            OctoLog.detail(cause);
            return false;
        }
    }

    private static void call(Class<?> owner, String method) throws Exception {
        owner.getMethod(method).invoke(null);
    }

    private static Class<?> find(ClassLoader loader, String name) {
        try {
            return Class.forName(name, true, loader);
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            return null;
        }
    }
}
