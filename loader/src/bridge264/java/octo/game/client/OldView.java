package octo.game.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Camera;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import octo.game.Hidden;
import octo.game.event.Events;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** What mods asked of how the world is looked at: how wide, how far, under what sky and with what settings. */
public final class OldView {
    private static final String RENDERER = "net/minecraft/client/renderer/GameRenderer.";

    private OldView() {
    }

    private static CameraRenderState camera(GameRenderer renderer) {
        return renderer.gameRenderState().levelRenderState.cameraRenderState;
    }

    @Instead(RENDERER + "getProjectionMatrix")
    public static Matrix4f projection(GameRenderer renderer, double fov) {
        var window = Minecraft.getInstance().getWindow();
        float aspect = window.getHeight() == 0 ? 1 : (float) window.getWidth() / window.getHeight();
        // As the game's own goes: depth runs the other way round since 26.x.
        Matrix4f now = new Matrix4f(camera(renderer).projectionMatrix);
        float scale = (float) (1.0 / Math.tan(Math.toRadians(Math.max(1, fov)) / 2));
        return now.m00(scale / aspect).m11(scale);
    }

    @Instead(RENDERER + "getFov")
    public static double fov(GameRenderer renderer, Camera camera, float partialTick, boolean withSettings) {
        return withSettings ? camera.getFov() : 70.0;
    }

    @Instead(RENDERER + "getRenderDistance")
    public static float renderDistance(GameRenderer renderer) {
        return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0F;
    }

    @Instead(RENDERER + "getDepthFar")
    public static float depthFar(GameRenderer renderer) {
        return camera(renderer).depthFar;
    }

    @Instead(RENDERER + "getDarkenWorldAmount")
    public static float darkened(GameRenderer renderer, float partialTick) {
        return renderer.bossOverlayWorldDarkening(partialTick);
    }

    /** What is drawn is given to the game as it is, and the game draws all of it with the camera's own. */
    @Instead(RENDERER + "resetProjectionMatrix")
    public static void projection(GameRenderer renderer, Matrix4f projection) {
    }

    // -------------------------------------------------------------- sky

    private static Map<Identifier, DimensionSpecialEffects> effects;

    private static synchronized Map<Identifier, DimensionSpecialEffects> effects() {
        if (effects == null) {
            Map<Identifier, DimensionSpecialEffects> all = new HashMap<>();
            all.put(Identifier.withDefaultNamespace("overworld"), new DimensionSpecialEffects.OverworldEffects());
            all.put(Identifier.withDefaultNamespace("the_nether"), new DimensionSpecialEffects.NetherEffects());
            all.put(Identifier.withDefaultNamespace("the_end"), new DimensionSpecialEffects.EndEffects());
            Events.toMods("client.event.RegisterDimensionSpecialEffectsEvent", all);
            effects = all;
        }

        return effects;
    }

    @Instead("net/minecraft/client/multiplayer/ClientLevel.effects")
    public static DimensionSpecialEffects effects(ClientLevel level) {
        Map<Identifier, DimensionSpecialEffects> all = effects();
        DimensionSpecialEffects theirs = all.get(level.dimension().identifier());

        if (theirs == null) {
            theirs = level.dimensionTypeRegistration().unwrapKey().map(key -> all.get(key.identifier())).orElse(null);
        }

        return theirs != null ? theirs : all.get(Identifier.withDefaultNamespace(
                level.dimensionType().hasCeiling() ? "the_nether" : "overworld"));
    }

    // --------------------------------------------------------- settings

    private static OptionInstance<GraphicsStatus> graphics;

    /** The way the game looks, as near as it comes to one of the three there were. */
    @Instead("net/minecraft/client/Options.graphicsMode")
    public static OptionInstance<GraphicsStatus> graphicsMode(Options options) {
        if (graphics == null) {
            graphics = new OptionInstance<>("options.graphics", OptionInstance.noTooltip(), (caption, value) -> caption,
                    new OptionInstance.Enum<>(Arrays.asList(GraphicsStatus.values()),
                            com.mojang.serialization.Codec.INT.xmap(GraphicsStatus::byId, GraphicsStatus::getId)),
                    GraphicsStatus.FANCY, value -> {
                    });
        }

        GraphicsPreset preset = options.graphicsPreset().get();
        GraphicsStatus now = preset == GraphicsPreset.FAST ? GraphicsStatus.FAST
                : preset == GraphicsPreset.FABULOUS ? GraphicsStatus.FABULOUS : GraphicsStatus.FANCY;
        Hidden.write(OptionInstance.class, "value", graphics, now);
        return graphics;
    }

    @Instead("net/minecraft/client/Minecraft.useFancyGraphics")
    public static boolean fancy() {
        return Minecraft.getInstance().options.graphicsPreset().get() != GraphicsPreset.FAST;
    }

    @Instead("net/minecraft/client/Minecraft.useShaderTransparency")
    public static boolean fabulous() {
        return false;
    }

    // ------------------------------------------------- bigger than a block

    /**
     * A corner of a part of a model. One further out than two blocks is left
     * out with its whole model by the game, and mods have those: their
     * loaders took the limit away.
     */
    @Asks("net/minecraft/client/resources/model/cuboid/CuboidModelElement$Deserializer.getPosition("
            + "Lcom/google/gson/JsonObject;Ljava/lang/String;)Lorg/joml/Vector3f;")
    public static Vector3f corner(JsonObject element, String name) {
        if (!(element.get(name) instanceof com.google.gson.JsonArray array) || array.size() != 3) {
            return null;
        }

        try {
            return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
        } catch (RuntimeException e) {
            // Not numbers, which the game has its own words for.
            return null;
        }
    }
}
