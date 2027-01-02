package studios.milkdromeda.octo.bridge.forge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * What the game's classes answer to the methods the loaders' extension
 * interfaces leave to their patches ({@code ExtensionBodies} writes the calls).
 *
 * <p>Reached from both loaders' interfaces, whose own classes are the loader
 * API's and only known by reflection here. A method nothing is written for
 * answers a default and is named in the log once.
 */
public final class Extensions {
    private static final OctoLog LOG = OctoLog.of(Extensions.class);

    private interface Answer {
        Object of(Object self, Object[] arguments) throws ReflectiveOperationException;
    }

    /** What the patches keep in fields of their own, by what it is of. */
    private static final Map<Object, Map<Object, Object>> KEPT = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<String, Answer> ANSWERS = new HashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static volatile double largest = 2;

    static {
        ANSWERS.put("KeyMapping.getKey", (key, none) -> field(key, "key"));
        ANSWERS.put("KeyMapping.getKeyModifier",
                (key, none) -> kept(key, "modifier", constant("client.settings.KeyModifier", "NONE")));
        ANSWERS.put("KeyMapping.getDefaultKeyModifier",
                (key, none) -> kept(key, "default modifier", constant("client.settings.KeyModifier", "NONE")));
        ANSWERS.put("KeyMapping.getKeyConflictContext",
                (key, none) -> kept(key, "context", constant("client.settings.KeyConflictContext", "UNIVERSAL")));
        ANSWERS.put("KeyMapping.setKeyConflictContext", (key, context) -> keep(key, "context", context[0]));
        ANSWERS.put("KeyMapping.setKeyModifierAndCode", (key, taken) -> {
            keep(key, "modifier", taken[0]);
            call(key, "setKey", taken[1]);
            method(key.getClass(), "resetMapping").invoke(null);
            return null;
        });

        ANSWERS.put("Level.getMaxEntityRadius", (level, none) -> largest);
        ANSWERS.put("Level.increaseMaxEntityRadius", (level, size) -> largest = Math.max(largest, (Double) size[0]));

        ANSWERS.put("BaseRailBlock.isFlexibleRail", (rail, asked) -> !(Boolean) call(rail, "isStraight"));
        ANSWERS.put("BaseRailBlock.getRailDirection",
                (rail, asked) -> call(asked[0], "getValue", call(rail, "getShapeProperty")));

        ANSWERS.put("Entity.isAddedToLevel", (entity, none) -> {
            Object level = call(entity, "level");
            return level != null && call(level, "getEntity", call(entity, "getId")) == entity;
        });
        ANSWERS.put("Entity.onAddedToLevel", (entity, none) -> null);
        ANSWERS.put("Entity.onRemovedFromLevel", (entity, none) -> null);
        ANSWERS.put("Entity.revive", (entity, none) -> call(entity, "unsetRemoved"));
        ANSWERS.put("Entity.captureDrops", (entity, taken) ->
                taken.length == 0 ? kept(entity, "drops", null) : keep(entity, "drops", taken[0]));
        ANSWERS.put("BlockEntity.getPersistentData", (entity, none) -> {
            Object tag = kept(entity, "data", null);

            if (tag == null) {
                tag = Class.forName("net.minecraft.nbt.CompoundTag", true, entity.getClass().getClassLoader())
                        .getConstructor().newInstance();
                keep(entity, "data", tag);
            }

            return tag;
        });
        ANSWERS.put("Item.isCombineRepairable", (item, stack) -> call(stack[0], "isDamageableItem"));

        ANSWERS.put("Registry.containsValue", (registry, value) -> call(registry, "getKey", value[0]) != null);
        ANSWERS.put("Registry.getMaxId", (registry, none) -> (Integer) call(registry, "size") - 1);
        ANSWERS.put("Registry.doesSync", (registry, none) -> false);
        ANSWERS.put("Registry.getId", (registry, key) -> {
            // By its name, which the game's own takes only a value for.
            Object value = call(registry, "getValue", key[0]);
            return value == null ? -1 : call(registry, "getId", value);
        });
        ANSWERS.put("Registry.resolve", (registry, name) -> name[0]);
        ANSWERS.put("Registry.getDataMap", (registry, type) -> Map.of());
        ANSWERS.put("Registry.addCallback", (registry, callback) -> null);
        ANSWERS.put("Registry.addAlias", (registry, names) -> null);

        // What renderers keep with the state of what they draw.
        ANSWERS.put("EntityRenderState.getRenderData", (state, key) -> kept(state, key[0], null));
        ANSWERS.put("EntityRenderState.setRenderData", (state, pair) -> keep(state, pair[0], pair[1]));
    }

