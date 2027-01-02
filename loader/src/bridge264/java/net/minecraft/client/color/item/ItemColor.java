package net.minecraft.client.color.item;

import net.minecraft.world.item.ItemStack;

/** What a mod tinted an item with, until items' models said it themselves; {@code octo.game.client.OldColors}. */
public interface ItemColor {
    int getColor(ItemStack stack, int tint);
}
