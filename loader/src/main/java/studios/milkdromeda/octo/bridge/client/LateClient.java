package studios.milkdromeda.octo.bridge.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import studios.milkdromeda.octo.util.Failures;

/** {@code Minecraft.getInstance()}, for what asked for it before there was one ({@code LateMinecraft}). */
public final class LateClient {
    private static volatile MethodHandle instance;

    private LateClient() {
    }

    public static Object minecraft(Object held) {
        if (held != null) {
            return held;
        }

        try {
            MethodHandle handle = instance;

            if (handle == null) {
                ClassLoader loader = Thread.currentThread().getContextClassLoader();
                Class<?> type = Class.forName("net.minecraft.client.Minecraft", true,
                        loader != null ? loader : LateClient.class.getClassLoader());
                handle = MethodHandles.publicLookup().findStatic(type, "getInstance", MethodType.methodType(type))
                        .asType(MethodType.methodType(Object.class));
                instance = handle;
            }

            return handle.invoke();
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            return null;
        }
    }
}
