package net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import octo.game.client.OldItemModel;
import octo.game.client.OldItems;
import octo.game.client.OldColors;
import octo.game.client.OldModelCalls;
import studios.milkdromeda.octo.bridge.client.LegacyModels;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;

import java.util.List;

/**
 * The item renderer mods drew items with until 26.x. An item is resolved into
 * what is shown of it now and submitted with the rest of the frame; one a mod
 * draws itself, or with a model of its own, is drawn the way it was then.
 */
public class ItemRenderer {
    private static final ItemRenderer INSTANCE = new ItemRenderer();
    private static BlockEntityWithoutLevelRenderer itself;

    public float blitOffset;

    public static ItemRenderer octo$instance() {
        return INSTANCE;
    }

    /** The game's own renderer of items no model could show. */
    public BlockEntityWithoutLevelRenderer getBlockEntityRenderer() {
        if (itself == null) {
            Minecraft minecraft = Minecraft.getInstance();
            itself = new BlockEntityWithoutLevelRenderer(minecraft.getBlockEntityRenderDispatcher(),
                    minecraft.getEntityModels());
        }

        return itself;
    }

    public void renderStatic(ItemStack stack, ItemDisplayContext context, int light, int overlay, PoseStack pose,
            MultiBufferSource buffers, Level level, int seed) {
        draw(null, stack, context, pose, level, light, overlay, seed);
    }

    public void renderStatic(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left,
            PoseStack pose, MultiBufferSource buffers, Level level, int light, int overlay, int seed) {
        draw(entity, stack, context, pose, level, light, overlay, seed);
    }

    /** As the game draws it whatever a mod would, for a mod's renderer that leaves an item to the game's. */
    public static void octo$plain(ItemStack stack, ItemDisplayContext context, PoseStack pose, int light,
            int overlay) {
        OldItems.octo$plainly(() -> draw(null, stack, context, pose, null, light, overlay, 0));
    }

    private static void draw(LivingEntity holder, ItemStack stack, ItemDisplayContext context, PoseStack pose,
            Level level, int light, int overlay, int seed) {
        if (stack == null || stack.isEmpty() || pose == null
                || !(LegacyRenderers.collector() instanceof SubmitNodeCollector nodes)) {
            return;
        }

        ItemStackRenderState state = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(state, stack, context, level, holder, seed);
        state.submit(pose, nodes, light, overlay, 0);
    }

    public BlockStateModel getModel(ItemStack stack, Level level, LivingEntity holder, int seed) {
        return OldItems.model(stack, level, holder, seed);
    }

    /** Draws an item with the model it is given, which is the item's own unless a mod changed it. */
    public void render(ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, BlockStateModel model) {
        if (stack.isEmpty()) {
            return;
        }

        if (model == null || model instanceof OldItemModel || OldModelCalls.isCustomRenderer(model)) {
            LivingEntity holder = model instanceof OldItemModel item ? item.octo$holder() : null;
            draw(holder, stack, context, pose, holder == null ? Minecraft.getInstance().level : holder.level(), light,
                    overlay, 0);
            return;
        }

        pose.pushPose();
        BlockStateModel shown = OldModelCalls.applyTransform(model, context, pose, left);
        pose.translate(-0.5F, -0.5F, -0.5F);

        for (BlockStateModel pass : OldModelCalls.getRenderPasses(shown, stack, true)) {
            for (RenderType type : OldModelCalls.getRenderTypes(pass, stack, true)) {
                renderModelLists(pass, stack, light, overlay, pose,
                        getFoilBufferDirect(buffers, type, true, stack.hasFoil()));
            }
        }

        pose.popPose();
    }

    public void renderModelLists(BlockStateModel model, ItemStack stack, int light, int overlay, PoseStack pose,
            VertexConsumer buffer) {
        RandomSource random = RandomSource.create();

        for (Direction side : Direction.values()) {
            random.setSeed(42L);
            renderQuadList(pose, buffer, OldModelCalls.getQuads(model, null, side, random), stack, light, overlay);
        }

        random.setSeed(42L);
        renderQuadList(pose, buffer, OldModelCalls.getQuads(model, null, null, random), stack, light, overlay);
    }

    public void renderQuadList(PoseStack pose, VertexConsumer buffer, List<BakedQuad> quads, ItemStack stack, int light,
            int overlay) {
        PoseStack.Pose at = pose.last();

        for (BakedQuad quad : quads) {
            int tint = quad.materialInfo().tintIndex();
            int color = tint < 0 || stack.isEmpty() ? -1 : OldColors.of(stack, tint);
            LegacyModels.putBulkData(buffer, at, quad, ARGB.red(color) / 255F, ARGB.green(color) / 255F,
                    ARGB.blue(color) / 255F, ARGB.alpha(color) / 255F, light, overlay);
        }
    }

    // The glint over an enchanted item is part of what the item is drawn with
    // now, and not a second thing drawn on top of anything.

    public static VertexConsumer getFoilBuffer(MultiBufferSource buffers, RenderType type, boolean item,
            boolean foil) {
        return buffers.getBuffer(type);
    }

    public static VertexConsumer getFoilBufferDirect(MultiBufferSource buffers, RenderType type, boolean item,
            boolean foil) {
        return buffers.getBuffer(type);
    }

    public static VertexConsumer getArmorFoilBuffer(MultiBufferSource buffers, RenderType type, boolean foil) {
        return buffers.getBuffer(type);
    }

    public static VertexConsumer getArmorFoilBuffer(MultiBufferSource buffers, RenderType type, boolean item,
            boolean foil) {
        return buffers.getBuffer(type);
    }

    public static VertexConsumer getCompassFoilBuffer(MultiBufferSource buffers, RenderType type,
            PoseStack.Pose pose) {
        return buffers.getBuffer(type);
    }
}
