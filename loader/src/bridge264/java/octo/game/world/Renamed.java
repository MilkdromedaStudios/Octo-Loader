package octo.game.world;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.codec.RegistryFileCodec;
import net.minecraft.core.registries.codec.RegistryFixedCodec;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.world.WorldNames;

/**
 * Reads the name of something in a saved world that has another name now.
 * Only what is saved: a data pack that names what is not there says so.
 */
public final class Renamed<T> implements Codec<T> {
    private final ResourceKey<?> registry;
    private final Codec<T> codec;

    private Renamed(ResourceKey<?> registry, Codec<T> codec) {
        this.registry = registry;
        this.codec = codec;
    }

    @Asks(value = "net/minecraft/core/Registry.byNameCodec()Lcom/mojang/serialization/Codec;", after = true)
    public static Codec<?> byName(Registry<?> registry, Codec<?> codec) {
        return new Renamed<>(registry.key(), codec);
    }

    @Asks(value = "net/minecraft/core/Registry.holderByNameCodec()Lcom/mojang/serialization/Codec;", after = true)
    public static Codec<?> holderByName(Registry<?> registry, Codec<?> codec) {
        return new Renamed<>(registry.key(), codec);
    }

    @Asks(value = "net/minecraft/core/registries/codec/RegistryFixedCodec.decode("
            + "Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;",
            after = true)
    public static DataResult<?> fixed(RegistryFixedCodec<?> codec, DynamicOps<?> ops, Object input,
            DataResult<?> result) {
        return result.isSuccess() || WorldNames.current() == null ? result
                : again(Hidden.read(RegistryFixedCodec.class, "registryKey", codec), codec, ops, input, result);
    }

    @Asks(value = "net/minecraft/core/registries/codec/RegistryFileCodec.decode("
            + "Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;",
            after = true)
    public static DataResult<?> file(RegistryFileCodec<?> codec, DynamicOps<?> ops, Object input,
            DataResult<?> result) {
        return result.isSuccess() || WorldNames.current() == null ? result
                : again(Hidden.read(RegistryFileCodec.class, "registryKey", codec), codec, ops, input, result);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DataResult<?> again(ResourceKey<?> registry, Codec<?> codec, DynamicOps ops, Object input,
            DataResult<?> result) {
        Object now = now(registry, ops, input);
        return now == null ? result : codec.decode(ops, now);
    }

    /** The name there is now for a saved one, or {@code null} when it is the same or there is none. */
    private static <S> S now(ResourceKey<?> registry, DynamicOps<S> ops, S input) {
        WorldNames names = WorldNames.current();

        if (names == null || !(ops.empty() instanceof Tag)) {
            return null;
        }

        String name = ops.getStringValue(input).result().orElse(null);
        Identifier id = name == null ? null : Identifier.tryParse(name);

        if (id == null) {
            return null;
        }

        String now = names.now(Kept.name(registry.identifier()), id.toString());
        return now == null || now.equals(id.toString()) ? null : ops.createString(now);
    }

    @Override
    public <S> DataResult<Pair<T, S>> decode(DynamicOps<S> ops, S input) {
        DataResult<Pair<T, S>> result = codec.decode(ops, input);

        if (result.isSuccess()) {
            return result;
        }

        S now = now(registry, ops, input);
        return now == null ? result : codec.decode(ops, now);
    }

    @Override
    public <S> DataResult<S> encode(T input, DynamicOps<S> ops, S prefix) {
        return codec.encode(input, ops, prefix);
    }

    @Override
    public String toString() {
        return codec.toString();
    }
}
