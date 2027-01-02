package net.neoforged.neoforge.common;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import octo.game.item.Items;

import java.util.function.Supplier;

/**
 * NeoForge's spawn egg for an entity type that is registered after it, which
 * NeoForge dropped once the game's own could be told its type late. The two
 * colours are taken and not used: an egg's look is its model's since 1.21.5.
 */
public class DeferredSpawnEggItem extends SpawnEggItem {
    private final Supplier<? extends EntityType<? extends Mob>> type;

    public DeferredSpawnEggItem(Supplier<? extends EntityType<? extends Mob>> type, int backgroundColor,
            int highlightColor, Item.Properties properties) {
        super(Items.spawnsLater(properties, type));
        this.type = type;
        Items.colored(this, backgroundColor, highlightColor);
    }

    public EntityType<?> getType(ItemStack stack) {
        return type.get();
    }

    protected EntityType<?> getDefaultType() {
        return type.get();
    }
}
