package com.mojang.blaze3d.vertex;

import octo.game.client.KeptMesh;
import octo.game.client.OldDrawing;

/** Draws what a mod built with the state it set for it. */
public class BufferUploader {
    public static void reset() {
    }

    public static void invalidate() {
    }

    public static void drawWithShader(MeshData mesh) {
        draw(mesh);
    }

    public static void draw(MeshData mesh) {
        if (mesh instanceof KeptMesh kept) {
            OldDrawing.draw(kept, null);
        } else if (mesh != null) {
            mesh.close();
        }
    }

    public static void drawWithShader(BufferBuilder$RenderedBuffer mesh) {
        draw(mesh);
    }

    public static void draw(BufferBuilder$RenderedBuffer mesh) {
        if (mesh != null) {
            draw(mesh.octo$mesh());
        }
    }
}
