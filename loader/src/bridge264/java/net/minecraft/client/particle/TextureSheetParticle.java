package net.minecraft.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import octo.game.client.OldParticles;
import org.joml.Quaternionf;

/**
 * The particle with a picture mods extended until 1.21.9, when every quad
 * became one. It was made without its picture and given it after, said how
 * bright it was under another name, and which sheet it was drawn from with its
 * render type.
 */
public abstract class TextureSheetParticle extends SingleQuadParticle {
    protected TextureSheetParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z, null);
    }

    protected TextureSheetParticle(ClientLevel level, double x, double y, double z, double xa, double ya, double za) {
        super(level, x, y, z, xa, ya, za, null);
    }

    @Override
    protected void setSprite(TextureAtlasSprite sprite) {
        super.setSprite(sprite);
    }

    public void pickSprite(SpriteSet sprites) {
        setSprite(sprites.get(random));
    }

    @Override
    protected Layer getLayer() {
        if (sprite == null) {
            sprite = OldParticles.missing();
        }

        return OldParticles.layer(this, sprite);
    }

    protected int getLightColor(float partial) {
        return super.getLightCoords(partial);
    }

    @Override
    public int getLightCoords(float partial) {
        return getLightColor(partial);
    }

    public void render(VertexConsumer out, Camera camera, float partial) {
        OldParticles.quad(this, out, camera, partial);
    }

    protected void renderRotatedQuad(VertexConsumer out, Camera camera, Quaternionf rotation, float partial) {
        extractRotatedQuad(OldParticles.into(out), camera, rotation, partial);
    }

    protected void renderRotatedQuad(VertexConsumer out, Quaternionf rotation, float x, float y, float z,
            float partial) {
        extractRotatedQuad(OldParticles.into(out), rotation, x, y, z, partial);
    }
}
