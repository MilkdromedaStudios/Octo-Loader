package octo.game.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.List;

/**
 * Keeps a menu's slots where the menu says they are.
 *
 * <p>Each was drawn and clicked at its own place from the corner of the
 * screen's, both read as it was drawn, so that a mod could move either
 * whenever it liked: Create moves the corner once the slots are made, and
 * hides slots by moving them far away. They are made into widgets where they
 * are at first now.
 */
public final class SlotPlaces {
    private SlotPlaces() {
    }

    @Asks("net/minecraft/client/gui/screens/inventory/AbstractContainerScreen.extractContents"
            + "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
    public static Object draws(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
        int left = Hidden.<Integer>read(AbstractContainerScreen.class, "leftPos", screen);
        int top = Hidden.<Integer>read(AbstractContainerScreen.class, "topPos", screen);

        for (SlotGroup group : Hidden.<List<SlotGroup>>read(AbstractContainerScreen.class, "slotGroups", screen)) {
            boolean moved = false;

            for (Object child : group.children()) {
                if (child instanceof SlotWidget widget) {
                    Slot slot = widget.slot();
                    int x = slot.x + left - 1;
                    int y = slot.y + top - 1;

                    if (widget.getX() != x || widget.getY() != y) {
                        widget.setX(x);
                        widget.setY(y);
                        moved = true;
                    }
                }
            }

            if (moved) {
                group.updateX(left);
            }
        }

        return null;
    }
}
