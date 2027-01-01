package octo.game.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.backend.opengl.GlProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * What mods set before they drew something until 26.x: a shader, textures, a
 * colour, whether and how to blend, test depth and leave out back faces.
 *
 * <p>All of it is part of a pipeline now, made ahead of time. It is kept here
 * as it is set, and read when a render type is made of it or something is
 * drawn with it.
 */
public final class OldState {
    private static final String SYSTEM = "com/mojang/blaze3d/systems/RenderSystem.";

    /** One set of it, which a render type being made has its own of. */
    static final class Values {
        Object shader;
        Identifier texture;
        float red = 1;
        float green = 1;
        float blue = 1;
        float alpha = 1;
        boolean blend;
        BlendFactor source = BlendFactor.SRC_ALPHA;
        BlendFactor destination = BlendFactor.ONE_MINUS_SRC_ALPHA;
        BlendFactor sourceAlpha = BlendFactor.ONE;
        BlendFactor destinationAlpha = BlendFactor.ZERO;
        boolean cull = true;
        boolean depthTest = true;
        int depthFunction = 515;
        boolean depthWrite = true;
        boolean colorWrite = true;
        boolean alphaWrite = true;
        boolean lightmap;
        boolean overlay;
        boolean flipped;
        Matrix4f textureMatrix;
        /** The render type set up, and whether anything was set since. */
        RenderType type;
        boolean changed;

        BlendFunction blending() {
            return blend ? new BlendFunction(source, destination, sourceAlpha, destinationAlpha) : null;
        }

        String shaderName() {
            Object made = shader;

            if (made instanceof Supplier<?> supplier) {
                try {
                    made = supplier.get();
                } catch (RuntimeException | LinkageError e) {
                    made = null;
                }
            }

            return OldShaders.name(made);
        }
    }

    private static Values now = new Values();

    private OldState() {
    }

    static Values now() {
        return now;
    }

    /** What setting something up comes to, without changing what is set. */
    static Values of(Runnable setting) {
        Values before = now;
        Values made = new Values();
        now = made;

        try {
            setting.run();
        } finally {
            now = before;
        }

        return made;
    }

    static int tint() {
        return now.red == 1 && now.green == 1 && now.blue == 1 && now.alpha == 1 ? -1
                : ARGB.colorFromFloat(clamp(now.alpha), clamp(now.red), clamp(now.green), clamp(now.blue));
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    // ----------------------------------------------------------------- blending

    @Instead(SYSTEM + "enableBlend")
    public static void enableBlend() {
        now.blend = true;
        now.changed = true;
    }

    @Instead(SYSTEM + "disableBlend")
    public static void disableBlend() {
        now.blend = false;
        now.changed = true;
    }

    @Instead(SYSTEM + "defaultBlendFunc")
    public static void defaultBlendFunc() {
        blendFuncSeparate(770, 771, 1, 0);
    }

    @Instead(SYSTEM + "blendFunc")
    public static void blendFunc(GlStateManager.SourceFactor source, GlStateManager.DestFactor destination) {
        blendFunc(source.value, destination.value);
    }

    @Instead(SYSTEM + "blendFunc")
    public static void blendFunc(int source, int destination) {
        blendFuncSeparate(source, destination, source, destination);
    }

    @Instead(SYSTEM + "blendFuncSeparate")
    public static void blendFuncSeparate(GlStateManager.SourceFactor source, GlStateManager.DestFactor destination,
            GlStateManager.SourceFactor sourceAlpha, GlStateManager.DestFactor destinationAlpha) {
        blendFuncSeparate(source.value, destination.value, sourceAlpha.value, destinationAlpha.value);
    }

    @Instead(SYSTEM + "blendFuncSeparate")
    public static void blendFuncSeparate(int source, int destination, int sourceAlpha, int destinationAlpha) {
        now.source = factor(source);
        now.destination = factor(destination);
        now.sourceAlpha = factor(sourceAlpha);
        now.destinationAlpha = factor(destinationAlpha);
        now.changed = true;
    }

    private static BlendFactor factor(int number) {
        for (GlStateManager.SourceFactor factor : GlStateManager.SourceFactor.values()) {
            if (factor.value == number) {
                return BlendFactor.valueOf(factor.name());
            }
        }

        return BlendFactor.ONE;
    }

    @Instead(SYSTEM + "blendEquation")
    public static void blendEquation(int mode) {
    }

    // ------------------------------------------------------ depth, faces, masks

    @Instead(SYSTEM + "enableDepthTest")
    public static void enableDepthTest() {
        now.depthTest = true;
        now.changed = true;
    }

    @Instead(SYSTEM + "disableDepthTest")
    public static void disableDepthTest() {
        now.depthTest = false;
        now.changed = true;
    }

    @Instead(SYSTEM + "depthFunc")
    public static void depthFunc(int function) {
        now.depthFunction = function;
        now.changed = true;
    }

    @Instead(SYSTEM + "depthMask")
    public static void depthMask(boolean write) {
        now.depthWrite = write;
        now.changed = true;
    }

    @Instead(SYSTEM + "enableCull")
    public static void enableCull() {
        now.cull = true;
        now.changed = true;
    }

    @Instead(SYSTEM + "disableCull")
    public static void disableCull() {
        now.cull = false;
        now.changed = true;
    }

    @Instead(SYSTEM + "colorMask")
    public static void colorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        now.colorWrite = red || green || blue;
        now.alphaWrite = alpha;
        now.changed = true;
    }

