package octo.game.item;

import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipeInput;

/** What a recipe is given: the slots themselves until 1.21, and what was in them since. */
final class Inputs {
    private Inputs() {
    }

    static RecipeInput input(Container container, RecipeType<?> type) {
        if (container instanceof RecipeInput input) {
            return input;
        }

        if (container instanceof CraftingContainer crafting) {
            return crafting.asCraftInput();
        }

        return type == RecipeType.SMITHING && container.getContainerSize() >= 3
                ? new SmithingRecipeInput(container.getItem(0), container.getItem(1), container.getItem(2))
                : new SingleRecipeInput(container.getContainerSize() == 0 ? ItemStack.EMPTY : container.getItem(0));
    }

    static Container container(RecipeInput input) {
        if (input == null || input instanceof Container) {
            return (Container) input;
        }

        if (input instanceof CraftingInput crafting) {
            return new Grid(crafting);
        }

        SimpleContainer container = new SimpleContainer(input.size());

        for (int i = 0; i < input.size(); i++) {
            container.setItem(i, input.getItem(i));
        }

        return container;
    }

    /** A crafting grid with what is being crafted in it. */
    private static final class Grid extends SimpleContainer implements CraftingContainer {
        private final int width;
        private final int height;

        Grid(CraftingInput input) {
            super(input.width() * input.height());
            width = input.width();
            height = input.height();
            NonNullList<ItemStack> items = getItems();

            for (int i = 0; i < input.size(); i++) {
                items.set(i, input.getItem(i));
            }
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }
    }
}
