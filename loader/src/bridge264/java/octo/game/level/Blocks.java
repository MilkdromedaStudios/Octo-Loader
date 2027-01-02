package octo.game.level;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** Blocks, the calls made on them, and the level's clock, as they were asked for before 26.x. */
public final class Blocks {
    private static final String LEVEL = "net/minecraft/world/level/Level.";
    private static final String BLOCK = "net/minecraft/world/level/block/Block.";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState.";

    private Blocks() {
    }

    @Instead({ LEVEL + "getDayTime", "net/minecraft/world/level/storage/LevelData.getDayTime" })
    public static long dayTime(Level level) {
        return level.getDefaultClockTime();
    }

    /** NeoForge's own clock: part of a tick, and ticks a tick. */
    @Instead(LEVEL + "getDayTimeFraction")
    public static float dayTimeFraction(Level level) {
        return 0.0F;
    }

    @Instead(LEVEL + "getDayTimePerTick")
    public static float dayTimePerTick(Level level) {
        return 1.0F;
    }

    @Instead({ LEVEL + "getShade", "net/minecraft/world/level/BlockAndTintGetter.getShade" })
    public static float shade(Level level, Direction face, boolean shaded) {
        net.minecraft.world.level.CardinalLighting light = net.minecraft.world.level.CardinalLighting.DEFAULT;
        return shaded ? light.byFace(face) : light.up();
    }

    @Instead(LEVEL + "updateNeighborsAtExceptFromFacing")
    public static void updateNeighbours(Level level, BlockPos pos, Block block, Direction except) {
        level.updateNeighborsAtExceptFromFacing(pos, block, except, null);
    }

    @Instead(LEVEL + "neighborChanged")
    public static void neighbourChanged(Level level, BlockState state, BlockPos pos, Block by, BlockPos from,
            boolean moved) {
        level.neighborChanged(state, pos, by, null, moved);
    }

    @Instead(STATE + "handleNeighborChanged")
    public static void neighbourChanged(BlockState state, Level level, BlockPos pos, Block by, BlockPos from,
            boolean moved) {
        state.handleNeighborChanged(level, pos, by, null, moved);
    }

    @Instead(STATE + "spawnAfterBreak")
    public static void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool,
            boolean experience) {
        state.spawnAfterBreak(level, pos, tool, experience, null);
    }

    @Instead(STATE + "getCloneItemStack")
    public static ItemStack picked(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        return state.getCloneItemStack(level, pos, false);
    }

    @Instead(BLOCK + "getCloneItemStack")
    public static ItemStack picked(Block block, LevelReader level, BlockPos pos, BlockState state) {
        return state.getBlock() == block ? state.getCloneItemStack(level, pos, false) : new ItemStack(block);
    }

    @Instead(BLOCK + "getCloneItemStack")
    public static ItemStack picked(Block block, BlockState state, HitResult hit, LevelReader level, BlockPos pos,
            Player player) {
        return picked(block, level, pos, state);
    }

    @Instead(BLOCK + "fallOn")
    public static void fallOn(Block block, Level level, BlockState state, BlockPos pos, Entity entity,
            float distance) {
        block.fallOn(level, state, pos, entity, distance);
    }

    /** NeoForge's: whether the block went, having told it first. */
    @Instead(STATE + "onDestroyedByPlayer")
    public static boolean destroyed(BlockState state, Level level, BlockPos pos, Player player, boolean harvests,
            net.minecraft.world.level.material.FluidState left) {
        state.getBlock().playerWillDestroy(level, pos, state, player);
        return level.setBlock(pos, left.createLegacyBlock(), level.isClientSide() ? 11 : 3);
    }

    @Instead("net/minecraft/world/level/block/BeaconBeamBlock.getColor")
    public static DyeColor beam(BeaconBeamBlock block) {
        return block instanceof StainedGlassBlock glass ? octo.game.Hidden.read(StainedGlassBlock.class, "color", glass)
                : block instanceof StainedGlassPaneBlock pane ? octo.game.Hidden.read(StainedGlassPaneBlock.class, "color", pane) : DyeColor.WHITE;
    }

    @Instead("net/minecraft/world/level/block/ShulkerBoxBlock.getColorFromItem")
    public static DyeColor shulker(Item item) {
        return item instanceof BlockItem holds && holds.getBlock() instanceof ShulkerBoxBlock box
                ? box.getColor() : null;
    }

    @Instead("net/minecraft/world/level/block/CampfireBlock.dowse")
    public static void douse(Entity by, LevelAccessor level, BlockPos pos, BlockState state) {
        CampfireBlock.douse(by, level, pos, state);
    }

    @Instead("net/minecraft/world/level/block/entity/CampfireBlockEntity.placeFood")
    public static boolean placeFood(CampfireBlockEntity fire, LivingEntity by, ItemStack food, int ticks) {
        return fire.getLevel() instanceof ServerLevel level && fire.placeFood(level, by, food);
    }

    @Instead("net/minecraft/world/level/block/entity/SignText.getMessages")
    public static Component[] messages(SignText text, boolean filtered) {
        return text.getMessages(filtered).toArray(Component[]::new);
    }

    /** One plain white flash, as it was before it came in colours. */
    @Instead(value = "net/minecraft/core/particles/ParticleTypes.FLASH", kind = Instead.Kind.READ,
            descriptor = "Lnet/minecraft/core/particles/SimpleParticleType;")
    public static net.minecraft.core.particles.SimpleParticleType flash() {
        return ParticleTypes.FIREWORK;
    }

    @Instead("net/minecraft/core/BlockPos.getCenter")
    public static Vec3 centre(BlockPos pos) {
        return Vec3.atCenterOf(pos);
    }

    @Instead("net/minecraft/core/Direction.fromDelta")
    public static Direction towards(int x, int y, int z) {
        for (Direction direction : Direction.values()) {
            if (direction.getStepX() == x && direction.getStepY() == y && direction.getStepZ() == z) {
                return direction;
            }
        }

        return null;
    }
}
