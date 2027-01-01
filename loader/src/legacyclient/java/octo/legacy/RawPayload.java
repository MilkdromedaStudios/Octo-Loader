package octo.legacy;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A packet of a mod's own as it was before the game gave each its type: the
 * name of a channel, and bytes only the mod can read.
 */
public record RawPayload(Identifier channel, byte[] data) implements CustomPacketPayload {
    @Override
    public Type<RawPayload> type() {
        return new Type<>(channel);
    }

    /** What writes and reads the payloads of one channel: the bytes as they are, to the end of the packet. */
    public static StreamCodec<FriendlyByteBuf, RawPayload> codec(Object channel) {
        Identifier id = (Identifier) channel;

        return StreamCodec.ofMember((payload, buffer) -> buffer.writeBytes(payload.data()), buffer -> {
            byte[] data = new byte[buffer.readableBytes()];
            buffer.readBytes(data);
            return new RawPayload(id, data);
        });
    }

    /** The game's packet that carries such a payload one way or the other. */
    public static Object packet(Object channel, byte[] data, boolean clientbound) {
        RawPayload payload = new RawPayload((Identifier) channel, data);
        return clientbound ? new ClientboundCustomPayloadPacket(payload) : new ServerboundCustomPayloadPacket(payload);
    }
}
