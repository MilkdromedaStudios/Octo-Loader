package studios.milkdromeda.octo.bridge.forge;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.function.Supplier;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * Ticks, server life, commands, levels and players, told to Forge mods.
 *
 * <p>The points in the game are the ones NeoForge's events come from
 * ({@link NeoGameEvents}); what differs is what the events are called and how
 * they are made. Forge has had two kinds: until 1.21.6 one class for each
 * tick, with a phase, and since then a record for its start and another for
 * its end. Whichever the class path has is the one the mods here know.
 */
final class ForgeGameEvents {
    private static final OctoLog LOG = OctoLog.of(ForgeGameEvents.class);
    private static final String TICK = "event.TickEvent$";

    private ForgeGameEvents() {
    }

    private static void post(String name, Object... arguments) {
        GameEvents.postForge(name, arguments);
    }

    /** {@code TickEvent.Phase}, for the kind of tick events that have one; {@code null} for the other. */
    private static Object phase(boolean pre) {
        return GameEvents.forgeConstant(TICK + "Phase", pre ? "START" : "END");
    }

    private static Object side(boolean client) {
        return client ? net.minecraftforge.fml.LogicalSide.CLIENT : net.minecraftforge.fml.LogicalSide.SERVER;
    }

    static void clientTick(boolean pre) {
        Object phase = phase(pre);

        if (phase != null) {
            post(TICK + "ClientTickEvent", phase);
        } else {
            post(TICK + "ClientTickEvent$" + half(pre));
        }
    }

    static void serverTick(Object server, Object hasTime, boolean pre) {
        Object phase = phase(pre);

        if (phase != null) {
            post(TICK + "ServerTickEvent", phase, hasTime, server);
        } else {
            post(TICK + "ServerTickEvent$" + half(pre), hasTime, server);
        }
    }

    static void levelTick(Object level, Object hasTime, boolean pre) {
        Object phase = phase(pre);
        Object side = side(isClient(level));

        if (phase != null) {
            post(TICK + "LevelTickEvent", side, phase, level, hasTime);
        } else {
            post(TICK + "LevelTickEvent$" + half(pre), side, level, hasTime);
        }
    }

    static void playerTick(Object player, boolean pre) {
        Object phase = phase(pre);

        if (phase != null) {
            post(TICK + "PlayerTickEvent", phase, player);
        } else {
            post(TICK + "PlayerTickEvent$" + half(pre), player);
        }
    }

    static void renderTick(Object minecraft, float partial, boolean pre) {
        Object phase = phase(pre);

        if (phase != null) {
            post(TICK + "RenderTickEvent", phase, partial);
        }
    }

    private static String half(boolean pre) {
        return pre ? "Pre" : "Post";
    }

    private static boolean isClient(Object level) {
        try {
            return (boolean) level.getClass().getMethod("isClientSide").invoke(level);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    static void post(Object subject, String name) {
        post("event." + name, subject);
    }

    static void registerCommands(Object dispatcher, Object selection, Object context) {
        post("event.RegisterCommandsEvent", dispatcher, selection, context);
    }

    /**
     * The server that is running, and the way to its and the client's own
     * threads, where Forge keeps them for mods to ask.
     */
    static void currentServer(Object anchor, Object server) {
        ClassLoader loader = anchor.getClass().getClassLoader();
        set(loader, "net.minecraftforge.server.ServerLifecycleHooks", "currentServer", server);
        set(loader, "net.minecraftforge.common.util.LogicalSidedProvider", "server",
                server == null ? null : (Supplier<Object>) () -> server);
    }

    static void client(Object minecraft) {
        set(minecraft.getClass().getClassLoader(), "net.minecraftforge.common.util.LogicalSidedProvider", "client",
                (Supplier<Object>) () -> minecraft);
    }

    private static void set(ClassLoader loader, String type, String field, Object value) {
        Optional<Class<?>> found = GameEvents.find(type);

        if (found.isEmpty()) {
            return;
        }

        try {
            Field kept = found.get().getDeclaredField(field);
            kept.setAccessible(true);
            kept.set(null, value);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            Failures.rethrowIfFatal(e);
            LOG.debug("{}.{} could not be set: {}", type, field, e.toString());
        }
    }
}
