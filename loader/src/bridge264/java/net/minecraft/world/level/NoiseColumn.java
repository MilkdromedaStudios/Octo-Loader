package net.minecraft.world.level;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;

/** A column of the world as its generator would make it, which mods look through for the ground. */
public final class NoiseColumn implements BlockColumn {
    private final int minY;
    private final BlockState[] column;

    public NoiseColumn(int minY, BlockState[] column) {
        this.minY = minY;
        this.column = column;
    }

    @Override
    public BlockState getBlock(int y) {
        int index = y - minY;
        return index < 0 || index >= column.length ? Blocks.AIR.defaultBlockState() : column[index];
    }

    @Override
    public void setBlock(int y, BlockState state) {
        if (y < minY || y >= minY + column.length) {
            throw new IllegalArgumentException("Outside of column height: " + y);
        }

        column[y - minY] = state;
    }

    public int minY() {
        return minY;
    }

    public int height() {
        return column.length;
    }
}
