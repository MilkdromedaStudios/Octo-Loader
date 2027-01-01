package octo.game.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferBuilder$RenderedBuffer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import octo.game.Hidden;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * What a mod draws itself, at once: into the world where that is being
 * collected, and otherwise into the screen.
 */
public final class OldDrawing {
    private static final String BUILDER = "com/mojang/blaze3d/vertex/BufferBuilder.";

    private OldDrawing() {
    }

    public static RenderType typeOr(RenderType type) {
        return type == null ? RenderTypes.cutoutMovingBlock() : type;
    }

    private static OrderedSubmitNodeCollector world() {
        return LegacyRenderers.collector() instanceof OrderedSubmitNodeCollector nodes ? nodes : null;
    }

    /** What was added to a render type's buffer. */
    public static void draw(RenderType type, Kept vertices) {
        if (vertices.count() == 0) {
            return;
        }

        OrderedSubmitNodeCollector nodes = world();
        RenderType drawn = typeOr(type);

        if (nodes != null) {
            nodes.submitCustomGeometry(new PoseStack(), drawn, (pose, buffer) -> vertices.replay(buffer));
        } else {
            screen(vertices, OldTypes.mode(drawn), OldTypes.texture(drawn), null, -1);
        }
    }

    /**
     * A mesh drawn with what is set now.
     *
     * @param at where it is drawn, or {@code null} where its vertices are there already
     */
    public static void draw(KeptMesh mesh, Matrix4fc at) {
        if (mesh == null || mesh.vertices().count() == 0) {
            return;
        }

        OrderedSubmitNodeCollector nodes = world();
        int tint = OldState.tint();
        Matrix4f pose = at == null ? OldState.moved() : new Matrix4f(at);
        Kept vertices = mesh.vertices();

        if (nodes != null) {
            RenderType type = OldTypes.current(mesh.format(), mesh.mode());
            boolean flipped = OldState.now().flipped && OldTypes.quads(mesh.mode());
            int[] order = flipped || OldTypes.mode(type) != mesh.mode() && OldTypes.quads(mesh.mode())
                    ? vertices.quads(mesh.mode().name()) : null;

            if (flipped) {
                for (int i = 0; i < order.length; i += 4) {
                    int second = order[i + 1];
                    order[i + 1] = order[i + 3];
                    order[i + 3] = second;
                }
            }

            nodes.submitCustomGeometry(new PoseStack(), type,
                    (ignored, buffer) -> vertices.replay(buffer, order, pose, tint));
        } else {
            screen(vertices, mesh.mode(), vertices.textured() ? OldState.now().texture : null, pose, tint);
        }
    }

    // ------------------------------------------------------------- in a screen

    private static void screen(Kept vertices, VertexFormat$Mode mode, Identifier texture, Matrix4fc at, int tint) {
        GuiGraphicsExtractor out = GuiGraphics.octo$current();

        if (out == null || vertices.textured() && texture == null) {
            return;
        }

        int[] order = vertices.quads(mode.name());

        if (order.length == 0) {
            return;
        }

        TextureSetup textures = TextureSetup.noTexture();

        if (texture != null) {
            TextureHandle handle = Minecraft.getInstance().getTextureManager().getTexture(texture);
            textures = TextureSetup.singleTexture(handle.textureView(), handle.sampler());
        }

        Matrix3x2f pose = new Matrix3x2f(out.pose());
        Object scissors = Hidden.read(GuiGraphicsExtractor.class, "scissorStack", out);
        ScreenRectangle scissor = Hidden.call(scissors.getClass(), "peek", scissors);
        Shape shape = new Shape(vertices, order, pose, at, tint, texture != null, textures, scissor,
                bounds(vertices, order, pose, at, scissor));
        Hidden.<GuiRenderState>read(GuiGraphicsExtractor.class, "guiRenderState", out).addGuiElement(shape);
    }

    private static ScreenRectangle bounds(Kept vertices, int[] order, Matrix3x2fc pose, Matrix4fc at,
            ScreenRectangle scissor) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        Vector2f point = new Vector2f();

        for (int vertex : order) {
            place(vertices, vertex, at, point);
            pose.transformPosition(point);
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
        }

