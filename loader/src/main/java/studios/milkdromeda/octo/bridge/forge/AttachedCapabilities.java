package studios.milkdromeda.octo.bridge.forge;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * Forge's capabilities on the game's own entities, block entities, levels,
 * chunks and item stacks.
 *
 * <p>A Forge mod keeps what it knows about a player or a level in an object
 * it attaches when {@code AttachCapabilitiesEvent} comes, and asks for again
 * with {@code player.getCapability(...)}. Forge's patches make those game
 * classes its {@code CapabilityProvider}s; here {@code
 * AttachedCapabilitiesHook} gives them the method, and the event is posted
 * the first time one is asked.
 */
public final class AttachedCapabilities {
    private static final OctoLog LOG = OctoLog.of(AttachedCapabilities.class);
    private static final String CAPABILITIES = "net.minecraftforge.common.capabilities.";
    private static final String KEY = "ForgeCaps";
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private AttachedCapabilities() {
    }

    /** A game object with room for what is attached to it. */
    public interface Holder {
        Object octo$capabilities();

        void octo$capabilities(Object value);
    }

    /** What is attached to one object. */
    private static final class Attached {
        /** Forge's dispatcher over everything attached; {@code null} when nothing is, or nothing is yet. */
        private Object dispatcher;
        private boolean gathered;
        /** What a save had for them, until they are made. */
        private Object saved;
    }

    private static Attached of(Object holder) {
        Holder room = (Holder) holder;
        Object found = room.octo$capabilities();

        if (found == null) {
            found = new Attached();
            room.octo$capabilities(found);
        }

        return (Attached) found;
    }

    /** {@code holder.getCapability(capability, side)}. */
    public static Object get(Object holder, Object capability, Object side) {
        ClassLoader loader = holder.getClass().getClassLoader();

        try {
            Object dispatcher = gather(holder);

            if (dispatcher != null && capability != null) {
                Object found = Forge.of(loader).getCapability.invoke(dispatcher, capability, side);

                if (found != null && (boolean) Forge.of(loader).isPresent.invoke(found)) {
                    return found;
                }
            }

            Object own = capability == null ? null : Forge.of(loader).container(holder, capability, side);
            return own != null ? own : Forge.of(loader).nothing;
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            report("ask " + holder.getClass().getName(), Failures.unwrap(e));
            return Forge.of(loader).nothing;
        }
    }

    /** Has the mods attach what they have for an object, the first time it matters. */
    private static synchronized Object gather(Object holder) throws ReflectiveOperationException {
        Attached attached = of(holder);

        if (attached.gathered) {
            return attached.dispatcher;
        }

        attached.gathered = true;
        Class<?> base = BASE.get(holder.getClass());
        Object event = GameEvents.make("event.AttachCapabilitiesEvent", base, holder);

        if (event == null) {
            event = GameEvents.make("event.AttachCapabilitiesEvent$" + NESTED.getOrDefault(base.getSimpleName(), ""),
                    holder);
        }

        Object parent = itemProvider(holder);

        if (event == null || !ForgeBuses.forgeWants(event.getClass()) && parent == null) {
            return null;
        }

        ForgeBuses.postForge(event);
        Map<?, ?> made = (Map<?, ?>) event.getClass().getMethod("getCapabilities").invoke(event);

        if (made.isEmpty() && parent == null) {
            return null;
        }

        List<?> listeners = (List<?>) event.getClass().getMethod("getListeners").invoke(event);
        Forge forge = Forge.of(holder.getClass().getClassLoader());
        attached.dispatcher = forge.dispatcher.newInstance(made, listeners, parent);
        Object saved = attached.saved;
        attached.saved = null;

        if (base.getSimpleName().equals("Level")) {
            Object dispatcher = attached.dispatcher;
            Object kept = forge.levelCaps.invoke(null, holder, (Supplier<Object>) () -> write(dispatcher));
            saved = kept != null ? kept : saved;
        }

        if (saved != null) {
            read(attached.dispatcher, saved);
        }

        return attached.dispatcher;
    }

    /** Forge's names for the event about each kind of holder, in the releases that gave each its own. */
    private static final Map<String, String> NESTED = Map.of("Entity", "Entities", "BlockEntity", "BlockEntities",
            "Level", "Levels", "LevelChunk", "LevelChunks", "ItemStack", "ItemStacks");

