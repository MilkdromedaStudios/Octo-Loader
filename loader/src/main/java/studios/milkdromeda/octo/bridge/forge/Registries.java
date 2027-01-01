package studios.milkdromeda.octo.bridge.forge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/** The game's registries, as NeoForge's registration needs them answered. */
public final class Registries {
    private static final OctoLog LOG = OctoLog.of(Registries.class);

    /**
     * The vanilla registries whose entries make their own holders as they are
     * constructed, in one release or another: a block created after a freeze
     * needs the map for those back. Which do changes: a game event did until
     * 1.20.5, and a block entity type has since 26.1, so the class is asked.
     */
    private static final Map<String, String> INTRUSIVE = Map.of(
            "block", "net.minecraft.world.level.block.Block",
            "item", "net.minecraft.world.item.Item",
            "fluid", "net.minecraft.world.level.material.Fluid",
            "entity_type", "net.minecraft.world.entity.EntityType",
            "game_event", "net.minecraft.world.level.gameevent.GameEvent",
            "block_entity_type", "net.minecraft.world.level.block.entity.BlockEntityType");

    /** Every registry built to give intrusive holders, vanilla's or a mod's. */
    private static final Set<Object> BUILT_INTRUSIVE = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));

    /** Whether the game says so as it builds each, which newer ones do; the list above is then not asked. */
    private static volatile boolean told;

    private Registries() {
    }

    /** Called at the end of {@code MappedRegistry}'s constructor that says whether it gives intrusive holders. */
    public static void built(Object registry, boolean intrusive) {
        told = true;

        if (intrusive && registry != null) {
            BUILT_INTRUSIVE.add(registry);
        }
    }

    /**
     * Called first thing in {@code MappedRegistry.validateWrite}: whether an
     * entry may still go into this registry though it is frozen. Only while a
     * mod is taking its turn in start-up, and only into a registry whose
     * entries do not make their own holders, which a frozen one has no map for.
     */
    public static boolean allowsLateWrite(Object registry) {
        return ForgeBuses.isModActive() && !hasIntrusiveHolders(registry);
    }

    /** Called from the {@code unfreeze} added to {@code MappedRegistry}. */
    public static boolean hasIntrusiveHolders(Object registry) {
        if (told || BUILT_INTRUSIVE.contains(registry)) {
            return BUILT_INTRUSIVE.contains(registry);
        }

        try {
            Object key = registry.getClass().getMethod("key").invoke(registry);
            Object id = key.getClass().getMethod("identifier").invoke(key);
            String namespace = (String) id.getClass().getMethod("getNamespace").invoke(id);
            String path = (String) id.getClass().getMethod("getPath").invoke(id);
            return namespace.equals("minecraft") && INTRUSIVE.containsKey(path)
                    && makesItsHolder(Class.forName(INTRUSIVE.get(path), false, registry.getClass().getClassLoader()));
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            return false;
        }
    }

    /** Whether each of a class's objects carries the holder it made of itself. */
    static boolean makesItsHolder(Class<?> type) {
        for (Field field : type.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && field.getType().getName().equals("net.minecraft.core.Holder$Reference")) {
                return true;
            }
        }

        return false;
    }

    /**
     * Makes a registry ready to be frozen after mods registered in it.
     *
     * <p>A freeze that throws leaves the registry marked frozen and half made,
     * with no lookup of its entries' components: everything that asks an item
     * for one fails from then on. What it throws over is a mod's loss, not the
     * game's: an item that was made and never registered, because its maker
     * failed after it, and a tag that was asked for before the tags are read.
     */
    public static void settle(Object registry) {
        try {
            Class<?> type = registry.getClass();

            while (!type.getName().equals("net.minecraft.core.MappedRegistry")) {
                type = type.getSuperclass();

                if (type == null) {
                    return;
                }
            }

            if (field(type, "unregisteredIntrusiveHolders", registry) instanceof Map<?, ?> left && !left.isEmpty()) {
                LOG.warn("{} entr(ies) of {} were made and never registered; they are not in the game", left.size(),
                        registry);
                left.clear();
            }

            if (field(type, "frozenTags", registry) instanceof Map<?, ?> tags) {
                for (Object tag : tags.values()) {
                    if (!(boolean) method(tag.getClass(), "isBound").invoke(tag)) {
                        method(tag.getClass(), "bind", List.class).invoke(tag, List.of());
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.debug("{} is frozen as it is: {}", registry, e.toString());
        }
    }

    private static Object field(Class<?> owner, String name, Object of) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    private static Method method(Class<?> owner, String name, Class<?>... types) throws NoSuchMethodException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException e) {
                // Further up.
            }
        }

        throw new NoSuchMethodException(owner.getName() + "." + name);
    }
}
