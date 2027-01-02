package net.minecraft.client.renderer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import octo.game.client.Panoramas;

/**
 * The spinning title panorama as screens drew it until 26.x: a cube map of
 * the mod's own, turned by the game. It is drawn in the place of the game's
 * in the frame it is asked for, as there is room for one behind a screen.
 */
public class PanoramaRenderer {
    public static final Identifier PANORAMA_OVERLAY = Panorama.PANORAMA_OVERLAY;

    private final CubeMap cubeMap;

    /** @param cubeMap what is on its six sides; none for the game's own */
    public PanoramaRenderer(CubeMap cubeMap) {
        this.cubeMap = cubeMap;
    }

    public void render(GuiGraphics graphics, int width, int height, float fade, float partialTick) {
        GuiGraphicsExtractor out = graphics.octo$enter();

        try {
            if (out != null) {
                Panoramas.draw(cubeMap, out, width, height);
            }
        } finally {
            graphics.octo$leave();
        }
    }

    /** As it was before 1.20.5, over the whole screen. */
    public void render(float partialTick, float fade) {
        GuiGraphicsExtractor out = GuiGraphics.octo$current();

        if (out != null) {
            Panoramas.draw(cubeMap, out, out.guiWidth(), out.guiHeight());
        }
    }
}
