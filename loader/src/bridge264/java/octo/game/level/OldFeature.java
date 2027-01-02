package octo.game.level;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Optional;
import java.util.stream.Stream;

/**
 * A feature that is told its settings where it is placed, as mods write them.
 *
 * <p>A feature is its settings now: one is read from a file with them in it.
 * What such a file gives of a mod's feature is a {@link Configured}, the
 * feature and the settings together.
 */
@InPlaceOf("net/minecraft/world/level/levelgen/feature/Feature")
public abstract class OldFeature<C extends FeatureConfiguration> implements Feature {
    private static final String FEATURE = "net/minecraft/world/level/levelgen/feature/Feature";
    private static final ThreadLocal<LevelAccessor> LEVEL = new ThreadLocal<>();

    private final Codec<C> settings;
    private final MapCodec<Configured<C>> codec;

    protected OldFeature(Codec<C> codec) {
        this.settings = codec;
        this.codec = codec.fieldOf("config").xmap(config -> new Configured<>(this, config), Configured::config);
    }

    /** A feature with its settings, which is what the game places. */
    public record Configured<C extends FeatureConfiguration>(OldFeature<C> feature, C config) implements Feature {
        @Override
        public MapCodec<? extends Feature> codec() {
            return feature.codec();
        }

        @Override
        public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
            return feature.place(config, level, generator, random, origin);
        }
    }

    @Override
    public MapCodec<Configured<C>> codec() {
        return codec;
    }

    public Codec<C> configuredCodec() {
        return settings;
    }

    public abstract boolean place(FeaturePlaceContext<C> context);

    public boolean place(C config, WorldGenLevel level, ChunkGenerator generator, RandomSource random,
            BlockPos origin) {
        if (!level.ensureCanWrite(origin)) {
            return false;
        }

        LevelAccessor outer = LEVEL.get();
        LEVEL.set(level);

        try {
            return place(new FeaturePlaceContext<>(Optional.empty(), level, generator, random, origin, config));
        } finally {
            LEVEL.set(outer);
        }
    }

    /** With no settings, as a feature that has none might be asked for directly. */
    @Override
    @SuppressWarnings("unchecked")
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        return place((C) FeatureConfiguration.NONE, level, generator, random, origin);
    }

    /** The level a mod's feature is being placed in on this thread, or {@code null}. */
    static LevelAccessor level() {
        return LEVEL.get();
    }

    @Override
    public void setBlock(net.minecraft.world.level.LevelWriter level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, 3);
    }

    @Instead(FEATURE + ".isStone")
    public static boolean isStone(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD);
    }

    @Instead(FEATURE + ".isDirt")
    public static boolean isDirt(BlockState state) {
        return state.is(BlockTags.DIRT);
    }

    @Instead(FEATURE + ".isGrassOrDirt")
    public static boolean isGrassOrDirt(LevelSimulatedReader level, BlockPos pos) {
        return level.isStateAtPosition(pos, OldFeature::isDirt);
    }

    /** What was a configured feature, made by a mod for itself. */
    @Instead(FEATURE + ".<init>")
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static Feature configured(Feature feature, FeatureConfiguration config) {
        return feature instanceof OldFeature<?> old ? new Configured(old, config) : feature;
    }

    @Instead(FEATURE + ".feature")
    public static Feature feature(Feature feature) {
        return feature instanceof Configured<?> configured ? configured.feature() : feature;
    }

    @Instead(FEATURE + ".config")
    public static FeatureConfiguration config(Feature feature) {
        return feature instanceof Configured<?> configured ? configured.config() : FeatureConfiguration.NONE;
    }

    @Instead(FEATURE + ".getFeatures")
    public static Stream<Feature> features(Feature feature) {
        return Stream.concat(Stream.of(feature), feature.getSubFeatures().map(net.minecraft.core.Holder::value));
    }

    // What the registries of features are called: the kinds, and what is made of them.

    @Instead(value = "net/minecraft/core/registries/BuiltInRegistries.FEATURE", kind = Instead.Kind.READ)
    public static Registry<MapCodec<? extends Feature>> types() {
        return BuiltInRegistries.FEATURE_TYPE;
    }

    @Instead(value = "net/minecraft/core/registries/Registries.CONFIGURED_FEATURE", kind = Instead.Kind.READ)
    public static ResourceKey<Registry<Feature>> made() {
        return Registries.FEATURE;
    }

    @Instead(value = "net/minecraft/core/registries/Registries.FEATURE", kind = Instead.Kind.READ, always = true)
    public static ResourceKey<Registry<MapCodec<? extends Feature>>> kinds() {
        return Registries.FEATURE_TYPE;
    }

    @Instead(value = "net/minecraft/core/registries/Registries.CONFIGURED_CARVER", kind = Instead.Kind.READ)
    public static ResourceKey<? extends Registry<?>> carvers() {
        return Registries.CARVER;
    }

    @Instead(value = "net/minecraft/core/registries/Registries.CARVER", kind = Instead.Kind.READ, always = true)
    public static ResourceKey<? extends Registry<?>> carverTypes() {
        return Registries.CARVER_TYPE;
    }
}
