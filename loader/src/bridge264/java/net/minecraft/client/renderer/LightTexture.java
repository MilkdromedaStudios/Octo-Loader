package net.minecraft.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType;
import octo.game.client.OldState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * How light the world is for each amount of block and sky light, which until
 * 26.x was a texture made here. The game's is made on the graphics card, so
 * this works the same colours out for the mods that read them.
 */
public class LightTexture implements AutoCloseable {
    public static final int FULL_BRIGHT = 15728880;
    public static final int FULL_SKY = 15728640;
    public static final int FULL_BLOCK = 240;
    private static LightTexture current;

    private final DynamicTexture lightTexture = new DynamicTexture(() -> "octo light", 16, 16, false);
    private final NativeImage lightPixels = lightTexture.getPixels();
    private long made = -1;

    public LightTexture(GameRenderer renderer, Minecraft minecraft) {
    }

    /** The one for the world as it is now. */
    public static LightTexture octo$current() {
        Minecraft minecraft = Minecraft.getInstance();

        if (current == null) {
            current = new LightTexture(minecraft.gameRenderer, minecraft);
        }

        ClientLevel level = minecraft.level;

        if (level != null && level.getGameTime() != current.made) {
            current.made = level.getGameTime();
            current.make(minecraft.gameRenderer.gameRenderState().lightmapRenderState);
        }

        return current;
    }

    private void make(LightmapRenderState light) {
        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                lightPixels.setPixel(block, sky, color(light, block / 15F, sky / 15F));
            }
        }

        lightTexture.upload();
    }

    private static float curved(float level) {
        return level / (4 - 3 * level);
    }

    /** As the game's own shader does it. */
    private static int color(LightmapRenderState light, float block, float sky) {
        Vector3f color = new Vector3f(light.ambientColor)
                .max(new Vector3f(light.nightVisionColor).mul(light.nightVisionEffectIntensity));
        color.add(new Vector3f(light.skyLightColor).mul(curved(sky) * light.skyFactor));
        float whiter = 0.9F * (2 * block - 1) * (2 * block - 1);
        Vector3fc tint = light.blockLightTint;
        color.add(new Vector3f(Mth.lerp(whiter, tint.x(), 1), Mth.lerp(whiter, tint.y(), 1),
                Mth.lerp(whiter, tint.z(), 1)).mul(curved(block) * light.blockFactor));
        color.lerp(new Vector3f(color).mul(0.7F, 0.6F, 0.6F), light.bossOverlayWorldDarkening);
        color.sub(light.darknessEffectScale, light.darknessEffectScale, light.darknessEffectScale);
        color.max(new Vector3f()).min(new Vector3f(1, 1, 1));
        float most = Math.max(color.x, Math.max(color.y, color.z));

        if (most > 0) {
            float left = 1 - most;
            color.lerp(new Vector3f(color).mul((1 - left * left * left * left) / most), light.brightness);
        }

        return ARGB.colorFromFloat(1, Math.clamp(color.x, 0F, 1F), Math.clamp(color.y, 0F, 1F), Math.clamp(color.z, 0F, 1F));
    }

    public void tick() {
    }

    public void updateLightTexture(float partialTick) {
    }

    public void turnOnLightLayer() {
        OldState.lightmap(true);
    }

    public void turnOffLightLayer() {
        OldState.lightmap(false);
    }

    public static float getBrightness(DimensionType dimension, int level) {
        return Lightmap.getBrightness(dimension, level);
    }

    public static int pack(int block, int sky) {
        return LightCoordsUtil.pack(block, sky);
    }

    public static int block(int packed) {
        return LightCoordsUtil.block(packed);
    }

    public static int sky(int packed) {
        return LightCoordsUtil.sky(packed);
    }

    @Override
    public void close() {
        lightTexture.close();
    }
}