    // --------------------------------------------------------- shader and colour

    @Instead(SYSTEM + "setShader")
    public static void setShader(Supplier<?> shader) {
        now.shader = shader;
        now.changed = true;
    }

    @Instead(SYSTEM + "getShader")
    public static GlProgram getShader() {
        Object shader = now.shader instanceof Supplier<?> supplier ? supplier.get() : now.shader;
        return shader instanceof GlProgram program ? program : OldShaders.named("");
    }

    @Instead(SYSTEM + "setShaderColor")
    public static void setShaderColor(float red, float green, float blue, float alpha) {
        now.red = red;
        now.green = green;
        now.blue = blue;
        now.alpha = alpha;
    }

    @Instead(SYSTEM + "getShaderColor")
    public static float[] getShaderColor() {
        return new float[] { now.red, now.green, now.blue, now.alpha };
    }

    // ----------------------------------------------------------------- textures

    /** The numbers the graphics card knew textures by, which mods pass around. */
    private static final Map<Integer, WeakReference<AbstractTexture>> BY_NUMBER = new ConcurrentHashMap<>();
    private static final Map<AbstractTexture, Integer> NUMBERS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final AtomicInteger LAST = new AtomicInteger(1 << 24);

    @Instead("net/minecraft/client/renderer/texture/AbstractTexture.getId")
    public static int number(AbstractTexture texture) {
        return NUMBERS.computeIfAbsent(texture, made -> {
            int number = LAST.incrementAndGet();
            BY_NUMBER.put(number, new WeakReference<>(made));
            return number;
        });
    }

    @Instead("net/minecraft/client/renderer/texture/AbstractTexture.bind")
    public static void bind(AbstractTexture texture) {
        setShaderTexture(0, Textures.id(texture));
    }

    @Instead("net/minecraft/client/renderer/texture/TextureManager.bindForSetup")
    public static void bind(TextureManager textures, Identifier id) {
        setShaderTexture(0, id);
    }

    @Instead(SYSTEM + "setShaderTexture")
    public static void setShaderTexture(int unit, Identifier id) {
        if (unit == 0) {
            now.texture = id;
            now.changed = true;
        }
    }

    @Instead(SYSTEM + "setShaderTexture")
    public static void setShaderTexture(int unit, int number) {
        WeakReference<AbstractTexture> texture = BY_NUMBER.get(number);

        if (texture != null && texture.get() != null) {
            setShaderTexture(unit, Textures.id(texture.get()));
        }
    }

    @Instead(SYSTEM + "bindTexture")
    public static void bindTexture(int number) {
        setShaderTexture(0, number);
    }

    @Instead(SYSTEM + "setTextureMatrix")
    public static void setTextureMatrix(Matrix4f matrix) {
        now.textureMatrix = new Matrix4f(matrix);
        now.changed = true;
    }

    @Instead(SYSTEM + "resetTextureMatrix")
    public static void resetTextureMatrix() {
        now.textureMatrix = null;
        now.changed = true;
    }

    @Instead("net/minecraft/client/renderer/texture/OverlayTexture.setupOverlayColor")
    public static void overlay(OverlayTexture texture) {
        now.overlay = true;
    }

    @Instead("net/minecraft/client/renderer/texture/OverlayTexture.teardownOverlayColor")
    public static void noOverlay(OverlayTexture texture) {
        now.overlay = false;
    }

    public static void lightmap(boolean used) {
        now.lightmap = used;
    }

    // ------------------------------------------------------------ render types

    @Instead("net/minecraft/client/renderer/rendertype/RenderType.setupRenderState")
    public static void setUp(RenderType type) {
        Values was = now;
        now = new Values();
        now.red = was.red;
        now.green = was.green;
        now.blue = was.blue;
        now.alpha = was.alpha;
        now.flipped = was.flipped;
        OldTypes.describe(type, now);
        now.type = type;
        now.changed = false;
    }

    @Instead("net/minecraft/client/renderer/rendertype/RenderType.clearRenderState")
    public static void clear(RenderType type) {
        Values was = now;
        now = new Values();
        now.red = was.red;
        now.green = was.green;
        now.blue = was.blue;
        now.alpha = was.alpha;
        now.flipped = was.flipped;
    }

    // ---------------------------------------------------------------- matrices

