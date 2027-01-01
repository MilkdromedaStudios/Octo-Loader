package studios.milkdromeda.octo.bridge.forge;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * The two ends of Forge's network channels as they were until 1.20.1.
 *
 * <p>The channels themselves — {@code SimpleChannel}, its messages, whom a
 * {@code PacketDistributor} sends to — are Forge's own code, from the API the
 * mods were built against. It expects the game's custom payload packets to be
 * patched to hold any channel's bytes. Here {@code NetworkDirection} is given
 * a packet of this game with the bytes in a payload ({@code
 * octo.legacy.RawPayload}), and such a payload arriving is handed to the
 * channel it names.
 */
public final class OldForgeNetwork {
    private static final OctoLog LOG = OctoLog.of(OldForgeNetwork.class);
    private static final String NETWORK = "net.minecraftforge.network.";
    private static final String PAYLOAD = "octo.legacy.RawPayload";
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private OldForgeNetwork() {
    }

    /**
     * {@code direction.buildPacket(buffer and index, channel)}: a packet as
     * Forge sees one, which is a packet of the game's when asked for itself.
     */
    public static Object buildPacket(Object direction, Object bufferAndIndex, Object channel) {
        try {
            Object buffer = bufferAndIndex.getClass().getMethod("getLeft").invoke(bufferAndIndex);
            Object index = bufferAndIndex.getClass().getMethod("getRight").invoke(bufferAndIndex);
            return packet(direction, channel, buffer, index);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("a message for " + channel + " could not be put in a packet",
                    Failures.unwrap(e));
        }
    }

    private static Object packet(Object direction, Object channel, Object buffer, Object index)
            throws ClassNotFoundException {
        ClassLoader loader = direction.getClass().getClassLoader();

        return Proxy.newProxyInstance(loader, new Class<?>[] { Class.forName(NETWORK + "ICustomPacket", false, loader) },
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getInternalData" -> buffer;
                    case "getName" -> channel;
                    case "getIndex" -> index;
                    case "getDirection" -> direction;
                    case "getThis" -> Class.forName(PAYLOAD, true, loader)
                            .getMethod("packet", Object.class, byte[].class, boolean.class)
                            .invoke(null, channel, bytes(buffer), isToClient(direction));
                    case "toString" -> "a message for " + channel;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> InvocationHandler.invokeDefault(proxy, method, arguments);
                });
    }

    private static boolean isToClient(Object direction) {
        return ((Enum<?>) direction).name().endsWith("TO_CLIENT");
    }

    private static byte[] bytes(Object buffer) throws ReflectiveOperationException {
        byte[] data = new byte[(int) buffer.getClass().getMethod("readableBytes").invoke(buffer)];
        int from = (int) buffer.getClass().getMethod("readerIndex").invoke(buffer);
        buffer.getClass().getMethod("getBytes", int.class, byte[].class).invoke(buffer, from, data);
        return data;
    }

    /** What reads and writes a channel's payloads, or {@code null} when no mod has a channel of that name. */
    static Object codec(Object id) {
        ClassLoader loader = id.getClass().getClassLoader();

        try {
            return channel(id) == null ? null
                    : Class.forName(PAYLOAD, true, loader).getMethod("codec", Object.class).invoke(null, id);
        } catch (ReflectiveOperationException | LinkageError e) {
            report("read", e);
            return null;
        }
    }

    /** Hands a payload to the channel it is for; {@code false} when it is none of a channel's. */
    static boolean handle(Object listener, Object payload, boolean clientbound) throws ReflectiveOperationException {
        if (!payload.getClass().getName().equals(PAYLOAD)) {
            return false;
        }

        ClassLoader loader = payload.getClass().getClassLoader();
        Object id = payload.getClass().getMethod("channel").invoke(payload);
        Object instance = channel(id);

        if (instance == null) {
            return false;
        }

        try {
            Object data = Class.forName("net.minecraft.network.FriendlyByteBuf", true, loader)
                    .getConstructor(Class.forName("io.netty.buffer.ByteBuf", false, loader))
                    .newInstance(Class.forName("io.netty.buffer.Unpooled", true, loader)
                            .getMethod("wrappedBuffer", byte[].class)
                            .invoke(null, (Object) payload.getClass().getMethod("data").invoke(payload)));
            Class<?> directions = Class.forName(NETWORK + "NetworkDirection", true, loader);
            Object direction = directions.getField(clientbound ? "PLAY_TO_CLIENT" : "PLAY_TO_SERVER").get(null);

            for (Method method : instance.getClass().getDeclaredMethods()) {
                if (method.getName().equals("dispatch") && method.getParameterCount() == 3) {
                    method.setAccessible(true);
                    method.invoke(instance, direction, packet(direction, id, data, Integer.MAX_VALUE),
                            ModPayloads.field(listener, "connection"));
                    break;
                }
            }
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            report("handle a message of " + id, Failures.unwrap(e));
        }

        return true;
    }

    /** Forge's record of a channel mods opened under a name. */
    private static Object channel(Object id) {
        Class<?> registry = GameEvents.find(NETWORK + "NetworkRegistry").orElse(null);

        if (registry == null) {
            return null;
        }

        try {
            Method find = registry.getDeclaredMethod("findTarget", id.getClass());
            find.setAccessible(true);
            return ((Optional<?>) find.invoke(null, id)).orElse(null);
        } catch (NoSuchMethodException e) {
            // Forge's newer channels, which carry their own payloads.
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            report("find", Failures.unwrap(e));
            return null;
        }
    }

    private static void report(String what, Throwable e) {
        if (REPORTED.add(what + e.getClass().getName())) {
            LOG.warn("could not {}: {}", what, Failures.describe(e));
            OctoLog.detail(e);
        }
    }
}
