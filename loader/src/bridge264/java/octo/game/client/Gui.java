package octo.game.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FogType;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Screens, and what they are drawn and worked with. */
public final class Gui {
    private static final Map<RenderPipeline, GuiPipeline> PIPELINES =
            Collections.synchronizedMap(new IdentityHashMap<>());

    private Gui() {
    }

    /** A pipeline as the interface takes one; the game's own by the name it has there. */
    @Converts
    public static GuiPipeline pipeline(RenderPipeline pipeline) {
        if (pipeline == null) {
            return GuiPipeline.TEXTURED;
        }

        if (PIPELINES.isEmpty()) {
            for (GuiPipeline own : List.of(GuiPipeline.DEFAULT, GuiPipeline.TEXTURED, GuiPipeline.INVERT,
                    GuiPipeline.TEXT_HIGHLIGHT, GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA, GuiPipeline.VIGNETTE,
                    GuiPipeline.CROSSHAIR, GuiPipeline.OPAQUE_TEXTURED_BACKGROUND, GuiPipeline.NAUSEA_OVERLAY)) {
                PIPELINES.put(own.pipeline(), own);
            }
        }

        return PIPELINES.computeIfAbsent(pipeline, made -> GuiPipeline.of(() -> made));
    }

    /** What is drawn into, as an event or a method that only hands it out now used to. */
    @Converts
    public static GuiGraphics graphics(GuiGraphicsExtractor out) {
        return out == null ? null : GuiGraphics.octo$of(out);
    }

    private static final String EVENTS = "net/neoforged/neoforge/client/event/";
    private static final String FORGE_EVENTS = "net/minecraftforge/client/event/";
    private static final String DRAWN = "(*)Lnet/minecraft/client/gui/GuiGraphics;";

    /** The same from the events, which are the loader's and so known here by name alone. */
    @Instead(value = { EVENTS + "ScreenEvent$Render.getGuiGraphics", EVENTS + "ContainerScreenEvent$Render.getGuiGraphics",
            EVENTS + "RenderGuiEvent.getGuiGraphics", EVENTS + "RenderGuiLayerEvent.getGuiGraphics",
            EVENTS + "CustomizeGuiOverlayEvent.getGuiGraphics", FORGE_EVENTS + "ScreenEvent$Render.getGuiGraphics",
            FORGE_EVENTS + "ContainerScreenEvent$Render.getGuiGraphics",
            FORGE_EVENTS + "CustomizeGuiOverlayEvent.getGuiGraphics" }, descriptor = DRAWN)
    public static GuiGraphics graphics(Object event) {
        return graphics(extractor(event, "getGuiGraphics"));
    }

    @Instead(value = { EVENTS + "RenderTooltipEvent.getGraphics", FORGE_EVENTS + "RenderTooltipEvent.getGraphics" },
            descriptor = DRAWN)
    public static GuiGraphics tooltipGraphics(Object event) {
        return graphics(extractor(event, "getGraphics"));
    }

