package octo.game.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** A mod's packets to the server, which NeoForge moved to a class of the client's own. */
public final class ToServer {
    private ToServer() {
    }

    @Instead("net/neoforged/neoforge/network/PacketDistributor.sendToServer")
    public static void send(CustomPacketPayload payload, CustomPacketPayload... others) {
        ClientPacketListener server = Minecraft.getInstance().getConnection();

        if (server == null) {
            return;
        }

        server.send(new ServerboundCustomPayloadPacket(payload));

        for (CustomPacketPayload other : others) {
            server.send(new ServerboundCustomPayloadPacket(other));
        }
    }
}
