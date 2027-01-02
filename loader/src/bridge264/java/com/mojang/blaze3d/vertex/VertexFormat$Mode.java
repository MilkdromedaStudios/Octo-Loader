package com.mojang.blaze3d.vertex;

/** How vertices make shapes, as the game named it until 26.x. */
public enum VertexFormat$Mode {
    LINES(4, 2, 2, false),
    LINE_STRIP(5, 2, 1, true),
    DEBUG_LINES(1, 2, 2, false),
    DEBUG_LINE_STRIP(3, 2, 1, true),
    TRIANGLES(4, 3, 3, false),
    TRIANGLE_STRIP(5, 3, 1, true),
    TRIANGLE_FAN(6, 3, 1, true),
    QUADS(4, 4, 4, false);

    public final int asGLMode;
    public final int primitiveLength;
    public final int primitiveStride;
    public final boolean connectedPrimitives;

    VertexFormat$Mode(int gl, int length, int stride, boolean connected) {
        this.asGLMode = gl;
        this.primitiveLength = length;
        this.primitiveStride = stride;
        this.connectedPrimitives = connected;
    }

    public int indexCount(int vertices) {
        return switch (this) {
            case LINES, QUADS -> vertices / 4 * 6;
            default -> vertices;
        };
    }
}
