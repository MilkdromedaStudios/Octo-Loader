package net.minecraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import octo.game.Hidden;

/**
 * What showed a player's own hands until 26.x. What it held is kept with the
 * player now, and read from there; what it drew for others is an item like any.
 */
public class ItemInHandRenderer {
    private static final ItemInHandRenderer INSTANCE = new ItemInHandRenderer();

    public ItemStack mainHandItem = ItemStack.EMPTY;
    public ItemStack offHandItem = ItemStack.EMPTY;
    public float mainHandHeight;
    public float oMainHandHeight;
    public float offHandHeight;
    public float oOffHandHeight;

    /** The one there is, holding what the player does now. */
    public static ItemInHandRenderer octo$instance() {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft != null && minecraft.player != null) {
            FirstPersonHandsAndItems now = minecraft.player.firstPersonHandsAndItems();
            Class<?> type = FirstPersonHandsAndItems.class;
            INSTANCE.mainHandItem = Hidden.read(type, "mainHandItem", now);
            INSTANCE.offHandItem = Hidden.read(type, "offHandItem", now);
            INSTANCE.mainHandHeight = Hidden.<Float>read(type, "mainHandHeight", now);
            INSTANCE.oMainHandHeight = Hidden.<Float>read(type, "oMainHandHeight", now);
            INSTANCE.offHandHeight = Hidden.<Float>read(type, "offHandHeight", now);
            INSTANCE.oOffHandHeight = Hidden.<Float>read(type, "oOffHandHeight", now);
        }

        return INSTANCE;
    }

    public void renderItem(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left,
            PoseStack pose, MultiBufferSource buffers, int light) {
        if (!stack.isEmpty()) {
            ItemRenderer.octo$instance().renderStatic(entity, stack, context, left, pose, buffers, entity.level(),
                    light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                    entity.getId() + context.ordinal());
        }
    }

    public void itemUsed(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.firstPersonHandsAndItems().itemUsed(hand);
        }
    }

    public void tick() {
    }
}
