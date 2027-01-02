package octo.game.network;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A mod's message that cannot be written down. The game ends the connection
 * over any packet like that unless it is one that may be left out, as chat is:
 * one field a mod could not fill in, and nobody could join the world.
 */
public final class LostPackets {
    private static final OctoLog LOG = OctoLog.of(LostPackets.class);
    private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();

    private LostPackets() {
    }

    /** Asked of a packet only once writing it has failed. */
    @Asks("net/minecraft/network/protocol/Packet.isSkippable()Z")
    public static Boolean skipped(Packet<?> packet) {
        CustomPacketPayload payload = packet instanceof ClientboundCustomPayloadPacket toClient ? toClient.payload()
                : packet instanceof ServerboundCustomPayloadPacket toServer ? toServer.payload() : null;

        if (payload == null || payload.type().id().getNamespace().equals("minecraft")) {
            return null;
        }

        if (TOLD.add(payload.type().id().toString())) {
            LOG.warn("{} could not be sent and is left out; the connection goes on", payload.type().id());
        }

        return Boolean.TRUE;
    }
}
