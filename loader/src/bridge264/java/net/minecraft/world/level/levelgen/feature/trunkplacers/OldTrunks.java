package net.minecraft.world.level.levelgen.feature.trunkplacers;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import octo.game.util.Above;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** What mods' trunks are placed with, as {@code OldFoliage} is for their leaves. */
public final class OldTrunks {
    private static final String PLACER = "net/minecraft/world/level/levelgen/feature/trunkplacers/TrunkPlacer";

    private OldTrunks() {
    }

    @Instead(PLACER + ".setDirtAt")
    public static void dirt(LevelSimulatedReader level, BiConsumer<BlockPos, BlockState> setter, RandomSource random,
            BlockPos pos, TreeFeature tree) {
        TrunkPlacer.placeBelowTrunkBlock((WorldGenLevel) level, setter, random, pos, tree);
    }

    @Instead(PLACER + ".placeLog")
    public static boolean log(TrunkPlacer placer, LevelSimulatedReader level,
            BiConsumer<BlockPos, BlockState> setter, RandomSource random, BlockPos pos, TreeFeature tree) {
        return placer.placeLog((WorldGenLevel) level, setter, random, pos, tree);
    }

    @Instead(PLACER + ".placeLog")
    public static boolean log(TrunkPlacer placer, LevelSimulatedReader level,
            BiConsumer<BlockPos, BlockState> setter, RandomSource random, BlockPos pos, TreeFeature tree,
            Function<BlockState, BlockState> state) {
        return placer.placeLog((WorldGenLevel) level, setter, random, pos, tree, state);
    }

    @Instead(PLACER + ".placeLogIfFree")
    public static void logIfFree(TrunkPlacer placer, LevelSimulatedReader level,
            BiConsumer<BlockPos, BlockState> setter, RandomSource random, BlockPos.MutableBlockPos pos,
            TreeFeature tree) {
        placer.placeLogIfFree((WorldGenLevel) level, setter, random, pos, tree);
    }

    @Instead(PLACER + ".validTreePos")
    public static boolean isValid(TrunkPlacer placer, LevelSimulatedReader level, BlockPos pos) {
        return placer.validTreePos((WorldGenLevel) level, pos);
    }

    @Instead(PLACER + ".isFree")
    public static boolean isFree(TrunkPlacer placer, LevelSimulatedReader level, BlockPos pos) {
        return placer.isFree((WorldGenLevel) level, pos);
    }

    @Instead(PLACER + ".placeTrunk")
    public static List<?> trunk(TrunkPlacer placer, LevelSimulatedReader level,
            BiConsumer<BlockPos, BlockState> setter, RandomSource random, int height, BlockPos pos,
            TreeFeature tree) {
        return placer.placeTrunk((WorldGenLevel) level, setter, random, height, pos, tree);
    }

    /** What a placer that adds branches calls for the trunk itself. */
    @Instead(value = PLACER + ".placeTrunk", kind = Instead.Kind.SUPER)
    public static List<?> trunkAbove(TrunkPlacer placer, LevelSimulatedReader level,
            BiConsumer<BlockPos, BlockState> setter, RandomSource random, int height, BlockPos pos,
            TreeFeature tree) {
        return Above.call(placer, "placeTrunk", MethodType.methodType(List.class, WorldGenLevel.class,
                BiConsumer.class, RandomSource.class, int.class, BlockPos.class, TreeFeature.class), level, setter,
                random, height, pos, tree);
    }
}
