package octo.game;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Members of the game that are closed, for the few things only they can answer. */
public final class Hidden {
    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();

    private Hidden() {
    }

    private static Field field(Class<?> owner, String name) {
        return FIELDS.computeIfAbsent(owner.getName() + "." + name, key -> {
            try {
                Field field = owner.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                throw new IllegalStateException(owner.getName() + " has no " + name, e);
            }
        });
    }

    @SuppressWarnings("unchecked")
    public static <T> T read(Class<?> owner, String name, Object of) {
        try {
            return (T) field(owner, name).get(of);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void write(Class<?> owner, String name, Object of, Object value) {
        try {
            field(owner, name).set(of, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Calls the one method of that name that takes as many values. */
    @SuppressWarnings("unchecked")
    public static <T> T call(Class<?> owner, String name, Object of, Object... values) {
        Method method = METHODS.computeIfAbsent(owner.getName() + "." + name + "/" + values.length, key -> {
            for (Method candidate : owner.getDeclaredMethods()) {
                if (candidate.getName().equals(name) && candidate.getParameterCount() == values.length
                        && !candidate.isBridge()) {
                    candidate.setAccessible(true);
                    return candidate;
                }
            }

            throw new IllegalStateException(owner.getName() + " has no " + name);
        });

        try {
            return (T) method.invoke(of, values);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw sneak(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneak(Throwable e) throws E {
        throw (E) e;
    }

    /** Makes one with the constructor that takes as many values. */
    @SuppressWarnings("unchecked")
    public static <T> T make(Class<T> type, Object... values) {
        try {
            for (java.lang.reflect.Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (constructor.getParameterCount() == values.length) {
                    constructor.setAccessible(true);
                    return (T) constructor.newInstance(values);
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        throw new IllegalStateException(type.getName() + " is not made of " + values.length + " values");
    }
}
