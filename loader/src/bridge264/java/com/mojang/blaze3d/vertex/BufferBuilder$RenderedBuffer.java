package com.mojang.blaze3d.vertex;

import octo.game.client.KeptMesh;

import java.nio.ByteBuffer;

/** A finished mesh as it was until 1.21. */
public class BufferBuilder$RenderedBuffer {
    private final KeptMesh mesh;

    public BufferBuilder$RenderedBuffer(KeptMesh mesh) {
        this.mesh = mesh;
    }

    public KeptMesh octo$mesh() {
        return mesh;
    }

    public ByteBuffer vertexBuffer() {
        return ByteBuffer.allocateDirect(0);
    }

    public ByteBuffer indexBuffer() {
        return ByteBuffer.allocateDirect(0);
    }

    public BufferBuilder$DrawState drawState() {
        return new BufferBuilder$DrawState(mesh == null ? null : mesh.format(),
                mesh == null ? 0 : mesh.vertices().count(),
                mesh == null ? VertexFormat$Mode.QUADS : mesh.mode());
    }

    public boolean isEmpty() {
        return mesh == null;
    }

    public void release() {
    }
}
