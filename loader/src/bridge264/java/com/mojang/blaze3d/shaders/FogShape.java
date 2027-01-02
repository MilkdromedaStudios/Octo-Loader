package com.mojang.blaze3d.shaders;

/**
 * How far fog was measured, until the game measured both ways at once. NeoForge's
 * and Forge's API hands it about, so what implements that API needs it there.
 */
public enum FogShape {
    SPHERE(0),
    CYLINDER(1);

    private final int index;

    FogShape(int index) {
        this.index = index;
    }

    public int getIndex() {
        return index;
    }
}
