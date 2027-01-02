package net.minecraft.client.gui.screens.inventory;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * The inventory screen that shows the player's effects beside it, as mods'
 * own extended it until 1.21.2 made drawing them a part of its own.
 */
public abstract class EffectRenderingInventoryScreen<T extends AbstractContainerMenu>
        extends AbstractContainerScreen<T> {
    private final EffectsInInventory effects = new EffectsInInventory(this);

    public EffectRenderingInventoryScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        if (canSeeEffects()) {
            effects.extractRenderState(graphics, mouseX, mouseY);
        }
    }

    public boolean canSeeEffects() {
        return effects.canSeeEffects();
    }
}
