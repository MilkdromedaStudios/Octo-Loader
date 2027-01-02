package octo.game.level;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryValidator;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.DimensionType;
import octo.game.data.Access;
import studios.milkdromeda.octo.bridge.WorldDataMigration;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Map;

/** Dimensions, and the registries a world has of its own. */
public final class Dimensions {
    private static final String BUILDER = "net/neoforged/neoforge/attachment/AttachmentType$Builder";
    private static final Map<DimensionType, Identifier> EFFECTS = new MapMaker().weakKeys().makeMap();

    private Dimensions() {
    }

    /**
     * Which sky a dimension's type asked for, which mods tell theirs by. Its
     * file says so still; where that was read by another game, across the
     * network, it is the type's own name, as nearly every mod had it.
     */
    @Instead("net/minecraft/world/level/dimension/DimensionType.effectsLocation")
    public static Identifier effects(DimensionType type) {
        Identifier known = EFFECTS.get(type);

        if (known != null) {
            return known;
        }

        Identifier id = Access.registries().lookup(Registries.DIMENSION_TYPE).map(types -> types.getKey(type))
                .orElse(null);

        if (id == null) {
            return Identifier.withDefaultNamespace("overworld");
        }

        String written = WorldDataMigration.effectsOf(id.toString());
        Identifier effects = written == null ? id : Identifier.parse(written);
        EFFECTS.put(type, effects);
        return effects;
    }

    @Instead("net/minecraft/resources/RegistryDataLoader$RegistryData.<init>")
    public static <T> RegistryDataLoader.RegistryData<T> registry(ResourceKey<? extends Registry<T>> key,
            Codec<T> codec, boolean needsEntries) {
        return new RegistryDataLoader.RegistryData<>(key, codec,
                needsEntries ? RegistryValidator.nonEmpty() : RegistryValidator.none());
    }

    /** With NeoForge's say in how the registry is made, which is for what it patches into the game's. */
    @Instead("net/minecraft/resources/RegistryDataLoader$RegistryData.<init>")
    public static <T> RegistryDataLoader.RegistryData<T> registry(ResourceKey<? extends Registry<T>> key,
            Codec<T> codec, boolean needsEntries, java.util.function.Consumer<?> builder) {
        return registry(key, codec, needsEntries);
    }

    /** What is attached is saved as a map now, so what is not one goes in one. */
    @Instead(value = BUILDER + ".serialize", descriptor = "(L" + BUILDER + ";Lcom/mojang/serialization/Codec;)L"
            + BUILDER + ";")
    public static Object serialize(Object builder, Codec<?> codec) {
        return serialize(builder, codec, null);
    }

    @Instead(value = BUILDER + ".serialize", descriptor = "(L" + BUILDER + ";Lcom/mojang/serialization/Codec;"
            + "Ljava/util/function/Predicate;)L" + BUILDER + ";")
    public static Object serialize(Object builder, Codec<?> codec, java.util.function.Predicate<?> when) {
        MapCodec<?> saved = codec instanceof MapCodec.MapCodecCodec<?> map ? map.codec() : codec.fieldOf("value");

        try {
            return when == null ? builder.getClass().getMethod("serialize", MapCodec.class).invoke(builder, saved)
                    : builder.getClass().getMethod("serialize", MapCodec.class, java.util.function.Predicate.class)
                            .invoke(builder, saved, when);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