    private Extensions() {
    }

    /** What {@code self} answers to a method no patch gave it. */
    public static Object call(String method, String descriptor, Object self, Object[] arguments) {
        Answer answer = ANSWERS.get(method);

        if (answer == null && method.endsWith(".getRenderData") || method.endsWith(".setRenderData")) {
            answer = ANSWERS.get("EntityRenderState" + method.substring(method.lastIndexOf('.')));
        }

        try {
            if (answer != null) {
                return orDefault(answer.of(self, arguments), descriptor);
            }

            if (REPORTED.add(method)) {
                LOG.debug("{} is the loaders' own and nothing answers it here; a default does", method);
            }
        } catch (Throwable e) {
            Throwable cause = Failures.unwrap(e);
            Failures.rethrowIfFatal(cause);

            if (REPORTED.add(method)) {
                LOG.warn("{} could not be answered: {}", method, Failures.describe(cause));
                OctoLog.detail(cause);
            }
        }

        return orDefault(null, descriptor);
    }

    /** Keeps what a mod's constructor gave a key beyond what the game's own takes. */
    public static void key(Object key, Object context, Object modifier) {
        keep(key, "context", context);
        keep(key, "modifier", modifier);
        keep(key, "default modifier", modifier);
    }

    private static Object orDefault(Object answer, String descriptor) {
        return answer != null ? answer : switch (descriptor.charAt(descriptor.indexOf(')') + 1)) {
            case 'Z' -> false;
            case 'I' -> 0;
            case 'J' -> 0L;
            case 'F' -> 0F;
            case 'D' -> 0D;
            case 'B' -> (byte) 0;
            case 'S' -> (short) 0;
            case 'C' -> (char) 0;
            default -> null;
        };
    }

    private static Object kept(Object of, Object name, Object otherwise) {
        Map<Object, Object> kept = KEPT.get(of);
        Object value = kept == null ? null : kept.get(name);
        return value == null ? otherwise : value;
    }

    private static Object keep(Object of, Object name, Object value) {
        Map<Object, Object> kept = KEPT.computeIfAbsent(of, key -> new ConcurrentHashMap<>());
        return value == null ? kept.remove(name) : kept.put(name, value);
    }

    private static Object constant(String type, String name) {
        return GameEvents.constant(type, name);
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        for (Class<?> type = of.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(of);
            } catch (NoSuchFieldException e) {
                // One class up.
            }
        }

        throw new NoSuchFieldException(of.getClass().getName() + "." + name);
    }

    private static Object call(Object of, String name, Object... arguments) throws ReflectiveOperationException {
        return method(of.getClass(), name, arguments).invoke(of, arguments);
    }

    private static boolean takes(Method method, String name, Object[] arguments) {
        if (!method.getName().equals(name) || method.getParameterCount() != arguments.length || method.isBridge()) {
            return false;
        }

        for (int i = 0; i < arguments.length; i++) {
            Class<?> parameter = method.getParameterTypes()[i];

            if (arguments[i] != null && !parameter.isPrimitive() && !parameter.isInstance(arguments[i])) {
                return false;
            }
        }

        return true;
    }

    private static Method method(Class<?> type, String name, Object... arguments) throws NoSuchMethodException {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            for (Method method : at.getDeclaredMethods()) {
                if (takes(method, name, arguments)) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }

        for (Method method : type.getMethods()) {
            if (takes(method, name, arguments)) {
                method.setAccessible(true);
                return method;
            }
        }

        throw new NoSuchMethodException(type.getName() + "." + name);
    }
}
