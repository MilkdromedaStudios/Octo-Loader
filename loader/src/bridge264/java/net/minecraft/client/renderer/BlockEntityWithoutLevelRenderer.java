package net.minecraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * What drew items no model could show until 26.x, and what mods extend to draw
 * their own. The game's own such items are drawn as the game draws them now.
 */
public class BlockEntityWithoutLevelRenderer implements ResourceManagerReloadListener {
    public final BlockEntityRenderDispatcher blockEntityRenderDispatcher;
    public final EntityModelSet entityModelSet;

    public BlockEntityWithoutLevelRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet models) {
        this.blockEntityRenderDispatcher = dispatcher;
        this.entityModelSet = models;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
    }

    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        // Where the model stands already, and the game's own steps back half a block first.
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        ItemRenderer.octo$plain(stack, ItemDisplayContext.NONE, pose, light, overlay);
        pose.popPose();
    }
}
