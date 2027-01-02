package octo.game.client;

import java.util.function.Supplier;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;

/**
 * The size of a letter, asked for off the render thread.
 *
 * <p>The game gathers every item's tooltip on a worker to search through, and
 * a mod that adds to one may measure text to lay its lines out. Measuring a
 * letter now also draws it into the font's texture the first time, and doing
 * that off the render thread ends the whole process, not just the worker.
 */
public final class Glyphs {
    private Glyphs() {
    }

    @Asks("net/minecraft/client/gui/font/FontSet$DelayedBake.get()Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;")
    public static BakedGlyph measured(Supplier<?> bake) {
        return !RenderSystem.isOnRenderThread() && Hidden.read(bake.getClass(), "unbaked", bake) instanceof UnbakedGlyph glyph
                ? new Measured(glyph.info()) : null;
    }

    /** A letter's measures alone; nothing off the render thread draws. */
    public record Measured(GlyphInfo info) implements BakedGlyph {
        @Override
        public TextRenderable.Styled createGlyph(float x, float y, int color, int shadow, Style style, float bold,
                float shadowOffset) {
            return null;
        }
    }
}
