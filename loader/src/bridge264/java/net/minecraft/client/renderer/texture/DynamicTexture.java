package net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;

import java.util.function.Supplier;

/** A texture drawn from an image in memory, again whenever the image is changed. */
public class DynamicTexture extends AbstractTexture {
    private NativeImage pixels;

    public DynamicTexture(Supplier<String> label, NativeImage image) {
        this.pixels = image;
        make(label);
    }

    public DynamicTexture(NativeImage image) {
        this(() -> "dynamic", image);
    }

    public DynamicTexture(String label, int width, int height, boolean cleared) {
        this(() -> label, width, height, cleared);
    }

    public DynamicTexture(Supplier<String> label, int width, int height, boolean cleared) {
        this(label, new NativeImage(width, height, cleared));
    }

    private void make(Supplier<String> label) {
        TextureResources made = TextureResources.from2dImage(label, pixels);
        this.texture = made.texture();
        this.textureView = made.textureView();
        this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
    }

    public void upload() {
        if (texture != null && pixels != null) {
            pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
        }
    }

    public NativeImage getPixels() {
        return pixels;
    }

    public void setPixels(NativeImage image) {
        if (pixels != null) {
            pixels.close();
        }

        this.pixels = image;
    }

    @Override
    public void close() {
        if (pixels != null) {
            pixels.close();
            pixels = null;
        }

        super.close();
    }
}
