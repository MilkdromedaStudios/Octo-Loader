package net.minecraft.client.renderer.item;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** One between nothing and one. */
@FunctionalInterface
public interface ClampedItemPropertyFunction extends ItemPropertyFunction {
    @Override
    default float call(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
        return Math.clamp(unclampedCall(stack, level, entity, seed), 0f, 1f);
    }

    float unclampedCall(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed);
}
