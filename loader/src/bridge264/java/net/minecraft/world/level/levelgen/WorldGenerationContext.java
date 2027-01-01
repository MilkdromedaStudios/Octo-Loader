package net.minecraft.world.level.levelgen;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;

/** How high a world goes, for what places itself in one. */
public class WorldGenerationContext {
    private final int minY;
    private final int height;
    private final int seaLevel;

    public WorldGenerationContext(ChunkGenerator generator, LevelHeightAccessor heights) {
        this(VerticalAnchor.Context.from(generator, heights));
    }

    public WorldGenerationContext(VerticalAnchor.Context context) {
        this.minY = context.minY();
        this.height = context.height();
        this.seaLevel = context.seaLevel();
    }

    public static WorldGenerationContext of(LevelAccessor level) {
        return new WorldGenerationContext(VerticalAnchor.Context.from(level));
    }

    public int getMinGenY() {
        return minY;
    }

    public int getGenDepth() {
        return height;
    }

    public int seaLevel() {
        return seaLevel;
    }
}
