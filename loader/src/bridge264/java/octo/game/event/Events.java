package octo.game.event;

import studios.milkdromeda.octo.bridge.forge.GameEvents;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;

/** Short names for posting a loader's events, in the class loader they are in. */
public final class Events {
    static {
        GameEvents.in(Events.class.getClassLoader());
    }

    private Events() {
    }

    public static Fired post(String name, Object... arguments) {
        return GameEvents.post("event." + name, arguments);
    }

    public static boolean wanted(String name) {
        return GameEvents.wanted("event." + name);
    }

    public static Fired client(String name, Object... arguments) {
        return GameEvents.post("client.event." + name, arguments);
    }

    /** One that took other things in other releases: each list of them in turn. */
    public static Fired clientAny(String name, Object[]... shapes) {
        return GameEvents.postAny("client.event." + name, shapes);
    }

    public static Object[] of(Object... arguments) {
        return arguments;
    }

    public static boolean clientWanted(String name) {
        return GameEvents.wanted("client.event." + name);
    }

    public static Fired toMods(String name, Object... arguments) {
        return GameEvents.postToMods(name, arguments);
    }

    public static Object make(String name, Object... arguments) {
        return GameEvents.make(name, arguments);
    }

    public static Object constant(String type, String field) {
        return GameEvents.constant(type, field);
    }

    /** {@code false} for a game method that is to stop here, or {@code null} to let it go on. */
    static Boolean refused(Fired fired) {
        return fired.canceled() ? Boolean.FALSE : null;
    }

    /** The same for a method with nothing to answer. */
    static Object stopped(Fired fired) {
        return fired.canceled() ? fired : null;
    }
}
