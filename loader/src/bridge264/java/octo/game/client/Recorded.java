package octo.game.client;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import studios.milkdromeda.octo.bridge.client.Drawing;

/**
 * The buffers a renderer from before 26.x draws into: they keep each vertex,
 * and give the game all of them, render type by render type, once the
 * renderer is done.
 */
public final class Recorded implements Drawing.Recorder, java.lang.reflect.InvocationHandler {
    private final Map<RenderType, Vertices> byType = new LinkedHashMap<>();
    private final Object buffers;

    public Recorded() {
        // The game's own name for it is a class added back from the release
        // the mod came from, whose methods this cannot name while it is built.
        buffers = java.lang.reflect.Proxy.newProxyInstance(MultiBufferSource.class.getClassLoader(),
                new Class<?>[] { MultiBufferSource.class }, this);
    }

    @Override
    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] arguments) throws Throwable {
        return switch (method.getName()) {
            case "getBuffer" -> getBuffer((RenderType) arguments[0]);
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == arguments[0];
            case "toString" -> "what an old renderer draws into";
            default -> method.isDefault() ? java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, arguments)
                    : null;
        };
    }

    public VertexConsumer getBuffer(RenderType type) {
        return byType.computeIfAbsent(type == null ? RenderTypes.cutoutMovingBlock() : type, made -> new Vertices());
    }

    @Override
    public Object buffers() {
        return buffers;
    }

    @Override
    public void submit(Object collector) {
        if (collector instanceof OrderedSubmitNodeCollector nodes) {
            byType.forEach((type, vertices) -> {
                if (vertices.count > 0) {
                    nodes.submitCustomGeometry(new PoseStack(), type, (pose, buffer) -> vertices.replay(buffer));
                }
            });
        }
    }

    /** One render type's vertices, where they belong already. */
    private static final class Vertices implements VertexConsumer {
        private static final int FLOATS = 8;
        private static final int INTS = 3;
        private float[] floats = new float[FLOATS * 64];
        private int[] ints = new int[INTS * 64];
        private int count;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if ((count + 1) * FLOATS > floats.length) {
                floats = Arrays.copyOf(floats, floats.length * 2);
                ints = Arrays.copyOf(ints, ints.length * 2);
            }

            int f = count * FLOATS;
            int i = count * INTS;
            floats[f] = x;
            floats[f + 1] = y;
            floats[f + 2] = z;
            floats[f + 3] = 0;
            floats[f + 4] = 0;
            floats[f + 5] = 0;
            floats[f + 6] = 1;
            floats[f + 7] = 0;
            ints[i] = -1;
            ints[i + 1] = OverlayTexture.NO_OVERLAY;
            ints[i + 2] = 0xF000F0;
            count++;
            return this;
        }

        private VertexConsumer set(int at, int value) {
            if (count > 0) {
                ints[(count - 1) * INTS + at] = value;
            }

            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return set(0, (a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255);
        }

        @Override
        public VertexConsumer setColor(int color) {
            return set(0, color);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (count > 0) {
                floats[(count - 1) * FLOATS + 3] = u;
                floats[(count - 1) * FLOATS + 4] = v;
            }

            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return set(1, v << 16 | u & 0xFFFF);
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return set(2, v << 16 | u & 0xFFFF);
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (count > 0) {
                floats[(count - 1) * FLOATS + 5] = x;
                floats[(count - 1) * FLOATS + 6] = y;
                floats[(count - 1) * FLOATS + 7] = z;
            }

            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        void replay(VertexConsumer buffer) {
            for (int n = 0; n < count; n++) {
                int f = n * FLOATS;
                int i = n * INTS;
                buffer.addVertex(floats[f], floats[f + 1], floats[f + 2], ints[i], floats[f + 3], floats[f + 4],
                        ints[i + 1], ints[i + 2], floats[f + 5], floats[f + 6], floats[f + 7]);
            }
        }
    }
}
