package net.minecraft.world.level.levelgen.feature.foliageplacers;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What mods' foliage is placed with: a tree was grown in less of a level than it is now. */
public final class OldFoliage {
    private static final String PLACER = "net/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer";

    private OldFoliage() {
    }

    @Instead(PLACER + ".placeLeavesRow")
    public static void row(FoliagePlacer placer, LevelSimulatedReader level, FoliagePlacer.FoliageSetter setter,
            RandomSource random, TreeFeature tree, BlockPos origin, int radius, int y, boolean doubleTrunk) {
        placer.placeLeavesRow((WorldGenLevel) level, setter, random, tree, origin, radius, y, doubleTrunk);
    }

    @Instead(PLACER + ".placeLeavesRowWithHangingLeavesBelow")
    public static void rowWithHanging(FoliagePlacer placer, LevelSimulatedReader level,
            FoliagePlacer.FoliageSetter setter, RandomSource random, TreeFeature tree, BlockPos origin, int radius,
            int y, boolean doubleTrunk, float hanging, float extension) {
        placer.placeLeavesRowWithHangingLeavesBelow((WorldGenLevel) level, setter, random, tree, origin, radius, y,
                doubleTrunk, hanging, extension);
    }

    @Instead(PLACER + ".tryPlaceLeaf")
    public static boolean leaf(LevelSimulatedReader level, FoliagePlacer.FoliageSetter setter, RandomSource random,
            TreeFeature tree, BlockPos pos) {
        return FoliagePlacer.tryPlaceLeaf((WorldGenLevel) level, setter, random, tree, pos);
    }

    @Instead(PLACER + "$FoliageAttachment.radiusOffset")
    public static int radiusOffset(FoliagePlacer.FoliageAttachment attachment) {
        return attachment.radiusOffsetXZ();
    }

    @Instead(PLACER + "$FoliageAttachment.doubleTrunk")
    public static boolean doubleTrunk(FoliagePlacer.FoliageAttachment attachment) {
        return attachment.sizeX() > 1 || attachment.sizeZ() > 1;
    }
}
