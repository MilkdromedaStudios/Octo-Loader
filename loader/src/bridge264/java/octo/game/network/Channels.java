package octo.game.network;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * Whether the other side knows a mod's messages. Octo carries every mod's
 * messages and drops one nobody takes ({@link LostPackets}), and the two
 * sides do not agree on a list first: told that the other side had none, a
 * library would close the connection as one to an incompatible server.
 */
public final class Channels {
    private static final String REGISTRY = "net/neoforged/neoforge/network/registration/NetworkRegistry.";

    private Channels() {
    }

    @Instead(value = REGISTRY + "hasChannel", descriptor = "(Lnet/neoforged/neoforge/common/extensions/"
            + "ICommonPacketListener;Lnet/minecraft/resources/Identifier;)Z", always = true)
    public static boolean known(Object listener, Object id) {
        return true;
    }

    @Instead(value = REGISTRY + "hasChannel", descriptor = "(Lnet/minecraft/network/Connection;"
            + "Lnet/minecraft/network/ConnectionProtocol;Lnet/minecraft/resources/Identifier;)Z", always = true)
    public static boolean known(Object connection, Object protocol, Object id) {
        return true;
    }

    @Instead("net/minecraft/network/Connection.channel")
    public static Channel channel(Connection connection) {
        return Hidden.read(Connection.class, "channel", connection);
    }
}
