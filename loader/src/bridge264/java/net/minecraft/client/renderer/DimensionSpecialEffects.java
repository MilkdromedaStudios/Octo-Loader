package net.minecraft.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How a dimension's sky looked until 26.x, in code a mod could put its own in
 * the place of. What the game does now is said by a dimension's files, and
 * the three there were answer as they did then.
 */
public abstract class DimensionSpecialEffects {
    private final float cloudLevel;
    private final boolean hasGround;
    private final SkyType skyType;
    private final boolean forceBrightLightmap;
    private final boolean constantAmbientLight;

    protected DimensionSpecialEffects(float cloudLevel, boolean hasGround, SkyType skyType,
            boolean forceBrightLightmap, boolean constantAmbientLight) {
        this.cloudLevel = cloudLevel;
        this.hasGround = hasGround;
        this.skyType = skyType;
        this.forceBrightLightmap = forceBrightLightmap;
        this.constantAmbientLight = constantAmbientLight;
    }

    public float[] getSunriseColor(float timeOfDay, float partialTick) {
        float height = Mth.cos(timeOfDay * (float) (Math.PI * 2));

        if (height < -0.4F || height > 0.4F) {
            return null;
        }

        float along = height / 0.4F * 0.5F + 0.5F;
        float strength = 1.0F - (1.0F - Mth.sin(along * (float) Math.PI)) * 0.99F;
        return new float[] { along * 0.3F + 0.7F, along * along * 0.7F + 0.2F, 0.2F, strength * strength };
    }

    public float getCloudHeight() {
        return cloudLevel;
    }

    public boolean hasGround() {
        return hasGround;
    }

    public abstract Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness);

    public abstract boolean isFoggyAt(int x, int z);

    public SkyType skyType() {
        return skyType;
    }

    public boolean forceBrightLightmap() {
        return forceBrightLightmap;
    }

    public boolean constantAmbientLight() {
        return constantAmbientLight;
    }

    public enum SkyType {
        NONE, NORMAL, END
    }

    public static class OverworldEffects extends DimensionSpecialEffects {
        public static final int CLOUD_LEVEL = 192;

        public OverworldEffects() {
            super(192.0F, true, SkyType.NORMAL, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color.multiply(brightness * 0.94F + 0.06F, brightness * 0.94F + 0.06F, brightness * 0.91F + 0.09F);
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return false;
        }
    }

    public static class NetherEffects extends DimensionSpecialEffects {
        public NetherEffects() {
            super(Float.NaN, true, SkyType.NONE, false, true);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color;
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return true;
        }
    }

    public static class EndEffects extends DimensionSpecialEffects {
        public EndEffects() {
            super(Float.NaN, false, SkyType.END, true, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color.scale(0.15F);
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return false;
        }

        @Override
        public float[] getSunriseColor(float timeOfDay, float partialTick) {
            return null;
        }
    }
}