    /** The game class an object is attached to as: {@code Entity} for a pig, as mods ask for. */
    private static final ClassValue<Class<?>> BASE = new ClassValue<>() {
        @Override
        protected Class<?> computeValue(Class<?> type) {
            for (Class<?> at = type; at != null; at = at.getSuperclass()) {
                if (List.of(at.getInterfaces()).contains(Holder.class)) {
                    return at;
                }
            }

            return type;
        }
    };

    /** What an item's own class provides for a stack of it: {@code item.initCapabilities(stack, null)}. */
    private static Object itemProvider(Object holder) {
        if (!BASE.get(holder.getClass()).getSimpleName().equals("ItemStack")) {
            return null;
        }

        try {
            Object item = holder.getClass().getMethod("getItem").invoke(holder);
            Optional<Method> own = ITEM_CAPABILITIES.computeIfAbsent(item.getClass(), type -> {
                for (Method method : type.getMethods()) {
                    if (method.getName().equals("initCapabilities") && method.getParameterCount() == 2
                            && !method.getDeclaringClass().isInterface()) {
                        method.setAccessible(true);
                        return Optional.of(method);
                    }
                }

                return Optional.empty();
            });
            return own.isEmpty() ? null : own.get().invoke(item, holder, null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            report("make an item's", Failures.unwrap(e));
            return null;
        }
    }

    private static final Map<Class<?>, Optional<Method>> ITEM_CAPABILITIES = new ConcurrentHashMap<>();

    // ----------------------------------------------------------------- saving

    /** As an entity is saved: what is attached to it that can be. */
    public static void save(Object holder, Object output) {
        Attached attached = (Attached) ((Holder) holder).octo$capabilities();

        if (attached != null) {
            EntityData.save(KEY, attached.dispatcher != null ? write(attached.dispatcher) : attached.saved, output);
        }
    }

    /** As an entity is read: kept for what will be attached, or given to what already is. */
    public static void load(Object holder, Object input) {
        Object tag = EntityData.load(KEY, input);

        if (tag == null) {
            return;
        }

        Attached attached = of(holder);

        if (attached.dispatcher != null) {
            read(attached.dispatcher, tag);
        } else {
            attached.saved = tag;
        }
    }

    private static Object write(Object dispatcher) {
        try {
            for (Method method : dispatcher.getClass().getMethods()) {
                if (method.getName().equals("serializeNBT") && !method.isBridge()) {
                    return withoutNothing(method.invoke(dispatcher, arguments(dispatcher, method, null)));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            report("save", Failures.unwrap(e));
        }

        return null;
    }

    /**
     * A tag without the entries that are no tag at all. What a mod could not
     * save it may still have put there, and one such entry stops the game
     * from saving the whole level.
     */
    private static Object withoutNothing(Object tag) throws ReflectiveOperationException {
        if (tag == null || !tag.getClass().getName().equals("net.minecraft.nbt.CompoundTag")) {
            return tag;
        }

        Method get = tag.getClass().getMethod("get", String.class);

        for (Object key : List.copyOf((Set<?>) tag.getClass().getMethod("keySet").invoke(tag))) {
            Object value = get.invoke(tag, key);

            if (value == null) {
                tag.getClass().getMethod("remove", String.class).invoke(tag, key);
            } else {
                withoutNothing(value);
            }
        }

        return tag;
    }

    private static void read(Object dispatcher, Object tag) {
        try {
            for (Method method : dispatcher.getClass().getMethods()) {
                if (method.getName().equals("deserializeNBT") && !method.isBridge()) {
                    method.invoke(dispatcher, arguments(dispatcher, method, tag));
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            report("read", Failures.unwrap(e));
        }
    }

    /** Forge's later dispatchers take the registries first, to read item stacks with. */
    private static Object[] arguments(Object dispatcher, Method method, Object tag)
            throws ReflectiveOperationException {
        Class<?>[] types = method.getParameterTypes();
        Object[] out = new Object[types.length];

        for (int i = 0; i < types.length; i++) {
            out[i] = tag != null && types[i].isInstance(tag) ? tag : Class.forName(
                    "net.minecraft.core.RegistryAccess", true, dispatcher.getClass().getClassLoader())
                    .getField("EMPTY").get(null);
        }

        return out;
    }

    // ------------------------------------------------------------------ types

    /**
     * {@code CapabilityToken.getType()}: the class the mod wrote between the
     * angle brackets of {@code new CapabilityToken<IThing>() {}}, which Forge
     * writes into each such class as it is loaded.
     */
    public static String typeOf(Object token) {
        for (Class<?> at = token.getClass(); at != null; at = at.getSuperclass()) {
            if (at.getGenericSuperclass() instanceof ParameterizedType parent) {
                Type argument = parent.getActualTypeArguments()[0];
                Type raw = argument instanceof ParameterizedType inner ? inner.getRawType() : argument;

                if (raw instanceof Class<?> type) {
                    return type.getName().replace('.', '/').intern();
                }
            }
        }

        throw new IllegalStateException(token.getClass().getName() + " does not say which capability it is for");
    }

    /** Has the mods name the capabilities they have, as Forge does once everything is registered. */
    public static void register() {
        try {
            GameEvents.postForgeToMods("common.capabilities.RegisterCapabilitiesEvent");
        } catch (RuntimeException e) {
            report("register", e);
        }
    }

    /** Forge's half, by reflection: the loader is not compiled against it. */
    private static final class Forge {
        private static volatile Forge instance;

        private final Method getCapability;
        private final Method isPresent;
        private final Constructor<?> dispatcher;
        private final Method levelCaps;
        private final Object nothing;
        private final Method lazy;
        private final Class<?> container;
        private final Constructor<?> wrapper;
        private final Class<?> supplier;

        static Forge of(ClassLoader loader) {
            Forge known = instance;

            if (known == null) {
                try {
                    known = new Forge(loader);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Forge's capabilities are not as expected", e);
                }

                instance = known;
            }

            return known;
        }

        private Forge(ClassLoader loader) throws ReflectiveOperationException {
            Class<?> provider = Class.forName(CAPABILITIES + "ICapabilityProvider", true, loader);
            Class<?> capability = Class.forName(CAPABILITIES + "Capability", true, loader);
            Class<?> optional = Class.forName("net.minecraftforge.common.util.LazyOptional", true, loader);
            getCapability = provider.getMethod("getCapability", capability,
                    Class.forName("net.minecraft.core.Direction", false, loader));
            isPresent = optional.getMethod("isPresent");
            nothing = optional.getMethod("empty").invoke(null);
            dispatcher = Class.forName(CAPABILITIES + "CapabilityDispatcher", true, loader)
                    .getDeclaredConstructor(Map.class, List.class, provider);
            dispatcher.setAccessible(true);
            levelCaps = Class.forName("octo.legacy.LevelCaps", true, loader).getMethod("open", Object.class,
                    Supplier.class);
            supplier = Class.forName("net.minecraftforge.common.util.NonNullSupplier", false, loader);
            lazy = optional.getMethod("of", supplier);
            container = Class.forName("net.minecraft.world.Container", false, loader);
            wrapper = Class.forName("net.minecraftforge.items.wrapper.InvWrapper", true, loader)
                    .getConstructor(container);
        }

        /** What Forge's patches have the game's own containers answer: their slots. */
        private Object container(Object holder, Object capability, Object side) throws ReflectiveOperationException {
            if (!container.isInstance(holder) || !"net/minecraftforge/items/IItemHandler".equals(
                    capability.getClass().getMethod("getName").invoke(capability))) {
                return null;
            }

            Object slots = wrapper.newInstance(holder);
            return lazy.invoke(null, Proxy.newProxyInstance(supplier.getClassLoader(), new Class<?>[] { supplier },
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "get" -> slots;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        default -> "the slots of " + holder;
                    }));
        }
    }

    private static void report(String what, Throwable e) {
        Throwable cause = e instanceof InvocationTargetException invoked ? invoked.getCause() : e;

        if (REPORTED.add(what + cause.getClass().getName())) {
            LOG.warn("could not {} capabilities: {}", what, Failures.describe(cause));
            OctoLog.detail(cause);
        }
    }
}
