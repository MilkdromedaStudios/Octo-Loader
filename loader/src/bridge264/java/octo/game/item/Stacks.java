package octo.game.item;

import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What an item and a stack of it were asked before 26.x, in today's terms. */
public final class Stacks {
    private static final String ITEM = "net/minecraft/world/item/Item.";
    private static final String STACK = "net/minecraft/world/item/ItemStack.";
    private static final String COOLDOWNS = "net/minecraft/world/item/ItemCooldowns.";
    private static final String PATCH = "net/minecraft/core/component/DataComponentPatch.";

    private Stacks() {
    }

    @Instead(ITEM + "getDescription")
    public static Component description(Item item) {
        return Component.translatable(item.getDescriptionId());
    }

    @Instead("net/minecraft/world/item/BlockItem.getOrCreateDescriptionId")
    public static String descriptionId(Item item) {
        return item.getDescriptionId();
    }

    @Instead(STACK + "getDescriptionId")
    public static String descriptionId(ItemStack stack) {
        return stack.getItem().getDescriptionId();
    }

    @Instead(STACK + "getItemHolder")
    public static Holder<Item> holder(ItemStack stack) {
        return stack.typeHolder();
    }

    @Instead(STACK + "getTags")
    public static Stream<TagKey<Item>> tags(ItemStack stack) {
        return stack.typeHolder().tags();
    }

    @Instead({ STACK + "getCraftingRemainder", STACK + "getCraftingRemainingItem" })
    public static ItemStack remainder(ItemStack stack) {
        ItemStackTemplate left = stack.getItem().getCraftingRemainder();
        return left == null ? ItemStack.EMPTY : left.create();
    }

    @Instead(STACK + "hasCraftingRemainingItem")
    public static boolean hasRemainder(ItemStack stack) {
        return stack.getItem().getCraftingRemainder() != null;
    }

    @Instead(ITEM + "getCraftingRemainingItem")
    public static Item remainder(Item item) {
        ItemStackTemplate left = item.getCraftingRemainder();
        return left == null ? null : left.item().value();
    }

    @Instead(ITEM + "hasCraftingRemainingItem")
    public static boolean hasRemainder(Item item) {
        return item.getCraftingRemainder() != null;
    }

    @Instead(STACK + "isComponentsPatchEmpty")
    public static boolean plain(ItemStack stack) {
        return stack.getComponentsPatch().isEmpty();
    }

    @Instead("net/minecraft/core/component/PatchedDataComponentMap.isPatchEmpty")
    public static boolean plain(PatchedDataComponentMap components) {
        return components.asPatch().isEmpty();
    }

    @Instead("net/minecraft/core/component/PatchedDataComponentMap.patchEquals")
    public static boolean samePatch(PatchedDataComponentMap components, DataComponentPatch patch) {
        return components.asPatch().equals(patch);
    }

    @Instead("net/minecraft/core/component/DataComponentGetter.has")
    public static boolean has(DataComponentGetter components, DataComponentType<?> type) {
        return components.get(type) != null;
    }

    private static Map<DataComponentType<?>, ?> map(DataComponentPatch patch) {
        return Hidden.read(DataComponentPatch.class, "map", patch);
    }

    @Instead({ PATCH + "getPatch" })
    public static Object patch(DataComponentPatch patch, DataComponentType<?> type) {
        return map(patch).get(type);
    }

    @Instead(PATCH + "isPatched")
    public static boolean isPatched(DataComponentPatch patch, DataComponentType<?> type) {
        return map(patch).containsKey(type);
    }

    @Instead(PATCH + "keySet")
    public static java.util.Set<DataComponentType<?>> keys(DataComponentPatch patch) {
        return java.util.Collections.unmodifiableSet(map(patch).keySet());
    }

    @Instead(COOLDOWNS + "addCooldown")
    public static void cool(ItemCooldowns cooldowns, Item item, int ticks) {
        cooldowns.addCooldown(new ItemStack(item), ticks);
    }

