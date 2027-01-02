package studios.milkdromeda.octo.bridge;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import studios.milkdromeda.octo.bridge.forge.ForgeBuses;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * The registries mods have filled from data packs: the Aether's moas, Create's
 * potato cannon ammunition.
 *
 * <p>NeoForge has mods name them in an event and adds them to the game's own
 * lists of what a world loads and of what clients are told. The game's lists
 * are fixed and nothing but a patched game asks NeoForge for its own, so Octo
 * adds them ({@link studios.milkdromeda.octo.transform.WorldDataHook} has the
 * lists made here).
 */
public final class DataRegistries {
    private static final OctoLog LOG = OctoLog.of(DataRegistries.class);
    private static final String NEOFORGE = "net.neoforged.neoforge.registries.";
    private static final String WORLD = "WORLD_REGISTRIES";
    private static final String SYNCHRONIZED = "SYNCHRONIZED_REGISTRIES";

    /** The game's lists, by field, holding what was added before the game made them. */
    private static final Map<String, List<Object>> LISTS = new ConcurrentHashMap<>();

    private DataRegistries() {
    }

    /** One of the game's lists, as one that can be added to. */
    public static List<?> open(List<?> given, String name) {
        List<Object> list = LISTS.computeIfAbsent(name, ignored -> new ArrayList<>());
        list.addAll(0, given);
        return list;
    }

    /** A registry's directory: a mod's is under the mod's own name. */
    public static String directory(String path, Object key) {
        Object id = call(call(key, "identifier"), "getNamespace");
        return id == null || id.equals("minecraft") || path.startsWith(id + "/") ? path : id + "/" + path;
    }

    /** Asks mods for their registries, in the event each knows, and adds them to the game's lists. */
    public static void collect(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> hooks = load(loader, NEOFORGE + "DataPackRegistriesHooks");

        // What the event NeoForge has just posted gathered.
        if (hooks != null) {
            for (String name : List.of(WORLD, "SYNCED_REGISTRIES")) {
                Object group = field(hooks, null, name);

                if (group != null && field(group.getClass(), group, "registryData") instanceof List<?> gathered) {
                    for (Object data : List.copyOf(gathered)) {
                        add(name.equals(WORLD) ? WORLD : SYNCHRONIZED, data);
                    }
                }
            }
        }

        // The event until 1.21.11, which nothing posts any more.
        Class<?> before = load(loader, NEOFORGE + "DataPackRegistryEvent$NewRegistry");

        if (before == null) {
            return;
        }

        Object event = before.getConstructor().newInstance();
        ForgeBuses.postToEveryMod(event);

        if (!(field(before, event, "registryDataList") instanceof List<?> asked)) {
            return;
        }

        for (Object one : asked) {
            Object data = field(one.getClass(), one, "loaderData");
            Object network = field(one.getClass(), one, "networkCodec");
            add(WORLD, data);

            if (network != null) {
                add(SYNCHRONIZED, withCodec(data, network));
            }
        }
    }

    private static void add(String name, Object data) {
        Object key = call(data, "key");
        List<Object> list = LISTS.computeIfAbsent(name, ignored -> new ArrayList<>());

        if (list.stream().noneMatch(there -> key.equals(call(there, "key")))) {
            list.add(data);
            LOG.debug("{}: {}", name, key);
        }
    }

    private static Object withCodec(Object data, Object codec) throws ReflectiveOperationException {
        for (Constructor<?> constructor : data.getClass().getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 2) {
                constructor.setAccessible(true);
                return constructor.newInstance(call(data, "key"), codec);
            }
        }

        throw new NoSuchMethodException(data.getClass().getName() + ".<init>(key, codec)");
    }

    private static Class<?> load(ClassLoader loader, String name) {
        try {
            return loader.loadClass(name);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private static Object field(Class<?> owner, Object target, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static Object call(Object target, String name) {
        if (target == null) {
            return null;
        }

        try {
            Method method = target.getClass().getMethod(name);
            method.setAccessible(true);
            return method.invoke(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}
