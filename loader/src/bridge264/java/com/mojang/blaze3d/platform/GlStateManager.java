package com.mojang.blaze3d.platform;

import octo.game.client.OldState;

/**
 * The state mods set before drawing until 26.x, one call down from the render
 * system. It is kept as the render system's is, and read when something is
 * drawn with it.
 */
public class GlStateManager {
    public static final boolean ON_LINUX = false;
    public static final int TEXTURE_COUNT = 12;

    public static void _enableBlend() {
        OldState.enableBlend();
    }

    public static void _disableBlend() {
        OldState.disableBlend();
    }

    public static void _blendFunc(int source, int destination) {
        OldState.blendFunc(source, destination);
    }

    public static void _blendFuncSeparate(int source, int destination, int sourceAlpha, int destinationAlpha) {
        OldState.blendFuncSeparate(source, destination, sourceAlpha, destinationAlpha);
    }

    public static void _blendEquation(int mode) {
    }

    public static void _enableDepthTest() {
        OldState.enableDepthTest();
    }

    public static void _disableDepthTest() {
        OldState.disableDepthTest();
    }

    public static void _depthFunc(int function) {
        OldState.depthFunc(function);
    }

    public static void _depthMask(boolean write) {
        OldState.depthMask(write);
    }

    public static void _enableCull() {
        OldState.enableCull();
    }

    public static void _disableCull() {
        OldState.disableCull();
    }

    public static void _colorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        OldState.colorMask(red, green, blue, alpha);
    }

    public static void _activeTexture(int unit) {
    }

    public static void _bindTexture(int id) {
        OldState.bindTexture(id);
    }

    public static void _enableScissorTest() {
    }

    public static void _disableScissorTest() {
    }

    public static void _scissorBox(int x, int y, int width, int height) {
    }

    public static void _enablePolygonOffset() {
    }

    public static void _disablePolygonOffset() {
    }

    public static void _polygonOffset(float factor, float units) {
    }

    public static void _enableColorLogicOp() {
    }

    public static void _disableColorLogicOp() {
    }

    public static void _logicOp(int operation) {
    }

    public static void _glUseProgram(int program) {
    }

    public static void _glBindVertexArray(int array) {
    }

    public static void _glBindBuffer(int target, int buffer) {
    }

    public static void _glBindFramebuffer(int target, int buffer) {
    }

    public static void _texParameter(int target, int name, int value) {
    }

    public static void _texParameter(int target, int name, float value) {
    }

    public static void _pixelStore(int name, int value) {
    }

    public static void _viewport(int x, int y, int width, int height) {
    }

    public static void _clearColor(float red, float green, float blue, float alpha) {
    }

    public static void _clearDepth(double depth) {
    }

    public static void _clear(int mask, boolean check) {
    }

    public static int _getError() {
        return 0;
    }

    public enum SourceFactor {
        CONSTANT_ALPHA(32771),
        CONSTANT_COLOR(32769),
        DST_ALPHA(772),
        DST_COLOR(774),
        ONE(1),
        ONE_MINUS_CONSTANT_ALPHA(32772),
        ONE_MINUS_CONSTANT_COLOR(32770),
        ONE_MINUS_DST_ALPHA(773),
        ONE_MINUS_DST_COLOR(775),
        ONE_MINUS_SRC_ALPHA(771),
        ONE_MINUS_SRC_COLOR(769),
        SRC_ALPHA(770),
        SRC_ALPHA_SATURATE(776),
        SRC_COLOR(768),
        ZERO(0);

        public final int value;

        SourceFactor(int value) {
            this.value = value;
        }
    }

    public enum DestFactor {
        CONSTANT_ALPHA(32771),
        CONSTANT_COLOR(32769),
        DST_ALPHA(772),
        DST_COLOR(774),
        ONE(1),
        ONE_MINUS_CONSTANT_ALPHA(32772),
        ONE_MINUS_CONSTANT_COLOR(32770),
        ONE_MINUS_DST_ALPHA(773),
        ONE_MINUS_DST_COLOR(775),
        ONE_MINUS_SRC_ALPHA(771),
        ONE_MINUS_SRC_COLOR(769),
        SRC_ALPHA(770),
        SRC_COLOR(768),
        ZERO(0);

        public final int value;

        DestFactor(int value) {
            this.value = value;
        }
    }

    public enum LogicOp {
        AND(5377),
        AND_INVERTED(5380),
        AND_REVERSE(5378),
        CLEAR(5376),
        COPY(5379),
        COPY_INVERTED(5388),
        EQUIV(5385),
        INVERT(5386),
        NAND(5390),
        NOOP(5381),
        NOR(5384),
        OR(5383),
        OR_INVERTED(5389),
        OR_REVERSE(5387),
        SET(5391),
        XOR(5382);

        public final int value;

        LogicOp(int value) {
            this.value = value;
        }
    }
}
