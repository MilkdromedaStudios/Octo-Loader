package com.mojang.blaze3d.vertex;

/** What a finished mesh said of itself until 1.21. */
public record BufferBuilder$DrawState(VertexFormat format, int vertexCount, VertexFormat$Mode mode) {
    public int indexCount() {
        return mode.indexCount(vertexCount);
    }

    public boolean indexOnly() {
        return false;
    }

    public boolean sequentialIndex() {
        return true;
    }
}
