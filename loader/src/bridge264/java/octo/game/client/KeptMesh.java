package octo.game.client;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

import java.nio.ByteBuffer;

/** A finished mesh that is its vertices still, and becomes the game's when it is drawn. */
public final class KeptMesh extends MeshData {
    private final Kept vertices;
    private final VertexFormat$Mode mode;
    private final VertexFormat format;

    public KeptMesh(Kept vertices, VertexFormat$Mode mode, VertexFormat format) {
        super(null, new DrawState(vertices.count(), mode.indexCount(vertices.count()), topology(mode),
                IndexType.SHORT));
        this.vertices = vertices;
        this.mode = mode;
        this.format = format;
    }

    static PrimitiveTopology topology(VertexFormat$Mode mode) {
        return switch (mode) {
            case LINES, LINE_STRIP -> PrimitiveTopology.LINES;
            case DEBUG_LINES -> PrimitiveTopology.DEBUG_LINES;
            case DEBUG_LINE_STRIP -> PrimitiveTopology.DEBUG_LINE_STRIP;
            case TRIANGLES -> PrimitiveTopology.TRIANGLES;
            case TRIANGLE_STRIP -> PrimitiveTopology.TRIANGLE_STRIP;
            case TRIANGLE_FAN -> PrimitiveTopology.TRIANGLE_FAN;
            case QUADS -> PrimitiveTopology.QUADS;
        };
    }

    public Kept vertices() {
        return vertices;
    }

    public VertexFormat$Mode mode() {
        return mode;
    }

    public VertexFormat format() {
        return format;
    }

    @Override
    public ByteBuffer vertexBuffer() {
        return ByteBuffer.allocateDirect(0);
    }

    @Override
    public ByteBuffer indexBuffer() {
        return null;
    }

    @Override
    public void close() {
    }
}
