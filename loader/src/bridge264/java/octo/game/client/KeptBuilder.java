package octo.game.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

/**
 * The buffer mods add their own shapes' vertices to. The game's is written to
 * at once and for one format; this one keeps the vertices, for a shape that
 * may be drawn in the world or in a screen, now or every frame from here on.
 */
public final class KeptBuilder extends BufferBuilder {
    private static final ByteBufferBuilder UNWRITTEN = new ByteBufferBuilder(16);

    private Kept vertices;
    private VertexFormat$Mode mode = VertexFormat$Mode.QUADS;
    private VertexFormat format;

    public KeptBuilder() {
        // The game's own part only holds this one's place: nothing is written to it.
        super(UNWRITTEN, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
    }

    public KeptBuilder begin(VertexFormat$Mode mode, VertexFormat format) {
        this.mode = mode == null ? VertexFormat$Mode.QUADS : mode;
        this.format = format;
        this.vertices = new Kept();
        return this;
    }

    public boolean building() {
        return vertices != null;
    }

    public void discard() {
        vertices = null;
    }

    /** What was added since it was begun, which it forgets; {@code null} for nothing. */
    public KeptMesh finish() {
        Kept done = vertices;
        vertices = null;
        return done == null || done.count() == 0 ? null : new KeptMesh(done, mode, format);
    }

    private Kept vertices() {
        if (vertices == null) {
            vertices = new Kept();
        }

        return vertices;
    }

    @Override
    public MeshData build() {
        return finish();
    }

    @Override
    public MeshData buildOrThrow() {
        KeptMesh mesh = finish();
        return mesh == null ? new KeptMesh(new Kept(), mode, format) : mesh;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        vertices().addVertex(x, y, z);
        return this;
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
            float normalX, float normalY, float normalZ) {
        vertices().addVertex(x, y, z, color, u, v, overlay, light, normalX, normalY, normalZ);
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        vertices().setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setColor(int argb) {
        vertices().setColor(argb);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        vertices().setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        vertices().setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setOverlay(int overlay) {
        vertices().setOverlay(overlay);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        vertices().setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setLight(int light) {
        vertices().setLight(light);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        vertices().setNormal(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        vertices().setLineWidth(width);
        return this;
    }
}
