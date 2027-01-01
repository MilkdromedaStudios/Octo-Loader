package net.minecraft.client.renderer.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;

/** A texture read from the resource packs again whenever they are. */
public abstract class ReloadableTexture extends AbstractTexture {
    private final Identifier resourceId;

    public ReloadableTexture(Identifier resourceId) {
        this.resourceId = resourceId;
    }

    public Identifier resourceId() {
        return resourceId;
    }

    public abstract TextureContents loadContents(ResourceManager resources) throws IOException;

    public void apply(TextureContents contents) {
        setSampler(contents);
        doLoad(contents.image());
    }

    protected void setSampler(TextureContents contents) {
        AddressMode edges = contents.clamp() ? AddressMode.CLAMP_TO_EDGE : AddressMode.REPEAT;
        FilterMode filter = contents.blur() ? FilterMode.LINEAR : FilterMode.NEAREST;
        this.sampler = RenderSystem.getSamplerCache().getSampler(edges, edges, filter, filter, false);
    }

    protected void doLoad(NativeImage image) {
        close();
        TextureResources made = TextureResources.from2dImage(resourceId::toString, image, sampler);
        this.texture = made.texture();
        this.textureView = made.textureView();
    }
}
