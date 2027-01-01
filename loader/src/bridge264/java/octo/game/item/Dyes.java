package octo.game.item;

import net.minecraft.util.ByIdMap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.function.IntFunction;

/** The colours of a dye, which was asked for them before the game kept each with what it colours. */
public final class Dyes {
    private static final int[] TEXTURE = {0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA,
            0x474F52, 0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21};
    private static final int[] FIREWORK = {0xF0F0F0, 0xEB8844, 0xC354CD, 0x6689D3, 0xDECF2A, 0x41CD34, 0xD88198,
            0x434343, 0xABABAB, 0x287697, 0x7B2FBE, 0x253192, 0x51301A, 0x3B511A, 0xB3312C, 0x1E1B1B};
    private static final int[] TEXT = {0xFFFFFF, 0xFF681F, 0xFF00FF, 0x9AC0CD, 0xFFFF00, 0xBFFF00, 0xFF69B4,
            0x808080, 0xD3D3D3, 0x00FFFF, 0xA020F0, 0x0000FF, 0x8B4513, 0x00FF00, 0xFF0000, 0x000000};
    private static final IntFunction<DyeColor> BY_ID = ByIdMap.continuous(Enum::ordinal, DyeColor.values(),
            ByIdMap.OutOfBoundsStrategy.ZERO);

    private Dyes() {
    }

    @Instead("net/minecraft/world/item/DyeColor.getTextureDiffuseColor")
    public static int texture(DyeColor color) {
        return 0xFF000000 | TEXTURE[color.ordinal()];
    }

    @Instead("net/minecraft/world/item/DyeColor.getFireworkColor")
    public static int firework(DyeColor color) {
        return FIREWORK[color.ordinal()];
    }

    @Instead("net/minecraft/world/item/DyeColor.getTextColor")
    public static int text(DyeColor color) {
        return 0xFF000000 | TEXT[color.ordinal()];
    }

    @Instead("net/minecraft/world/item/DyeColor.getMapColor")
    public static MapColor map(DyeColor color) {
        return MapColor.DYE_TO_DEFAULT_COLOR.pick(color);
    }

    @Instead("net/minecraft/world/item/DyeColor.getTerracottaColor")
    public static MapColor terracotta(DyeColor color) {
        return MapColor.DYE_TO_TERRACOTTA_COLOR.pick(color);
    }

    @Instead("net/minecraft/world/item/DyeColor.byFireworkColor")
    public static DyeColor byFirework(int color) {
        for (DyeColor dye : DyeColor.values()) {
            if (FIREWORK[dye.ordinal()] == color) {
                return dye;
            }
        }

        return null;
    }

    @Instead("net/minecraft/world/item/DyeColor.byId")
    public static DyeColor byId(int id) {
        return BY_ID.apply(id);
    }

    @Instead("net/minecraft/world/level/block/state/BlockBehaviour$Properties.mapColor")
    public static BlockBehaviour.Properties mapColor(BlockBehaviour.Properties properties, DyeColor color) {
        return properties.mapColor(map(color));
    }
}
