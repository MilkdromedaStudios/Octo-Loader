package net.minecraft.client.renderer;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiPipeline;

/** The ways of drawing mods name, where the game names what is to be drawn and finds the way itself. */
public class RenderPipelines {
    public static final RenderPipeline GUI = GuiPipeline.DEFAULT.pipeline();
    public static final RenderPipeline GUI_INVERT = GuiPipeline.INVERT.pipeline();
    public static final RenderPipeline GUI_TEXT_HIGHLIGHT = GuiPipeline.TEXT_HIGHLIGHT.pipeline();
    public static final RenderPipeline GUI_TEXTURED = GuiPipeline.TEXTURED.pipeline();
    public static final RenderPipeline GUI_TEXTURED_PREMULTIPLIED_ALPHA =
            GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA.pipeline();
    public static final RenderPipeline GUI_OPAQUE_TEXTURED_BACKGROUND =
            GuiPipeline.OPAQUE_TEXTURED_BACKGROUND.pipeline();
    public static final RenderPipeline GUI_NAUSEA_OVERLAY = GuiPipeline.NAUSEA_OVERLAY.pipeline();
    public static final RenderPipeline VIGNETTE = GuiPipeline.VIGNETTE.pipeline();
    public static final RenderPipeline CROSSHAIR = GuiPipeline.CROSSHAIR.pipeline();
    public static final RenderPipeline MOJANG_LOGO = GuiPipeline.MOJANG_LOGO.pipeline();
    public static final RenderPipeline GUI_TEXT = GuiPipeline.TEXT.pipeline();
    public static final RenderPipeline GUI_TEXT_GRAYSCALE = GuiPipeline.TEXT_GRAYSCALE.pipeline();
}
