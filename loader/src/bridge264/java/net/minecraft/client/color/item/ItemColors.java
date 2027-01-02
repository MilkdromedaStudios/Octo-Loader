package net.minecraft.client.color.item;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import octo.game.client.OldColors;

/** The items' tints, which mods added theirs to. */
public class ItemColors {
    public int getColor(ItemStack stack, int tint) {
        return OldColors.of(stack, tint);
    }

    public void register(ItemColor color, ItemLike... items) {
        OldColors.add(color, items);
    }
}
