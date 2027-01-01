package net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/** A texture that mods make and fill, and the game draws with as it does with its own. */
public abstract class AbstractTexture implements AutoCloseable, TextureHandle {
    protected GpuTexture texture;
    protected GpuTextureView textureView;
    protected GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT,
            FilterMode.NEAREST, FilterMode.LINEAR, false);

    public GpuTexture getTexture() {
        if (texture == null) {
            throw new IllegalStateException("The texture has not been made yet");
        }

        return texture;
    }

    public GpuTextureView getTextureView() {
        if (textureView == null) {
            throw new IllegalStateException("The texture has not been made yet");
        }

        return textureView;
    }

    public GpuSampler getSampler() {
        return sampler;
    }

    @Override
    public GpuTextureView textureView() {
        return getTextureView();
    }

    @Override
    public GpuSampler sampler() {
        return getSampler();
    }

    protected void releaseTextures() {
        if (textureView != null) {
            textureView.close();
            textureView = null;
        }

        if (texture != null) {
            texture.close();
            texture = null;
        }
    }

    @Override
    public void close() {
        releaseTextures();
    }
}
