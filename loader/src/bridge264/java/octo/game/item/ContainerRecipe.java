package octo.game.item;

import net.minecraft.world.Container;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.Level;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's recipe from before 1.21, which was asked about the slots themselves. */
@Overridden("net/minecraft/world/item/crafting/Recipe")
public interface ContainerRecipe {
    boolean matches(Container container, Level level);

    static boolean matches(ContainerRecipe recipe, RecipeInput input, Level level) {
        Container container = Inputs.container(input);

        try {
            return container != null && recipe.matches(container, level);
        } catch (ClassCastException e) {
            // A recipe for a machine of the mod's own, which this is not.
            return false;
        }
    }
}
