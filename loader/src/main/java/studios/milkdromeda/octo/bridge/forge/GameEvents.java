package studios.milkdromeda.octo.bridge.forge;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Posts what NeoForge's and Forge's patched game would, from places in an
 * unpatched one: the game bridges ask the questions, and this makes the event
 * of whichever loader has a listener for it.
 *
 * <p>Events are named the way both loaders file them, {@code
 * event.entity.EntityJoinLevelEvent}, and made by reflection: their classes
 * are the loader API's, which the bridges are not built against.
 */
public final class GameEvents {
    private static final OctoLog LOG = OctoLog.of(GameEvents.class);
    private static final String NEO = "net.neoforged.neoforge.";
    private static final String FORGE = "net.minecraftforge.";

    private static final Map<String, Optional<Class<?>>> TYPES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Map<Integer, Optional<Constructor<?>>>> MAKERS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Map<String, Optional<Method>>> METHODS = new ConcurrentHashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private static volatile ClassLoader game;

    private GameEvents() {
    }

    /** Says which class loader the game, and the loader API made for it, are in. */
    public static void in(ClassLoader loader) {
        game = loader;
    }

    /** What became of an event: nothing, when nobody listens for one. */
    public static final class Fired {
        private static final Fired NOTHING = new Fired(null, null);

        private final Object neo;
        private final Object forge;

        private Fired(Object neo, Object forge) {
            this.neo = neo;
            this.forge = forge;
        }

        public boolean heard() {
            return neo != null || forge != null;
        }

        public boolean canceled() {
            return canceled(neo) || canceled(forge);
        }

        private static boolean canceled(Object event) {
            return event instanceof net.neoforged.bus.api.Event neo ? neo.isCanceled()
                    : event instanceof net.minecraftforge.eventbus.api.Event forge && forge.isCanceled();
        }

        /** What the event answers to a method now, or the value given when it has no such method or nobody heard it. */
        @SuppressWarnings("unchecked")
        public <T> T get(String method, T otherwise) {
            for (Object event : new Object[] { neo, forge }) {
                if (event == null) {
                    continue;
                }

                Optional<Method> found = METHODS.computeIfAbsent(event.getClass(), type -> new ConcurrentHashMap<>())
                        .computeIfAbsent(method, name -> method(event.getClass(), name));

                if (found.isEmpty()) {
                    continue;
                }

                try {
                    return (T) found.get().invoke(event);
                } catch (ReflectiveOperationException e) {
                    report(event.getClass().getName(), Failures.unwrap(e));
                }
            }

            return otherwise;
        }

        private static Optional<Method> method(Class<?> type, String name) {
            try {
                Method method = type.getMethod(name);
                method.setAccessible(true);
                return Optional.of(method);
            } catch (NoSuchMethodException e) {
                return Optional.empty();
            }
        }
    }

    /** Whether making the event is worth it: asked first where one comes every tick. */
    public static boolean wanted(String name) {
        Class<?> neo = type(NEO + name);

        if (neo != null && ForgeBuses.commonNeoBus().wants(neo)) {
            return true;
        }

        Class<?> forge = type(FORGE + name);
        return forge != null && ForgeBuses.forgeWants(forge);
    }

    /** Makes the event and posts it on the loaders' game buses. */
    public static Fired post(String name, Object... arguments) {
        return postAny(name, new Object[][] { arguments });
    }

    /** The same for an event that took other things in other releases: the first it can be made of are. */
    public static Fired postAny(String name, Object[]... shapes) {
        Class<?> neo = type(NEO + name);
        Class<?> forge = type(FORGE + name);
        boolean neoWants = neo != null && ForgeBuses.commonNeoBus().wants(neo);
        boolean forgeWants = forge != null && ForgeBuses.forgeWants(forge);

        if (!neoWants && !forgeWants) {
            return Fired.NOTHING;
        }

        Object made = neoWants ? makeAny(neo, shapes) : null;
        Object madeForge = forgeWants ? makeAny(forge, shapes) : null;

        if (made != null) {
            ForgeBuses.commonNeoBus().postAny(made);
        }

        if (madeForge != null) {
            ForgeBuses.postForge(madeForge);
        }

        return made == null && madeForge == null ? Fired.NOTHING : new Fired(made, madeForge);
    }

    /** Makes one of Forge's events and posts it on Forge's game bus alone, where NeoForge's is made another way. */
    static Fired postForge(String name, Object... arguments) {
        Class<?> forge = type(FORGE + name);

        if (forge == null || !ForgeBuses.forgeWants(forge)) {
            return Fired.NOTHING;
        }

        Object made = make(forge, arguments);

        if (made == null) {
            return Fired.NOTHING;
        }

        ForgeBuses.postForge(made);
        return new Fired(null, made);
    }

    /** Makes one of Forge's events and posts it on every mod's bus. */
    static void postForgeToMods(String name, Object... arguments) {
        Object made = make(type(FORGE + name), arguments);

        if (made != null) {
            ForgeBuses.postToEveryMod(made);
        }
    }

