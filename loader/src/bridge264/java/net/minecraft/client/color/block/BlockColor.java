package net.minecraft.client.color.block;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** What a mod tinted a block with, for every tinted face at once; {@code octo.game.client.OldColors}. */
public interface BlockColor {
    int getColor(BlockState state, BlockAndTintGetter level, BlockPos pos, int tint);
}