    /** Where old code draws to is where the game collects what is drawn: the view is turned after. */
    @Instead(SYSTEM + "getModelViewMatrix")
    public static Matrix4f getModelViewMatrix() {
        return new Matrix4f(MODEL_VIEW.last().pose());
    }

    @Instead(SYSTEM + "getProjectionMatrix")
    public static Matrix4f getProjectionMatrix() {
        return new Matrix4f(Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState
                .projectionMatrix);
    }

    @Instead(SYSTEM + "applyModelViewMatrix")
    public static void applyModelViewMatrix() {
    }

    @Instead(SYSTEM + "getShaderFogStart")
    public static float getShaderFogStart() {
        return 0;
    }

    @Instead(SYSTEM + "getShaderFogEnd")
    public static float getShaderFogEnd() {
        return Float.MAX_VALUE;
    }

    @Instead(SYSTEM + "getShaderFogColor")
    public static float[] getShaderFogColor() {
        return new float[] { 1, 1, 1, 1 };
    }

    @Instead(SYSTEM + "renderThreadTesselator")
    public static Tesselator renderThreadTesselator() {
        return Tesselator.getInstance();
    }

    /** 1.20's own stack for it, which what is drawn at once is moved by. */
    private static final PoseStack MODEL_VIEW = new PoseStack();

    @Instead(value = SYSTEM + "getModelViewStack", descriptor = "()Lcom/mojang/blaze3d/vertex/PoseStack;")
    public static PoseStack modelViewStack() {
        return MODEL_VIEW;
    }

    /** Where what is drawn at once goes, or {@code null} where it is there already. */
    static Matrix4f moved() {
        Matrix4f moved = MODEL_VIEW.last().pose();
        return (moved.properties() & Matrix4f.PROPERTY_IDENTITY) != 0 || moved.equals(new Matrix4f(), 1e-6F) ? null
                : new Matrix4f(moved);
    }

    /** What old code turns directions by to have them as they were before the view was: nothing turns them here. */
    @Instead(SYSTEM + "getInverseViewRotationMatrix")
    public static Matrix3f getInverseViewRotationMatrix() {
        return new Matrix3f();
    }

    @Instead(SYSTEM + "getTextureMatrix")
    public static Matrix4f getTextureMatrix() {
        return now.textureMatrix == null ? new Matrix4f() : new Matrix4f(now.textureMatrix);
    }

    @Instead(SYSTEM + "getVertexSorting")
    public static VertexSorting getVertexSorting() {
        return VertexSorting.DISTANCE_TO_ORIGIN;
    }

    @Instead(SYSTEM + "getShaderLineWidth")
    public static float getShaderLineWidth() {
        return 1;
    }

    @Instead(SYSTEM + "getShaderGameTime")
    public static float getShaderGameTime() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0 : (minecraft.level.getGameTime() % 24000L
                + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 24000F;
    }

    @Instead(SYSTEM + "maxSupportedTextureSize")
    public static int maxSupportedTextureSize() {
        return 16384;
    }

    // ----------------------------------------------------------------- threads

    @Instead({ SYSTEM + "isOnRenderThreadOrInit", SYSTEM + "isOnGameThread", SYSTEM + "isInInitPhase" })
    public static boolean isOnRenderThreadOrInit() {
        return RenderSystem.isOnRenderThread();
    }

    /** Something to be done on the thread that draws, by what 1.21 had for it. */
    @Instead(SYSTEM + "recordRenderCall")
    public static void recordRenderCall(Object call) {
        Minecraft.getInstance().execute(() -> {
            try {
                java.lang.reflect.Method execute = call.getClass().getMethod("execute");
                execute.setAccessible(true);
                execute.invoke(call);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // ------------------------------------------------- the same, asked of OpenGL

    /** Reached from a mod's own calls into OpenGL ({@code GlContextGuard}). */
    public static void glEnable(int what) {
        switch (what) {
            case 2884 -> enableCull();
            case 3042 -> enableBlend();
            case 2929 -> enableDepthTest();
            default -> {
            }
        }
    }

    public static void glDisable(int what) {
        switch (what) {
            case 2884 -> disableCull();
            case 3042 -> disableBlend();
            case 2929 -> disableDepthTest();
            default -> {
            }
        }
    }

    /** Which way round a face is seen from the front: its vertices are given the other way round for it. */
    public static void glFrontFace(int which) {
        now.flipped = which == 2304;
    }

    public static void glCullFace(int which) {
        now.flipped = which == 1028;
    }

    public static void glDepthMask(boolean write) {
        depthMask(write);
    }

    public static void glDepthFunc(int function) {
        depthFunc(function);
    }

    public static void glBlendFunc(int source, int destination) {
        blendFunc(source, destination);
    }

    public static void glBlendFuncSeparate(int source, int destination, int sourceAlpha, int destinationAlpha) {
        blendFuncSeparate(source, destination, sourceAlpha, destinationAlpha);
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        colorMask(red, green, blue, alpha);
    }
}