    @Instead(COOLDOWNS + "isOnCooldown")
    public static boolean cooling(ItemCooldowns cooldowns, Item item) {
        return cooldowns.isOnCooldown(new ItemStack(item));
    }

    @Instead(COOLDOWNS + "getCooldownPercent")
    public static float cooled(ItemCooldowns cooldowns, Item item, float partial) {
        return cooldowns.getCooldownPercent(new ItemStack(item), partial);
    }

    @Instead(COOLDOWNS + "removeCooldown")
    public static void cooled(ItemCooldowns cooldowns, Item item) {
        cooldowns.removeCooldown(cooldowns.getCooldownGroup(new ItemStack(item)));
    }

    @Instead("net/minecraft/world/item/CompassItem.getSpawnPosition")
    public static GlobalPos spawn(Level level) {
        return level.getRespawnData().globalPos();
    }

    /** What a mod reads it only to look at; nothing may write through it, which the name warned of. */
    @Instead("net/minecraft/world/item/component/CustomData.getUnsafe")
    public static CompoundTag data(CustomData data) {
        return data.copyTag();
    }

    @Instead("net/minecraft/world/item/component/CustomModelData.value")
    public static int model(CustomModelData data) {
        Float first = data.getFloat(0);
        return first == null ? 0 : first.intValue();
    }

    @Instead("net/minecraft/world/item/component/CustomModelData.<init>")
    public static CustomModelData model(int value) {
        return new CustomModelData(List.of((float) value), List.of(), List.of(), List.of());
    }

    @Instead(value = "net/minecraft/world/item/component/CustomModelData.DEFAULT", kind = Instead.Kind.READ)
    public static CustomModelData noModel() {
        return CustomModelData.EMPTY;
    }

    @Instead("net/minecraft/world/item/alchemy/PotionContents.forEachEffect")
    public static void effects(PotionContents contents, Consumer<MobEffectInstance> each) {
        contents.forEachEffect(each, 1.0F);
    }

    /** What eating it does is the item's {@code CONSUMABLE} component now, and no part of its food. */
    @Instead("net/minecraft/world/food/FoodProperties.effects")
    public static List<?> effects(FoodProperties food) {
        return List.of();
    }

    @Instead({ ITEM + "getFoodProperties" })
    public static FoodProperties food(Item item, ItemStack stack, net.minecraft.world.entity.LivingEntity eater) {
        return stack.get(DataComponents.FOOD);
    }

    @Instead("net/minecraft/world/item/DyeItem.getDyeColor")
    public static DyeColor dye(Item item) {
        DyeColor color = item.components().get(DataComponents.DYE);
        return color == null ? DyeColor.WHITE : color;
    }

    @Instead("net/minecraft/world/item/DyeColor.getColor")
    public static DyeColor dye(ItemStack stack) {
        return stack.get(DataComponents.DYE);
    }

    @Instead("net/minecraft/world/level/block/ComposterBlock.getValue")
    public static float composts(ItemStack stack) {
        return stack.has(DataComponents.COMPOSTABLE) ? 0.65F : 0.0F;
    }

    @Instead("net/minecraft/world/inventory/Slot.getSlotIndex")
    public static int index(Slot slot) {
        return slot.getContainerSlot();
    }

    @Instead(value = { "net/minecraft/world/InteractionResult.CONSUME_PARTIAL" }, kind = Instead.Kind.READ)
    public static InteractionResult consumePartial() {
        return InteractionResult.CONSUME;
    }

    @Instead("net/minecraft/world/InteractionResult.shouldSwing")
    public static boolean swings(InteractionResult result) {
        return result instanceof InteractionResult.Success success && success.shouldSwing();
    }

    @Instead(ITEM + "getCreatorModId")
    public static String maker(Item item, ItemStack stack) {
        return stack.typeHolder().unwrapKey().map(key -> key.identifier().getNamespace()).orElse("minecraft");
    }

    /** An item or a block put where only its holder would do. */
    static Optional<Holder<Item>> held(ItemLike item) {
        return Optional.of(item.asItem().builtInRegistryHolder());
    }
}
