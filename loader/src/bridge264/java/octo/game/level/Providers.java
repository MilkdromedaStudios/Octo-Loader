package octo.game.level;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** The choice of a block, as features and trees are told it. */
public final class Providers {
    private static final String PROVIDER =
            "net/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider.";

    /** One by itself, whether or not it is written by its name now. */
    private static final Codec<BlockStateProvider> CODEC = BlockStateProvider.CODEC.xmap(Holder::value, Holder::direct);

    private Providers() {
    }

    @Instead(value = PROVIDER + "CODEC", kind = Instead.Kind.READ, always = true)
    public static Codec<BlockStateProvider> codec() {
        return CODEC;
    }

    @Instead(PROVIDER + "getState")
    public static BlockState state(BlockStateProvider provider, RandomSource random, BlockPos pos) {
        return provider.getState(OldFeature.level(), random, pos);
    }

    @Instead(PROVIDER + "simple")
    public static SimpleStateProvider simple(BlockState state) {
        return BlockStateProvider.of(state);
    }

    @Instead(PROVIDER + "simple")
    public static SimpleStateProvider simple(Block block) {
        return BlockStateProvider.of(block);
    }

    @Instead("net/minecraft/world/level/levelgen/feature/treedecorators/TreeDecorator$Context.level")
    public static LevelSimulatedReader level(TreeDecorator.Context context) {
        return context.level();
    }
}