    private static GuiGraphicsExtractor extractor(Object event, String name) {
        try {
            return (GuiGraphicsExtractor) event.getClass().getMethod(name).invoke(event);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Converts
    public static RenderPipeline pipeline(GuiPipeline pipeline) {
        return pipeline.pipeline();
    }

    @Instead("net/minecraft/client/Camera.getFluidInCamera")
    public static FogType fluid(Camera camera) {
        return camera.getFogType();
    }

    @Instead("net/minecraft/client/MouseHandler.xpos")
    public static double mouseX(MouseHandler mouse) {
        return Hidden.<Double>read(MouseHandler.class, "xpos", mouse);
    }

    @Instead("net/minecraft/client/MouseHandler.ypos")
    public static double mouseY(MouseHandler mouse) {
        return Hidden.<Double>read(MouseHandler.class, "ypos", mouse);
    }

    /** Which buttons are held, by the numbers mods know them by: left, right, middle. */
    private static boolean pressed(int button) {
        return octo.legacy.OldInput.holding(button);
    }

    @Instead("net/minecraft/client/MouseHandler.isLeftPressed")
    public static boolean left(MouseHandler mouse) {
        return pressed(0);
    }

    @Instead("net/minecraft/client/MouseHandler.isRightPressed")
    public static boolean right(MouseHandler mouse) {
        return pressed(1);
    }

    @Instead("net/minecraft/client/MouseHandler.isMiddlePressed")
    public static boolean middle(MouseHandler mouse) {
        return pressed(2);
    }

    @Instead("net/minecraft/client/gui/components/AbstractWidget.isHoveredOrFocused")
    public static boolean isHoveredOrFocused(AbstractWidget widget) {
        return widget.isHovered() || widget.isFocused();
    }

    @Instead("net/minecraft/client/gui/components/SubtitleOverlay.onPlaySound")
    public static void played(SubtitleOverlay overlay, SoundInstance sound, WeighedSoundEvents events, float range) {
        overlay.onPlaySound(sound, events, range, true);
    }

    /** What is under the mouse says its name first; the game asks what moved it to, which is not always that. */
    @Overridden("net/minecraft/client/gui/narration/NarratableEntry")
    public interface Narrated {
        NarratableEntry.NarrationPriority narrationPriority();

        static NarratableEntry.NarrationPriority narrationPriority(Narrated entry, NarrationTrigger trigger) {
            return entry.narrationPriority();
        }
    }

    @Instead("net/minecraft/client/gui/narration/NarratableEntry.narrationPriority")
    public static NarratableEntry.NarrationPriority narrationPriority(NarratableEntry entry) {
        return entry.narrationPriority(NarrationTrigger.values()[0]);
    }

    @SuppressWarnings("unchecked")
    @Instead("net/minecraft/client/gui/screens/Screen.addRenderableOnly")
    public static Renderable addRenderableOnly(Screen screen, Renderable shown) {
        Hidden.<List<Renderable>>read(Screen.class, "renderables", screen).add(shown);
        return shown;
    }

    // ---- slots, which are widgets of their own now

    private static SlotWidget hovered(AbstractContainerScreen<?> screen) {
        return Hidden.call(AbstractContainerScreen.class, "getHoveredSlot", screen);
    }

    @Instead(value = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen.hoveredSlot",
            kind = Instead.Kind.READ)
    public static Slot hoveredSlot(AbstractContainerScreen<?> screen) {
        SlotWidget widget = hovered(screen);
        return widget == null ? null : widget.slot();
    }

    @Converts
    public static Slot slot(SlotWidget widget) {
        return widget == null ? null : widget.slot();
    }

    @Converts
    public static SlotWidget widget(Slot slot) {
        if (slot == null || !(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return null;
        }

        for (Object child : screen.children()) {
            if (child instanceof SlotWidget widget && widget.slot() == slot) {
                return widget;
            }
        }

        return null;
    }

    @Instead("net/minecraft/client/gui/screens/inventory/AbstractContainerScreen.getTooltipFromContainerItem")
    public static List<Component> tooltip(AbstractContainerScreen<?> screen, ItemStack stack) {
        return Screen.getTooltipFromItem(Minecraft.getInstance(), stack);
    }

    @Instead(value = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen.getTooltipFromContainerItem",
            kind = Instead.Kind.SUPER)
    public static List<Component> ownTooltip(AbstractContainerScreen<?> screen, ItemStack stack) {
        return tooltip(screen, stack);
    }

    @Instead("net/minecraft/client/gui/screens/recipebook/RecipeBookComponent.updateScreenPosition")
    public static int bookPosition(RecipeBookComponent<?> book, int width, int imageWidth) {
        return book.isVisible() && width >= 379 ? 177 + (width - imageWidth - 200) / 2 : (width - imageWidth) / 2;
    }
}
