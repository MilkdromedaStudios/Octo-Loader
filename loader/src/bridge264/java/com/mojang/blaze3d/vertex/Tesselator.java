package com.mojang.blaze3d.vertex;

import octo.game.client.KeptBuilder;

/**
 * The tesselator mods drew their own shapes with until 26.x. Its buffer keeps
 * the vertices, and what is drawn of them goes into the frame being collected
 * ({@code octo.game.client.OldDrawing}).
 */
public class Tesselator {
    private static Tesselator instance;

    private final KeptBuilder builder = new KeptBuilder();

    public Tesselator(int capacity) {
    }

    public Tesselator() {
    }

    public static void init() {
        getInstance();
    }

    public static Tesselator getInstance() {
        if (instance == null) {
            instance = new Tesselator();
        }

        return instance;
    }

    /** One buffer for every shape, until 1.21. */
    public BufferBuilder getBuilder() {
        return builder;
    }

    public void end() {
        BufferUploader.drawWithShader(builder.finish());
    }

    /** And one for each, after. */
    public BufferBuilder begin(VertexFormat$Mode mode, VertexFormat format) {
        return new KeptBuilder().begin(mode, format);
    }

    public void clear() {
    }
}
