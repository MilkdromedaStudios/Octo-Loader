package octo.game.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The game's own form of a method a mod's class overrides, called past the
 * override: what {@code super.hurt(source, amount)} reaches, once the method
 * it named takes something more.
 */
public final class Above {
    private static final Map<Class<?>, Map<String, MethodHandle>> METHODS = new ConcurrentHashMap<>();

    private Above() {
    }

    /**
     * @param type   the method's type, without its receiver
     * @param values what to call it with
     */
    @SuppressWarnings("unchecked")
    public static <T> T call(Object of, String name, MethodType type, Object... values) {
        Class<?> above = of.getClass();

        while (!above.getName().startsWith("net.minecraft.")) {
            above = above.getSuperclass();
        }

        Class<?> owner = above;
        MethodHandle method = METHODS.computeIfAbsent(owner, key -> new ConcurrentHashMap<>())
                .computeIfAbsent(name + type, key -> {
                    try {
                        return MethodHandles.privateLookupIn(owner, MethodHandles.lookup())
                                .findSpecial(owner, name, type, owner).asSpreader(Object[].class, type.parameterCount())
                                .asType(MethodType.methodType(Object.class, Object.class, Object[].class));
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(owner.getName() + " has no " + name + type, e);
                    }
                });

        try {
            return (T) method.invokeExact(of, values);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