        int x = (int) Math.floor(minX);
        int y = (int) Math.floor(minY);
        ScreenRectangle all = new ScreenRectangle(x, y, (int) Math.ceil(maxX) - x, (int) Math.ceil(maxY) - y);
        return scissor == null ? all : scissor.intersection(all);
    }

    private static void place(Kept vertices, int vertex, Matrix4fc at, Vector2f into) {
        float x = vertices.x(vertex);
        float y = vertices.y(vertex);

        if (at == null) {
            into.set(x, y);
        } else {
            float z = vertices.z(vertex);
            into.set(at.m00() * x + at.m10() * y + at.m20() * z + at.m30(),
                    at.m01() * x + at.m11() * y + at.m21() * z + at.m31());
        }
    }

    private record Shape(Kept vertices, int[] order, Matrix3x2fc pose, Matrix4fc at, int tint, boolean textured,
            TextureSetup textureSetup, ScreenRectangle scissorArea, ScreenRectangle bounds)
            implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            Vector2f point = new Vector2f();

            for (int vertex : order) {
                place(vertices, vertex, at, point);
                VertexConsumer out = consumer.addVertexWith2DPose(pose, point.x, point.y);

                if (textured) {
                    out.setUv(vertices.u(vertex), vertices.v(vertex));
                }

                out.setColor(tint == -1 ? vertices.color(vertex)
                        : net.minecraft.util.ARGB.multiply(vertices.color(vertex), tint));
            }
        }

        @Override
        public GuiPipeline pipeline() {
            return textured ? GuiPipeline.TEXTURED : GuiPipeline.DEFAULT;
        }
    }

    // ---------------------------------------------------------- where it is built

    /** One made by the size it starts at keeps its vertices; the game's are all made for one shape. */
    @Instead(BUILDER + "<init>")
    public static BufferBuilder builder(int size) {
        return new KeptBuilder();
    }

    @Instead(BUILDER + "begin")
    public static void begin(BufferBuilder builder, VertexFormat$Mode mode, VertexFormat format) {
        if (builder instanceof KeptBuilder kept) {
            kept.begin(mode, format);
        }
    }

    @Instead(BUILDER + "end")
    public static BufferBuilder$RenderedBuffer end(BufferBuilder builder) {
        return new BufferBuilder$RenderedBuffer(builder instanceof KeptBuilder kept ? kept.finish() : null);
    }

    @Instead(BUILDER + "endOrDiscardIfEmpty")
    public static BufferBuilder$RenderedBuffer endOrDiscard(BufferBuilder builder) {
        KeptMesh mesh = builder instanceof KeptBuilder kept ? kept.finish() : null;
        return mesh == null ? null : new BufferBuilder$RenderedBuffer(mesh);
    }

    @Instead({ BUILDER + "clear", BUILDER + "discard" })
    public static void discard(BufferBuilder builder) {
        if (builder instanceof KeptBuilder kept) {
            kept.discard();
        }
    }

    @Instead(BUILDER + "building")
    public static boolean building(BufferBuilder builder) {
        return builder instanceof KeptBuilder kept && kept.building();
    }

    // ------------------------------------------------------- the game's buffers

    private static final MultiBufferSource.BufferSource SHARED = MultiBufferSource.immediate((BufferBuilder) null);
    private static final RenderBuffers[] BUFFERS = new RenderBuffers[1];

    /** What is asked for by name where a renderer draws is what that renderer was given. */
    @Instead({ "net/minecraft/client/renderer/RenderBuffers.bufferSource",
            "net/minecraft/client/renderer/RenderBuffers.crumblingBufferSource" })
    public static MultiBufferSource.BufferSource buffers(RenderBuffers buffers) {
        Recorded current = Recorded.current();
        return current != null ? current : SHARED;
    }

    @Instead("net/minecraft/client/Minecraft.renderBuffers")
    public static RenderBuffers renderBuffers(Minecraft minecraft) {
        if (BUFFERS[0] == null) {
            BUFFERS[0] = Hidden.read(GameRenderer.class, "renderBuffers", minecraft.gameRenderer);
        }

        return BUFFERS[0];
    }

    // --------------------------------------------------------- light and overlay

    @Instead("net/minecraft/client/renderer/GameRenderer.lightTexture")
    public static LightTexture lightTexture(GameRenderer renderer) {
        return LightTexture.octo$current();
    }

    private static DynamicTexture overlay;

    /** The colours mobs are tinted with as they are hurt or about to burst, as a texture mods read. */
    @Instead(value = "net/minecraft/client/renderer/texture/OverlayTexture.texture", kind = Instead.Kind.READ)
    public static DynamicTexture overlay(OverlayTexture texture) {
        if (overlay == null) {
            overlay = new DynamicTexture(() -> "octo overlay", 16, 16, false);

            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    overlay.getPixels().setPixel(x, y, y < 8 ? 0xB2FF0000
                            : (int) ((1 - x / 15F * 0.75F) * 255) << 24 | 0xFFFFFF);
                }
            }

            overlay.upload();
        }

        return overlay;
    }
}
