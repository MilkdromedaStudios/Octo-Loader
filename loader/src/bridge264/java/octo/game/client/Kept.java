package octo.game.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.Arrays;

/** Vertices kept as they were given, to be given on to the game when it takes them. */
public final class Kept implements VertexConsumer {
    private static final int FLOATS = 9;
    private static final int INTS = 3;

    private float[] floats = new float[FLOATS * 32];
    private int[] ints = new int[INTS * 32];
    private int count;
    private boolean textured;

    public int count() {
        return count;
    }

    /** Whether any vertex says where on a texture it is. */
    public boolean textured() {
        return textured;
    }

    public float x(int vertex) {
        return floats[vertex * FLOATS];
    }

    public float y(int vertex) {
        return floats[vertex * FLOATS + 1];
    }

    public float z(int vertex) {
        return floats[vertex * FLOATS + 2];
    }

    public float u(int vertex) {
        return floats[vertex * FLOATS + 3];
    }

    public float v(int vertex) {
        return floats[vertex * FLOATS + 4];
    }

    public int color(int vertex) {
        return ints[vertex * INTS];
    }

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
        floats[f + 8] = 2;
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
            textured = true;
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
        if (count > 0) {
            floats[(count - 1) * FLOATS + 8] = width;
        }

        return this;
    }

    /** Everything, where it belongs already. */
    public void replay(VertexConsumer buffer) {
        replay(buffer, null, null, -1);
    }

    /**
     * @param order which vertices in which order, or {@code null} for all as they came
     * @param at    where they are drawn, or {@code null} where they are there already
     * @param tint  what each colour is multiplied by, as ARGB
     */
    public void replay(VertexConsumer buffer, int[] order, Matrix4fc at, int tint) {
        int total = order == null ? count : order.length;
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        Matrix3f turned = at == null ? null : at.normal(new Matrix3f());

        for (int n = 0; n < total; n++) {
            int vertex = order == null ? n : order[n];
            int f = vertex * FLOATS;
            int i = vertex * INTS;
            position.set(floats[f], floats[f + 1], floats[f + 2]);
            normal.set(floats[f + 5], floats[f + 6], floats[f + 7]);

            if (at != null) {
                at.transformPosition(position);
                turned.transform(normal);

                if (normal.lengthSquared() > 0) {
                    normal.normalize();
                }
            }

            buffer.addVertex(position.x, position.y, position.z, tint == -1 ? ints[i] : ARGB.multiply(ints[i], tint),
                    floats[f + 3], floats[f + 4], ints[i + 1], ints[i + 2], normal.x, normal.y, normal.z);
            buffer.setLineWidth(floats[f + 8]);
        }
    }

    /** The vertices of shapes drawn one way in the order four-sided shapes take them, or none where they cannot be. */
    public int[] quads(String mode) {
        switch (mode) {
            case "QUADS" -> {
                int[] out = new int[count - count % 4];

                for (int i = 0; i < out.length; i++) {
                    out[i] = i;
                }

                return out;
            }
            case "TRIANGLES" -> {
                int[] out = new int[count / 3 * 4];

                for (int t = 0; t < count / 3; t++) {
                    out[t * 4] = t * 3;
                    out[t * 4 + 1] = t * 3 + 1;
                    out[t * 4 + 2] = t * 3 + 2;
                    out[t * 4 + 3] = t * 3 + 2;
                }

                return out;
            }
            case "TRIANGLE_STRIP", "TRIANGLE_FAN" -> {
                int[] out = new int[Math.max(0, count - 2) * 4];
                boolean fan = mode.equals("TRIANGLE_FAN");

                for (int t = 0; t < count - 2; t++) {
                    boolean even = t % 2 == 0;
                    out[t * 4] = fan ? 0 : even ? t : t + 1;
                    out[t * 4 + 1] = fan || even ? t + 1 : t;
                    out[t * 4 + 2] = t + 2;
                    out[t * 4 + 3] = t + 2;
                }

                return out;
            }
            default -> {
                return new int[0];
            }
        }
    }
}
