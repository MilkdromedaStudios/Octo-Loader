package octo.game.client;

import java.lang.invoke.MethodType;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import octo.game.Hidden;
import octo.game.util.Above;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** What is drawn over an entity, by layers from before 1.21.2. */
@SuppressWarnings({ "unchecked", "rawtypes" })
public final class OldLayers {
    private static final String LAYER = "net/minecraft/client/renderer/entity/layers/RenderLayer.";

    private OldLayers() {
    }

    @Overridden("net/minecraft/client/renderer/entity/layers/RenderLayer")
    public interface Layer {
        void submit(PoseStack pose, MultiBufferSource buffers, int light, Entity entity, float walked, float walking,
                float partialTick, float age, float headYaw, float headPitch);

        static void submit(Layer layer, PoseStack pose, SubmitNodeCollector collector, int light,
                EntityRenderState state, float headYaw, float headPitch) {
            Entity entity = OldRenderers.entity(state);

            if (entity == null) {
                return;
            }

            float walked = state instanceof LivingEntityRenderState living ? living.walkAnimationPos : 0;
            float walking = state instanceof LivingEntityRenderState living ? Math.min(1, living.walkAnimationSpeed)
                    : 0;
            OldRenderers.draw(layer, state, pose, collector, OldRenderers.camera(), 1, buffers -> layer.submit(pose,
                    buffers, light, entity, walked, walking, LegacyRenderers.partialTick(state), state.ageInTicks,
                    headYaw, headPitch));
        }
    }

    @Instead(value = { LAYER + "submit", LAYER + "render" }, kind = Instead.Kind.SUPER)
    public static void drawAbove(RenderLayer layer, PoseStack pose, MultiBufferSource buffers, int light,
            Entity entity, float walked, float walking, float partialTick, float age, float headYaw,
            float headPitch) {
        SubmitNodeCollector collector = OldRenderers.collector();
        EntityRenderState state = state(layer, entity);

        if (collector != null && state != null) {
            Above.call(layer, "submit", MethodType.methodType(void.class, PoseStack.class, SubmitNodeCollector.class,
                    int.class, EntityRenderState.class, float.class, float.class), pose, collector, light, state,
                    headYaw, headPitch);
        }
    }

    @Instead({ LAYER + "submit", LAYER + "render" })
    public static void draw(RenderLayer layer, PoseStack pose, MultiBufferSource buffers, int light, Entity entity,
            float walked, float walking, float partialTick, float age, float headYaw, float headPitch) {
        if (layer instanceof Layer old) {
            old.submit(pose, buffers, light, entity, walked, walking, partialTick, age, headYaw, headPitch);
            return;
        }

        SubmitNodeCollector collector = OldRenderers.collector();
        EntityRenderState state = state(layer, entity);

        if (collector != null && state != null) {
            layer.submit(pose, collector, light, state, headYaw, headPitch);
        }
    }

    private static EntityRenderState state(RenderLayer layer, Entity entity) {
        LegacyRenderers.Scene scene = LegacyRenderers.scene();
        return scene != null && scene.state() instanceof EntityRenderState state
                && OldRenderers.entity(state) == entity
                ? OldRenderers.as(OldRenderers.taken(layer.getClass(), "submit", 6, 3), state) : null;
    }

    @Instead(LAYER + "getTextureLocation")
    public static Identifier texture(RenderLayer layer, Entity entity) {
        Object renderer = Hidden.read(RenderLayer.class, "renderer", layer);
        return renderer instanceof LivingEntityRenderer living ? OldRenderers.texture(living, entity)
                : Identifier.withDefaultNamespace("missingno");
    }

    // ----------------------------------------------------- the same model over again

    @Instead(LAYER + "renderColoredCutoutModel")
    public static void again(EntityModel model, Identifier texture, PoseStack pose, MultiBufferSource buffers,
            int light, LivingEntity entity, int color) {
        model.renderToBuffer(pose, buffer(buffers, texture), light, OldRenderers.overlay(entity, 0), color);
    }

    @Instead(LAYER + "renderColoredCutoutModel")
    public static void again(EntityModel model, Identifier texture, PoseStack pose, MultiBufferSource buffers,
            int light, LivingEntity entity, float red, float green, float blue) {
        again(model, texture, pose, buffers, light, entity, ARGB.colorFromFloat(1, red, green, blue));
    }

    @Instead(LAYER + "coloredCutoutModelCopyLayerRender")
    public static void over(EntityModel body, EntityModel model, Identifier texture, PoseStack pose,
            MultiBufferSource buffers, int light, LivingEntity entity, float walked, float walking, float age,
            float headYaw, float headPitch, float partialTick, int color) {
        if (!entity.isInvisible()) {
            OldModels.copy(body, model);
            OldModels.prepare(model, entity, walked, walking, partialTick);
            OldModels.pose(model, entity, walked, walking, age, headYaw, headPitch);
            again(model, texture, pose, buffers, light, entity, color);
        }
    }

    @Instead(LAYER + "coloredCutoutModelCopyLayerRender")
    public static void over(EntityModel body, EntityModel model, Identifier texture, PoseStack pose,
            MultiBufferSource buffers, int light, LivingEntity entity, float walked, float walking, float age,
            float headYaw, float headPitch, float partialTick, float red, float green, float blue) {
        over(body, model, texture, pose, buffers, light, entity, walked, walking, age, headYaw, headPitch,
                partialTick, ARGB.colorFromFloat(1, red, green, blue));
    }

    /** {@code buffers.getBuffer(...)}, by name: what it is while this is built has none. */
    static VertexConsumer buffer(MultiBufferSource buffers, Identifier texture) {
        try {
            return (VertexConsumer) MultiBufferSource.class.getMethod("getBuffer",
                    net.minecraft.client.renderer.rendertype.RenderType.class)
                    .invoke(buffers, RenderTypes.entityCutout(texture));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
