package octo.game.item;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.util.List;
import java.util.Objects;

/** What a mod's recipe is made from, which the game asks for as where each of it goes. */
@Overridden("net/minecraft/world/item/crafting/Recipe")
public interface OldIngredients {
    NonNullList<Ingredient> getIngredients();

    static PlacementInfo placementInfo(OldIngredients recipe) {
        List<Ingredient> ingredients = recipe.getIngredients();

        if (ingredients == null || ingredients.isEmpty()) {
            return PlacementInfo.NOT_PLACEABLE;
        }

        return PlacementInfo.create(ingredients.stream().filter(Objects::nonNull).toList());
    }
}
