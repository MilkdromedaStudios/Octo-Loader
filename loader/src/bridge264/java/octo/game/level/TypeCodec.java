package octo.game.level;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import studios.milkdromeda.octo.bridge.RecordAdapter;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A mod's type of placement or structure processor, as the codec the game
 * registers in its place.
 *
 * <p>Each kind was registered as an object that answered its codec, and is its
 * codec alone now. This is both: registered, it is the codec, and a mod that
 * takes it from the registry as the type it put there has that too. The type
 * is asked for its codec when something is read with it, since a mod's types
 * are registered before the classes that hold their codecs are ready.
 */
public final class TypeCodec<T> extends MapCodec<T> implements PlacementModifierType<PlacementModifier>,
        StructureProcessorType {
    private static final Set<String> REGISTRIES = Set.of("worldgen/structure_processor",
            "worldgen/placement_modifier_type", "worldgen/feature_type", "worldgen/block_state_provider_type");
    private static final Map<Object, MapCodec<?>> MADE = new MapMaker().weakKeys().makeMap();

    private final Object type;
    private volatile MapCodec<T> codec;

    private TypeCodec(Object type) {
        this.type = type;
    }

    /** What is put in a registry that holds codecs, when a mod gives it a type. */
    @Asks(value = "net/minecraft/core/MappedRegistry.register(Lnet/minecraft/resources/ResourceKey;"
            + "Ljava/lang/Object;Lnet/minecraft/core/RegistrationInfo;)Lnet/minecraft/core/Holder$Reference;",
            changes = 2)
    public static Object registered(MappedRegistry<?> registry, ResourceKey<?> key, Object value,
            RegistrationInfo info) {
        if (registry.key().identifier().getPath().equals("recipe_serializer") && value != null
                && !(value instanceof RecipeSerializer<?>)) {
            return serializer(value);
        }

        return value == null || value instanceof MapCodec<?>
                || !REGISTRIES.contains(registry.key().identifier().getPath()) ? value : of(value);
    }

    /** A serializer a mod made its own way, as the record the game keeps. */
    private static Object serializer(Object value) {
        try {
            return RecordAdapter.adapt(value, RecipeSerializer.class);
        } catch (ClassCastException e) {
            return value;
        }
    }

    /** The codec a type stands for; the same one each time. */
    public static MapCodec<?> of(Object type) {
        if (type instanceof MapCodec<?> codec) {
            return codec;
        }

        return type instanceof OldFeature<?> feature ? feature.codec()
                : MADE.computeIfAbsent(type, TypeCodec::new);
    }

    @SuppressWarnings("unchecked")
    private MapCodec<T> codecOfType() {
        MapCodec<T> known = codec;

        if (known == null) {
            try {
                Method method = type.getClass().getMethod("codec");
                method.setAccessible(true);
                Object answer = method.invoke(type);
                known = answer instanceof MapCodec<?> map ? (MapCodec<T>) map
                        : MapCodec.assumeMapUnsafe((Codec<T>) answer);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(type + " has no codec", e);
            }

            codec = known;
        }

        return known;
    }

    @Override
    public <O> Stream<O> keys(DynamicOps<O> ops) {
        return codecOfType().keys(ops);
    }

    @Override
    public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
        return codecOfType().decode(ops, input);
    }

    @Override
    public <O> RecordBuilder<O> encode(T input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
        return codecOfType().encode(input, ops, prefix);
    }

    @Override
    public String toString() {
        return "TypeCodec[" + type + "]";
    }
}
