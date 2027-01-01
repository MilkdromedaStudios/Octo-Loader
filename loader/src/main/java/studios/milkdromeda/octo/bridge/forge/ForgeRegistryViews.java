package studios.milkdromeda.octo.bridge.forge;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * What {@code ForgeRegistries.BLOCKS} and its kin are: the game's own
 * registries, seen through Forge's interface.
 *
 * <p>Forge patches the game to build its registries around Forge's, so that
 * the two hold the same entries. On an unpatched game Forge's are there and
 * empty: a mod that asked for a pig by name, for every block, or whether an
 * item was in a tag was told there is no such thing. These ask the game's
 * registry each time, so what is registered later is seen too.
 */
public final class ForgeRegistryViews {
    private static final OctoLog LOG = OctoLog.of(ForgeRegistryViews.class);
    private static final String TAGS = "net.minecraftforge.registries.tags.";

    private ForgeRegistryViews() {
    }

    /**
     * Called as Forge looks up one of its registries for {@code ForgeRegistries}.
     *
     * @param forge Forge's own, or {@code null} when it keeps none of that name
     * @param key   the registry's key
     * @return a view of the game's registry of that name, or {@code forge} when the game has none
     */
    public static Object of(Object forge, Object key) {
        if (key == null) {
            return forge;
        }

        try {
            ClassLoader loader = key.getClass().getClassLoader();
            Class<?> view = Class.forName("net.minecraftforge.registries.IForgeRegistry", false, loader);
            Game game = new Game(loader);
            Object id = key.getClass().getMethod("identifier").invoke(key);
            Object root = Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, loader)
                    .getField("REGISTRY").get(null);
            Object registry = game.call(root, "getValue", new Class<?>[] { game.identifier }, id);
            return registry == null ? forge
                    : Proxy.newProxyInstance(loader, new Class<?>[] { view }, new View(game, registry, forge));
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            LOG.debug("{} is Forge's own registry and not the game's: {}", key,
                    Failures.describe(Failures.unwrap(e)));
            return forge;
        }
    }

    /** The game's registry methods, by reflection: the loader is not compiled against any game. */
    private static final class Game {
        final ClassLoader loader;
        final Class<?> registry;
        final Class<?> identifier;
        final Class<?> resourceKey;
        final Class<?> tagKey;
        private final Map<String, Method> methods = new ConcurrentHashMap<>();

        Game(ClassLoader loader) throws ClassNotFoundException {
            this.loader = loader;
            registry = Class.forName("net.minecraft.core.Registry", false, loader);
            identifier = Class.forName("net.minecraft.resources.Identifier", false, loader);
            resourceKey = Class.forName("net.minecraft.resources.ResourceKey", false, loader);
            tagKey = Class.forName("net.minecraft.tags.TagKey", false, loader);
        }

        Object call(Object of, String name, Class<?>[] types, Object... values) throws Throwable {
            return call(registry, of, name, types, values);
        }

        Object call(Class<?> owner, Object of, String name, Class<?>[] types, Object... values) throws Throwable {
            String key = owner.getName() + "." + name + Arrays.toString(types);
            Method method = methods.get(key);

            if (method == null) {
                method = owner.getMethod(name, types);
                methods.put(key, method);
            }

            try {
                return method.invoke(of, values);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        Object value(Object holder) throws Throwable {
            return call(Class.forName("net.minecraft.core.Holder", false, loader), holder, "value", new Class<?>[0]);
        }

        Class<?> forge(String name) throws ClassNotFoundException {
            return Class.forName(TAGS + name, false, loader);
        }
    }

    private static final Class<?>[] NONE = {};
    private static final Class<?>[] ANY = { Object.class };

    private abstract static class Handler implements InvocationHandler {
        @Override
        public final Object invoke(Object proxy, Method method, Object[] given) throws Throwable {
            Object[] arguments = given == null ? new Object[0] : given;

            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> describe();
                };
            }

            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, arguments);
            }

            return answer(proxy, method, arguments);
        }

        abstract String describe();

        abstract Object answer(Object proxy, Method method, Object[] arguments) throws Throwable;
    }

    private static final class View extends Handler {
        private final Game game;
        private final Object registry;
        private final Object forge;
        private volatile Object tags;

        View(Game game, Object registry, Object forge) {
            this.game = game;
            this.registry = registry;
            this.forge = forge;
        }

        @Override
        String describe() {
            return "Forge's view of " + registry;
        }

        private Object ask(String name, Class<?>[] types, Object... values) throws Throwable {
            return game.call(registry, name, types, values);
        }

        private Class<?> kind(Object key) {
            return game.identifier.isInstance(key) ? game.identifier
                    : game.resourceKey.isInstance(key) ? game.resourceKey : Object.class;
        }

        /** The holder of an entry, named or itself. */
        private Optional<?> holder(Object of) throws Throwable {
            Class<?> kind = kind(of);

            if (kind == Object.class) {
                return ((Optional<?>) ask("getResourceKey", ANY, of)).isEmpty() ? Optional.empty()
                        : Optional.of(ask("wrapAsHolder", ANY, of));
            }

            return (Optional<?>) ask("get", new Class<?>[] { kind }, of);
        }

        private Collection<Object> values() {
            List<Object> values = new ArrayList<>();
            ((Iterable<?>) registry).forEach((Consumer<Object>) values::add);
            return Collections.unmodifiableList(values);
        }

        @Override
        Object answer(Object proxy, Method method, Object[] arguments) throws Throwable {
            switch (method.getName()) {
                case "getRegistryKey" -> {
                    return ask("key", NONE);
                }
                case "getRegistryName" -> {
                    return game.call(game.resourceKey, ask("key", NONE), "identifier", NONE);
                }
                case "containsKey" -> {
                    return ask("containsKey", new Class<?>[] { game.identifier }, arguments);
                }
                case "containsValue" -> {
                    return ((Optional<?>) ask("getResourceKey", ANY, arguments)).isPresent();
                }
                case "isEmpty" -> {
                    return ((Set<?>) ask("keySet", NONE)).isEmpty();
                }
                case "getValue" -> {
                    return ask("getValue", new Class<?>[] { game.identifier }, arguments);
                }
                case "getResourceKey" -> {
                    return ask("getResourceKey", ANY, arguments);
                }
                case "getKey" -> {
                    Optional<?> key = (Optional<?>) ask("getResourceKey", ANY, arguments);
                    return key.isEmpty() ? null : game.call(game.resourceKey, key.get(), "identifier", NONE);
                }
                case "getDefaultKey" -> {
                    Class<?> defaulted = Class.forName("net.minecraft.core.DefaultedRegistry", false, game.loader);
                    return defaulted.isInstance(registry) ? game.call(defaulted, registry, "getDefaultKey", NONE) : null;
                }
                case "getKeys" -> {
                    return ask("keySet", NONE);
                }
                case "getValues" -> {
                    return values();
                }
                case "iterator" -> {
                    return values().iterator();
                }
                case "getEntries" -> {
                    return ask("entrySet", NONE);
                }
                case "getCodec" -> {
                    return ask("byNameCodec", NONE);
                }
                case "getHolder", "getDelegate" -> {
                    return holder(arguments[0]);
                }
                case "getDelegateOrThrow" -> {
                    return holder(arguments[0]).orElseThrow(() -> new IllegalArgumentException(
                            "Nothing is registered in " + registry + " for " + arguments[0]));
                }
                case "register" -> {
                    return register(arguments[0], arguments[1]);
                }
                case "tags" -> {
                    if (tags == null) {
                        tags = Proxy.newProxyInstance(game.loader, new Class<?>[] { game.forge("ITagManager") },
                                new Tags(game, registry));
                    }

                    return tags;
                }
                default -> {
                    if (forge == null) {
                        throw new UnsupportedOperationException(method + " of " + describe());
                    }

                    try {
                        method.setAccessible(true);
                        return method.invoke(forge, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }
            }
        }

        private Object register(Object name, Object value) throws Throwable {
            Object id = name instanceof String text
                    ? game.call(game.identifier, null, "parse", new Class<?>[] { String.class }, text) : name;
            game.call(null, "register", new Class<?>[] { game.registry, game.identifier, Object.class }, registry, id,
                    value);
            return null;
        }
    }

    private static final class Tags extends Handler {
        private final Game game;
        private final Object registry;

        Tags(Game game, Object registry) {
            this.game = game;
            this.registry = registry;
        }

        @Override
        String describe() {
            return "the tags of " + registry;
        }

        private Object tag(Object key) throws Throwable {
            return Proxy.newProxyInstance(game.loader, new Class<?>[] { game.forge("ITag") }, new Tag(game, registry, key));
        }

        @SuppressWarnings("unchecked")
        private Stream<Object> keys() throws Throwable {
            List<Object> keys = new ArrayList<>();
            Class<?> named = Class.forName("net.minecraft.core.HolderSet$Named", false, game.loader);

            for (Object set : ((Stream<Object>) game.call(registry, "getTags", NONE)).toList()) {
                keys.add(game.call(named, set, "key", NONE));
            }

            return keys.stream();
        }

        private Object keyFor(Object id) throws Throwable {
            return game.call(game.tagKey, null, "create", new Class<?>[] { game.resourceKey, game.identifier },
                    game.call(registry, "key", NONE), id);
        }

        private List<Object> all() throws Throwable {
            List<Object> all = new ArrayList<>();

            for (Object key : keys().toList()) {
                all.add(tag(key));
            }

            return all;
        }

        @Override
        Object answer(Object proxy, Method method, Object[] arguments) throws Throwable {
            return switch (method.getName()) {
                case "getTag" -> tag(arguments[0]);
                case "isKnownTagName" -> keys().anyMatch(arguments[0]::equals);
                case "getTagNames" -> keys();
                case "stream" -> all().stream();
                case "iterator" -> all().iterator();
                case "createTagKey", "createOptionalTagKey" -> keyFor(arguments[0]);
                case "getReverseTag" -> reverse(arguments[0]);
                // What an optional tag holds when no data pack has it: nothing reads that on this game.
                case "addOptionalTagDefaults" -> null;
                default -> throw new UnsupportedOperationException(method + " of " + describe());
            };
        }

        private Object reverse(Object value) throws Throwable {
            if (((Optional<?>) game.call(registry, "getResourceKey", ANY, value)).isEmpty()) {
                return Optional.empty();
            }

            Object holder = game.call(registry, "wrapAsHolder", ANY, value);
            Class<?> holders = Class.forName("net.minecraft.core.Holder", false, game.loader);
            return Optional.of(Proxy.newProxyInstance(game.loader, new Class<?>[] { game.forge("IReverseTag") },
                    new Handler() {
                        @Override
                        String describe() {
                            return "the tags " + value + " is in";
                        }

                        @Override
                        Object answer(Object proxy, Method method, Object[] arguments) throws Throwable {
                            return method.getName().equals("getTagKeys") ? game.call(holders, holder, "tags", NONE)
                                    : game.call(holders, holder, "is", new Class<?>[] { game.tagKey }, arguments);
                        }
                    }));
        }
    }

    private static final class Tag extends Handler {
        private final Game game;
        private final Object registry;
        private final Object key;

        Tag(Game game, Object registry, Object key) {
            this.game = game;
            this.registry = registry;
            this.key = key;
        }

        @Override
        String describe() {
            return "tag " + key;
        }

        private Optional<?> set() throws Throwable {
            return (Optional<?>) game.call(registry, "get", new Class<?>[] { game.tagKey }, key);
        }

        private List<Object> values() throws Throwable {
            List<Object> values = new ArrayList<>();
            Optional<?> set = set();

            if (set.isPresent()) {
                for (Object holder : (Iterable<?>) set.get()) {
                    values.add(game.value(holder));
                }
            }

            return values;
        }

        @Override
        Object answer(Object proxy, Method method, Object[] arguments) throws Throwable {
            return switch (method.getName()) {
                case "getKey" -> key;
                case "stream" -> values().stream();
                case "iterator" -> values().iterator();
                case "isEmpty" -> values().isEmpty();
                case "size" -> values().size();
                case "contains" -> values().contains(arguments[0]);
                case "isBound" -> set().isPresent();
                case "getRandomElement" -> {
                    List<Object> values = values();
                    yield values.isEmpty() ? Optional.empty() : Optional.of(values.get((int) game.call(
                            Class.forName("net.minecraft.util.RandomSource", false, game.loader), arguments[0],
                            "nextInt", new Class<?>[] { int.class }, values.size())));
                }
                default -> throw new UnsupportedOperationException(method + " of " + describe());
            };
        }
    }
}
