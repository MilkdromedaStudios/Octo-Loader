package octo.game.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.item.ItemColor;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/** Tints as mods gave them: one function for all of a block's or an item's, where each is its own thing now. */
public final class OldColors {
    private static final OctoLog LOG = OctoLog.of(OldColors.class);
    /** As many tints as a model of that time had in use. */
    static final int TINTS = 4;

    public static final ItemColors ITEM_COLORS = new ItemColors();
    private static final Map<Item, ItemColor> ITEMS = new ConcurrentHashMap<>();
    private static final Set<Object> FAILED = ConcurrentHashMap.newKeySet();

    private OldColors() {
    }

    private record Tint(BlockColor color, int tint) implements BlockTintSource {
        @Override
        public int color(BlockState state) {
            return colorInWorld(state, null, null);
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            try {
                return opaque(color.getColor(state, level, pos, tint));
            } catch (RuntimeException | LinkageError e) {
                failed(color, e);
                return -1;
            }
        }

        @Override
        public Set<net.minecraft.world.level.block.state.properties.Property<?>> relevantProperties() {
            return Set.of();
        }
    }

    private static int opaque(int color) {
        return color >>> 24 == 0 ? color | 0xFF000000 : color;
    }

    private static void failed(Object color, Throwable e) {
        Failures.rethrowIfFatal(e);

        if (FAILED.add(color.getClass())) {
            LOG.warn("{} could not say a tint: {}", color.getClass().getName(), Failures.describe(e));
        }
    }

    @Instead("net/minecraft/client/color/block/BlockColors.register")
    public static void register(BlockColors colors, BlockColor color, Block... blocks) {
        List<BlockTintSource> tints = IntStream.range(0, TINTS).<BlockTintSource>mapToObj(i -> new Tint(color, i))
                .toList();
        colors.register(tints, blocks);
    }

    @Instead("net/minecraft/client/color/block/BlockColors.getColor")
    public static int color(BlockColors colors, BlockState state, BlockAndTintGetter level, BlockPos pos, int tint) {
        BlockTintSource source = colors.getTintSource(state, tint);
        return source == null ? -1 : level != null && pos != null ? source.colorInWorld(state, level, pos)
                : source.color(state);
    }

    /** The function a mod gave all of a block's tints with, or one that asks each of the game's own. */
    private record Blended(List<BlockTintSource> tints) implements BlockColor {
        @Override
        public int getColor(BlockState state, BlockAndTintGetter level, BlockPos pos, int tint) {
            BlockTintSource source = tint < 0 || tint >= tints.size() ? null : tints.get(tint);
            return source == null ? -1 : level != null && pos != null ? source.colorInWorld(state, level, pos)
                    : source.color(state);
        }
    }

    /** What tints each block, by the block, as mods looked up the game's to tint theirs alike. */
    @Instead(value = "net/minecraft/client/color/block/BlockColors.blockColors", kind = Instead.Kind.READ)
    public static Map<Block, BlockColor> blockColors(BlockColors colors) {
        Map<Block, List<BlockTintSource>> sources = Hidden.read(BlockColors.class, "sources", colors);
        Map<Block, BlockColor> all = new java.util.IdentityHashMap<>();
        sources.forEach((block, tints) -> all.put(block,
                !tints.isEmpty() && tints.get(0) instanceof Tint made ? made.color : new Blended(tints)));
        return all;
    }

    @Instead("net/minecraft/client/Minecraft.getItemColors")
    public static ItemColors itemColors(Minecraft minecraft) {
        return ITEM_COLORS;
    }

    public static void add(ItemColor color, ItemLike... items) {
        for (ItemLike item : items) {
            ITEMS.put(item.asItem(), color);
        }
    }

    public static int of(ItemStack stack, int tint) {
        ItemColor color = ITEMS.get(stack.getItem());

        if (color == null) {
            return -1;
        }

        try {
            return opaque(color.getColor(stack, tint));
        } catch (RuntimeException | LinkageError e) {
            failed(color, e);
            return -1;
        }
    }

    /** Whether a mod tints an item with a function of its own. */
    static boolean tints(ItemStack stack) {
        return ITEMS.containsKey(stack.getItem());
    }
}
