package com.mojang.blaze3d.vertex;

import com.mojang.renderpearl.backend.opengl.GlProgram;
import octo.game.client.KeptMesh;
import octo.game.client.OldDrawing;
import org.joml.Matrix4f;

/**
 * A mesh kept to be drawn every frame, which mods uploaded to the graphics
 * card themselves until 26.x. Its vertices go into each frame it is drawn in.
 */
public class VertexBuffer implements AutoCloseable {
    private static VertexBuffer bound;

    private KeptMesh mesh;
    private boolean closed;

    public VertexBuffer(Usage usage) {
    }

    public VertexBuffer() {
    }

    public void upload(MeshData data) {
        if (!closed && data instanceof KeptMesh kept) {
            mesh = kept;
        } else if (data != null) {
            data.close();
        }
    }

    public void upload(BufferBuilder$RenderedBuffer data) {
        if (!closed && data != null) {
            mesh = data.octo$mesh();
        }
    }

    public void bind() {
        bound = this;
    }

    public static void unbind() {
        bound = null;
    }

    public void draw() {
        if (mesh != null) {
            OldDrawing.draw(mesh, null);
        }
    }

    public void drawWithShader(Matrix4f at, Matrix4f projection, GlProgram shader) {
        if (mesh != null) {
            OldDrawing.draw(mesh, at);
        }
    }

    public VertexFormat getFormat() {
        return mesh == null ? null : mesh.format();
    }

    public boolean isInvalid() {
        return closed;
    }

    @Override
    public void close() {
        closed = true;
        mesh = null;

        if (bound == this) {
            bound = null;
        }
    }

    public enum Usage {
        STATIC, DYNAMIC
    }
}
