package octo.game.item;

import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** What a mod's recipe from before 1.21 leaves in the slots. */
@Overridden("net/minecraft/world/item/crafting/CraftingRecipe")
public interface ContainerRemains {
    NonNullList<ItemStack> getRemainingItems(Container container);

    static NonNullList<ItemStack> getRemainingItems(ContainerRemains recipe, CraftingInput input) {
        return recipe.getRemainingItems(Inputs.container(input));
    }
}
