package net.minecraft.client.renderer.item;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** A number an item's model was chosen by. */
@FunctionalInterface
public interface ItemPropertyFunction {
    float call(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed);
}
