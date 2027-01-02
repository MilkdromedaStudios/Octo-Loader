package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.util.function.Consumer;
import java.util.stream.Stream;

/** A mod's placement, which answered the places it made of one. */
@Overridden("net/minecraft/world/level/levelgen/placement/PlacementModifier")
public interface OldPlacement {
    /** {@code getPositions}, by the name the names of 1.21.11 have for it. */
    Stream<BlockPos> count(PlacementContext context, RandomSource random, BlockPos origin);

    static void modify(OldPlacement placement, PlacementContext context, RandomSource random, BlockPos origin,
            Consumer<BlockPos> output) {
        Stream<BlockPos> places = placement.count(context, random, origin);

        // None when it failed and was skipped.
        if (places != null) {
            places.forEach(output);
        }
    }

    /** It did not say how far it strays, and may have been written as part of a chunk's spread. */
    static InclusiveRange<Integer> modifyXzDomain(OldPlacement placement, InclusiveRange<Integer> input) {
        return new InclusiveRange<>(input.minInclusive(), input.maxInclusive() + 15);
    }
}
