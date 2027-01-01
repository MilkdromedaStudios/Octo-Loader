package net.minecraft.core.dispenser;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** What a dispenser does with an item, as mods say it: with a function of the item. */
public interface DispenseItemBehavior {
    Logger LOGGER = LogUtils.getLogger();
    DispenseItemBehavior NOOP = (source, dispensed) -> dispensed;

    ItemStack dispense(BlockSource source, ItemStack dispensed);

    static void bootStrap() {
        // The game's own are in its data now.
    }

    static Vec3 getEntityPokingOutOfBlockPos(BlockSource source, EntityType<?> type, Direction direction) {
        return source.center().add(direction.getStepX() * (0.5000099999997474 - type.getWidth() / 2.0),
                direction.getStepY() * (0.5000099999997474 - type.getHeight() / 2.0) - type.getHeight() / 2.0,
                direction.getStepZ() * (0.5000099999997474 - type.getWidth() / 2.0));
    }
}
