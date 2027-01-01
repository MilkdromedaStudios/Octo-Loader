package octo.game.data;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.Structure;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;

import io.netty.buffer.ByteBuf;

import java.util.Optional;
import java.util.stream.Stream;

/**
 * The registries, which the game hands most code as what finds one thing in
 * them, and older mods take as what also lists them. They are nearly always
 * both.
 */
public final class Registers {
    private Registers() {
    }

    @Converts
    public static HolderLookup.Provider lookup(HolderGetter.Provider registries) {
        return registries instanceof HolderLookup.Provider lookup ? lookup : access(registries);
    }

    @Converts
    public static RegistryAccess access(HolderGetter.Provider registries) {
        return registries instanceof RegistryAccess access ? access : new Behind(registries);
    }

    @Instead("net/minecraft/network/RegistryFriendlyByteBuf.registryAccess")
    public static RegistryAccess registryAccess(RegistryFriendlyByteBuf buffer) {
        return access(buffer.registries());
    }

    @Instead("net/minecraft/world/level/levelgen/structure/Structure$GenerationContext.registryAccess")
    public static RegistryAccess registryAccess(Structure.GenerationContext context) {
        return access(context.registryAccess());
    }

    /** The registries of whatever game is running, for one that cannot be listed itself. */
    private static Optional<RegistryAccess> running() {
        MinecraftServer server = Running.server();
        return server == null ? Optional.empty() : Optional.of(server.registryAccess());
    }

    private record Behind(HolderGetter.Provider found) implements RegistryAccess {
        @SuppressWarnings("unchecked")
        @Override
        public <E> Optional<Registry<E>> lookup(ResourceKey<? extends Registry<? extends E>> key) {
            if (found.lookup(key).orElse(null) instanceof Registry<?> registry) {
                return Optional.of((Registry<E>) registry);
            }

            Optional<Registry<E>> running = running().flatMap(access -> access.lookup(key));
            return running.isPresent() ? running
                    : ((Registry<Registry<E>>) BuiltInRegistries.REGISTRY).getOptional(
                            (ResourceKey<Registry<E>>) (ResourceKey<?>) key);
        }

        @Override
        public Stream<RegistryEntry<?>> registries() {
            return running().orElse(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)).registries();
        }
    }

    @Instead(value = "net/minecraft/network/codec/ByteBufCodecs.idMapper",
            descriptor = "(Lnet/minecraft/core/IdMap;)Lnet/minecraft/network/codec/StreamCodec;")
    public static <T> StreamCodec<ByteBuf, T> idMapper(IdMap<T> ids) {
        return StreamCodec.of((buffer, value) -> VarInt.write(buffer, ids.getIdOrThrow(value)),
                buffer -> ids.byIdOrThrow(VarInt.read(buffer)));
    }
}
