package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's choice of block, which was made without a look at the level. */
@Overridden("net/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider")
public interface OldProvider {
    BlockState getState(RandomSource random, BlockPos pos);

    static BlockState getState(OldProvider provider, LevelAccessor level, RandomSource random, BlockPos pos) {
        return provider.getState(random, pos);
    }
}
