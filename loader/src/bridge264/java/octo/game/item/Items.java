package octo.game.item;

import com.google.gson.JsonElement;
import com.google.gson.JsonSyntaxException;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Supplies;

import java.util.Optional;

public final class Items {
    private Items() {
    }

    /** Which part of a menu a slot is of: the player's own are told by where they lead. */
    @Supplies
    public static Slot.Section section(Container container, int index) {
        if (!(container instanceof Inventory)) {
            return Slot.Section.CONTAINER;
        }

        return index < 9 ? Slot.Section.HOTBAR : index < 36 ? Slot.Section.INVENTORY : Slot.Section.EQUIPMENT;
    }

    @Instead(value = "net/minecraft/world/item/SolidBucketItem.<init>")
    public static SolidBucketItem solidBucket(Block block, SoundEvent sound, Item.Properties properties) {
        return new SolidBucketItem(block, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), properties);
    }

    @studios.milkdromeda.octo.transform.bridge.Converts
    public static Item item(ItemStack stack) {
        return stack.getItem();
    }

    /** An egg of a type that may only be registered after it. */
    public static Item.Properties spawnsLater(Item.Properties properties,
            java.util.function.Supplier<? extends EntityType<?>> type) {
        return properties.delayedComponent(net.minecraft.core.component.DataComponents.ENTITY_DATA,
                context -> net.minecraft.world.item.component.TypedEntityData.of(type.get(),
                        new net.minecraft.nbt.CompoundTag()))
                .dispensed(net.minecraft.core.dispenser.DispenseBehaviorIds.SPAWN_EGG);
    }

    @Instead("net/minecraft/world/item/Item$Properties.spawnEgg")
    public static Item.Properties spawnEgg(Item.Properties properties, EntityType<?> type) {
        return spawnsLater(properties, () -> type);
    }

    @Instead("net/minecraft/world/item/SpawnEggItem.<init>")
    public static SpawnEggItem egg(EntityType<?> type, int background, int highlight, Item.Properties properties) {
        return colored(new SpawnEggItem(spawnEgg(properties, type)), background, highlight);
    }

    /** What an egg and its spots were painted in, which the item itself knew. */
    private static final java.util.Map<Item, int[]> EGGS = new com.google.common.collect.MapMaker().weakKeys().makeMap();

    public static <T extends Item> T colored(T egg, int background, int highlight) {
        EGGS.put(egg, new int[] { background, highlight });
        return egg;
    }

    /** Both colours; for an egg that named none, the plain ones of a hen's. */
    public static int[] eggColors(Item egg) {
        return EGGS.getOrDefault(egg, new int[] { 0xDFCE9B, 0xA89A6B });
    }

    @Instead("net/minecraft/world/item/SpawnEggItem.getType")
    public static EntityType<?> spawned(ItemStack stack) {
        return TypedEntityData.getType(stack);
    }

    @Instead("net/minecraft/world/item/enchantment/EnchantmentHelper.enchantItem")
    public static ItemStack enchant(RandomSource random, ItemStack stack, int cost, RegistryAccess registries,
            Optional<? extends HolderSet<Enchantment>> from) {
        return EnchantmentHelper.enchantItem(random, stack, cost, registries, from);
    }

    @Instead("net/minecraft/util/GsonHelper.convertToItem")
    public static Holder<Item> item(JsonElement json, String name) {
        if (!json.isJsonPrimitive()) {
            throw new JsonSyntaxException("Expected " + name + " to be an item, was " + GsonHelper.getType(json));
        }

        String id = json.getAsString();
        return BuiltInRegistries.ITEM.get(Identifier.parse(id)).<Holder<Item>>map(item -> item).orElseThrow(
                () -> new JsonSyntaxException("Expected " + name + " to be an item, was unknown string '" + id + "'"));
    }

    /** What Octo gives a tool material made of an older tier, which a tool is repaired with: no such tag is there. */
    private static final net.minecraft.resources.Identifier NOTHING =
            net.minecraft.resources.Identifier.fromNamespaceAndPath("octoloader", "repairs_nothing");

    @studios.milkdromeda.octo.transform.bridge.Asks("net/minecraft/world/item/Item$Properties.repairable("
            + "Lnet/minecraft/tags/TagKey;)Lnet/minecraft/world/item/Item$Properties;")
    public static Item.Properties repairable(Item.Properties properties, net.minecraft.tags.TagKey<Item> with) {
        return with.location().equals(NOTHING) ? properties : null;
    }
}
