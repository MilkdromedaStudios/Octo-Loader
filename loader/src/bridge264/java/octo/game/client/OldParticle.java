package octo.game.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;

/**
 * What a mod's particle that is no quad extends: every particle had a colour
 * and a turn of its own, and one drew itself.
 */
@InPlaceOf("net/minecraft/client/particle/Particle")
public abstract class OldParticle extends Particle {
    protected float rCol = 1;
    protected float gCol = 1;
    protected float bCol = 1;
    protected float alpha = 1;
    protected float roll;
    protected float oRoll;

    protected OldParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    public OldParticle(ClientLevel level, double x, double y, double z, double xa, double ya, double za) {
        super(level, x, y, z, xa, ya, za);
    }

    public void setColor(float red, float green, float blue) {
        rCol = red;
        gCol = green;
        bCol = blue;
    }

    protected void setAlpha(float alpha) {
        this.alpha = alpha;
    }

    @Override
    public ParticleRenderType getGroup() {
        ParticleRenderType group = OldParticles.group(this);
        return group == null ? OldParticles.OWN : group;
    }
}