    /** A static field of one of Forge's classes; {@code null} where there is no such class or field. */
    static Object forgeConstant(String type, String field) {
        Class<?> found = type(FORGE + type);

        try {
            return found == null ? null : found.getField(field).get(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Makes an event of the kind mods hear on their own bus while the game starts, and posts it on every mod's. */
    public static Fired postToMods(String name, Object... arguments) {
        Object neo = make(type(NEO + name), arguments);
        Object forge = make(type(FORGE + name), arguments);

        if (neo != null) {
            net.neoforged.fml.ModLoader.postEventWrapContainerInModOrder((net.neoforged.bus.api.Event) neo);
        }

        if (forge != null) {
            ForgeBuses.postToEveryMod(forge);
        }

        return neo == null && forge == null ? Fired.NOTHING : new Fired(neo, forge);
    }

    /** Something of the loader API's, for an event's arguments; {@code null} where there is none. */
    public static Object make(String name, Object... arguments) {
        Object neo = make(type(NEO + name), arguments);
        return neo != null ? neo : make(type(FORGE + name), arguments);
    }

    /** A class of the loader API's; {@code null} where there is none. */
    public static Class<?> type(String name) {
        return TYPES.computeIfAbsent(name, GameEvents::find).orElse(null);
    }

    /** A static field of the loader API's. */
    public static Object constant(String type, String field) {
        for (String loader : new String[] { NEO, FORGE }) {
            Class<?> found = type(loader + type);

            if (found != null) {
                try {
                    Field constant = found.getField(field);
                    return constant.get(null);
                } catch (ReflectiveOperationException e) {
                    LOG.debug("{} has no {}", found.getName(), field);
                }
            }
        }

        return null;
    }

    static Optional<Class<?>> find(String name) {
        ClassLoader loader = game;

        // Asked of the jar first: the class loader stands in for missing
        // loader classes, and a stand-in event tells nobody anything.
        if (loader == null || loader.getResource(name.replace('.', '/') + ".class") == null
                && !(loader instanceof studios.milkdromeda.octo.launch.OctoClassLoader octo
                        && octo.providedBytes(name.replace('.', '/')) != null)) {
            return Optional.empty();
        }

        try {
            return Optional.of(Class.forName(name, true, loader));
        } catch (ClassNotFoundException | LinkageError e) {
            LOG.debug("{} could not be loaded: {}", name, e.toString());
            return Optional.empty();
        }
    }

    private static Object makeAny(Class<?> type, Object[]... shapes) {
        for (Object[] arguments : shapes) {
            Object made = make(type, arguments);

            if (made != null) {
                return made;
            }
        }

        return null;
    }

    private static Object make(Class<?> type, Object... arguments) {
        if (type == null) {
            return null;
        }

        Optional<Constructor<?>> maker = MAKERS.computeIfAbsent(type, ignored -> new ConcurrentHashMap<>())
                .computeIfAbsent(arguments.length, count -> maker(type, arguments));

        if (maker.isEmpty()) {
            return null;
        }

        try {
            return maker.get().newInstance(asTaken(maker.get(), arguments));
        } catch (InvocationTargetException | InstantiationException | IllegalAccessException
                | IllegalArgumentException e) {
            report(type.getName(), Failures.unwrap(e));
            return null;
        }
    }

    private static Optional<Constructor<?>> maker(Class<?> type, Object[] arguments) {
        for (Constructor<?> candidate : type.getDeclaredConstructors()) {
            if (candidate.getParameterCount() == arguments.length && accepts(candidate, arguments)) {
                candidate.setAccessible(true);
                return Optional.of(candidate);
            }
        }

        LOG.debug("{} cannot be made of what the game has; nobody is told", type.getName());
        return Optional.empty();
    }

    private static boolean accepts(Constructor<?> constructor, Object[] arguments) {
        Class<?>[] parameters = constructor.getParameterTypes();

        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isPrimitive() ? !holds(parameters[i], arguments[i])
                    : arguments[i] != null && !parameters[i].isInstance(arguments[i])) {
                return false;
            }
        }

        return true;
    }

    /** Whether something is a value of a primitive type, or a number that can be made one. */
    private static boolean holds(Class<?> primitive, Object value) {
        return primitive == boolean.class ? value instanceof Boolean : primitive == char.class
                ? value instanceof Character : value instanceof Number;
    }

    /** Numbers as the constructor takes them: how far something fell was a float, and is a double. */
    private static Object[] asTaken(Constructor<?> constructor, Object[] arguments) {
        Class<?>[] parameters = constructor.getParameterTypes();
        Object[] out = arguments.clone();

        for (int i = 0; i < out.length; i++) {
            if (out[i] instanceof Number number) {
                out[i] = switch (parameters[i].getName()) {
                    case "float" -> number.floatValue();
                    case "double" -> number.doubleValue();
                    case "int" -> number.intValue();
                    case "long" -> number.longValue();
                    default -> number;
                };
            }
        }

        return out;
    }

    private static void report(String event, Throwable e) {
        Failures.rethrowIfFatal(e);

        if (REPORTED.add(event + ":" + e.getClass().getName())) {
            LOG.warn("posting {} failed: {}", event, Failures.describe(e));
            OctoLog.detail(e);
        }
    }
}
