package octo.game.item;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import octo.game.data.Access;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** What a mod's recipe from before 1.20.5 makes of the slots it was given. */
@Overridden("net/minecraft/world/item/crafting/Recipe")
public interface ContainerAssembly {
    ItemStack assemble(Container container, RegistryAccess registries);

    static ItemStack assemble(ContainerAssembly recipe, RecipeInput input) {
        Container container = Inputs.container(input);
        return container == null ? ItemStack.EMPTY : recipe.assemble(container, Access.registries());
    }
}
