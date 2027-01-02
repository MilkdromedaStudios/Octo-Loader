package octo.game.item;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import octo.game.Hidden;
import octo.game.data.Access;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * A stack's own tag, where mods kept all they had to say about it until
 * 1.20.5. The game keeps what is left of it as the stack's custom data.
 */
public final class Tags {
    private static final String STACK = "net/minecraft/world/item/ItemStack.";
    private static final String COOLDOWNS = "net/minecraft/world/item/ItemCooldowns.";

    private Tags() {
    }

    /**
     * The tag itself, as mods write to what they are given. Copies of a stack
     * share their custom data, so this one is given its own first.
     */
    private static CompoundTag live(ItemStack stack, CompoundTag tag) {
        CustomData own = CustomData.of(tag);
        stack.set(DataComponents.CUSTOM_DATA, own);
        return Hidden.read(CustomData.class, "tag", own);
    }

    @Instead(STACK + "hasTag")
    public static boolean has(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return !stack.isEmpty() && data != null && !data.isEmpty();
    }

    @Instead(STACK + "getTag")
    public static CompoundTag get(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || stack.isEmpty() ? null : live(stack, data.copyTag());
    }

    @Instead(STACK + "getOrCreateTag")
    public static CompoundTag getOrCreate(ItemStack stack) {
        CompoundTag tag = get(stack);
        return tag != null ? tag : stack.isEmpty() ? new CompoundTag() : live(stack, new CompoundTag());
    }

    @Instead(STACK + "setTag")
    public static void set(ItemStack stack, CompoundTag tag) {
        if (tag == null) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else if (!stack.isEmpty()) {
            live(stack, tag);
        }
    }

    @Instead(STACK + "getTagElement")
    public static CompoundTag element(ItemStack stack, String name) {
        CompoundTag tag = get(stack);
        return tag != null && tag.get(name) instanceof CompoundTag element ? element : null;
    }

    @Instead(STACK + "getOrCreateTagElement")
    public static CompoundTag elementOrCreate(ItemStack stack, String name) {
        CompoundTag tag = getOrCreate(stack);

        if (!(tag.get(name) instanceof CompoundTag)) {
            tag.put(name, new CompoundTag());
        }

        return (CompoundTag) tag.get(name);
    }

    @Instead(STACK + "addTagElement")
    public static void put(ItemStack stack, String name, net.minecraft.nbt.Tag element) {
        getOrCreate(stack).put(name, element);
    }

    @Instead(STACK + "removeTagKey")
    public static void remove(ItemStack stack, String name) {
        CompoundTag tag = get(stack);

        if (tag != null) {
            tag.remove(name);

            if (tag.isEmpty()) {
                stack.remove(DataComponents.CUSTOM_DATA);
            }
        }
    }

    @Instead(STACK + "hasCustomHoverName")
    public static boolean isNamed(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME);
    }

    // -------------------------------------------------------- a stack as a tag

    @Instead(STACK + "of")
    public static ItemStack read(CompoundTag tag) {
        if (tag.isEmpty()) {
            return ItemStack.EMPTY;
        }

        CompoundTag now = tag;

        // Written by the mod, or by a game, from before 1.20.5.
        if (tag.contains("Count") && !tag.contains("count")) {
            now = tag.copy();
            now.putInt("count", tag.getByteOr("Count", (byte) 1));
            now.remove("Count");

            if (tag.get("tag") instanceof CompoundTag own) {
                CompoundTag components = new CompoundTag();
                components.put("minecraft:custom_data", own);
                now.put("components", components);
                now.remove("tag");
            }
        }

        return ItemStack.OPTIONAL_CODEC.parse(Access.registries().createSerializationContext(NbtOps.INSTANCE), now)
                .result().orElse(ItemStack.EMPTY);
    }

    @Instead(STACK + "save")
    public static CompoundTag write(ItemStack stack, CompoundTag into) {
        if (!stack.isEmpty() && ItemStack.CODEC.encodeStart(Access.registries().createSerializationContext(
                NbtOps.INSTANCE), stack).result().orElse(null) instanceof CompoundTag written) {
            into.merge(written);
        }

        return into;
    }

    @Instead("net/minecraft/world/ContainerHelper.saveAllItems")
    public static CompoundTag write(CompoundTag into, NonNullList<ItemStack> items) {
        return write(into, items, true);
    }

    @Instead("net/minecraft/world/ContainerHelper.saveAllItems")
    public static CompoundTag write(CompoundTag into, NonNullList<ItemStack> items, boolean evenEmpty) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, Access.registries());
        ContainerHelper.saveAllItems(output, items, evenEmpty);
        return into.merge(output.buildResult());
    }

    @Instead("net/minecraft/world/ContainerHelper.loadAllItems")
    public static void read(CompoundTag from, NonNullList<ItemStack> items) {
        ContainerHelper.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING, Access.registries(), from), items);
    }

    // ----------------------------------------------------------------- wearing

    @Instead(STACK + "hurtAndBreak")
    public static void wear(ItemStack stack, int amount, LivingEntity owner, Consumer<LivingEntity> broken) {
        if (owner.level() instanceof ServerLevel level) {
            stack.hurtAndBreak(amount, level, owner instanceof ServerPlayer player ? player : null,
                    item -> broken.accept(owner));
        }
    }

    @Instead("net/minecraft/world/entity/LivingEntity.broadcastBreakEvent")
    public static void broke(LivingEntity entity, net.minecraft.world.InteractionHand hand) {
        entity.onEquippedItemBroken(entity.getItemInHand(hand), hand.asEquipmentSlot());
    }

    @Instead("net/minecraft/world/entity/LivingEntity.broadcastBreakEvent")
    public static void broke(LivingEntity entity, net.minecraft.world.entity.EquipmentSlot slot) {
        entity.onEquippedItemBroken(entity.getItemBySlot(slot), slot);
    }

    @Instead(COOLDOWNS + "addCooldown")
    public static void cool(ItemCooldowns cooldowns, Item item, int time) {
        cooldowns.addCooldown(item.getDefaultInstance(), time);
    }

    @Instead(COOLDOWNS + "isOnCooldown")
    public static boolean isCooling(ItemCooldowns cooldowns, Item item) {
        return cooldowns.isOnCooldown(item.getDefaultInstance());
    }

    @Instead(COOLDOWNS + "getCooldownPercent")
    public static float cooled(ItemCooldowns cooldowns, Item item, float partialTick) {
        return cooldowns.getCooldownPercent(item.getDefaultInstance(), partialTick);
    }

    @Instead(COOLDOWNS + "removeCooldown")
    public static void warm(ItemCooldowns cooldowns, Item item) {
        cooldowns.removeCooldown(cooldowns.getCooldownGroup(item.getDefaultInstance()));
    }

    // ------------------------------------------------------------ enchantments

    @Instead("net/minecraft/world/item/enchantment/EnchantmentHelper.getEnchantments")
    public static Map<Enchantment, Integer> enchantments(ItemStack stack) {
        Map<Enchantment, Integer> out = new LinkedHashMap<>();
        ItemEnchantments on = EnchantmentHelper.getEnchantmentsForCrafting(stack);

        for (Holder<Enchantment> enchantment : on.keySet()) {
            out.put(enchantment.value(), on.getLevel(enchantment));
        }

        return out;
    }

    @Instead("net/minecraft/world/item/enchantment/EnchantmentHelper.setEnchantments")
    public static void enchant(Map<Enchantment, Integer> enchantments, ItemStack stack) {
        ItemEnchantments.Mutable out = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        var known = Access.registries().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        enchantments.forEach((enchantment, level) -> out.set(known.wrapAsHolder(enchantment), level));
        EnchantmentHelper.setEnchantments(stack, out.toImmutable());
    }

    // ---------------------------------------------------------------- places

    /** As it was until 1.20.5, when it became a list of numbers ({@code Shims.nbtWriteBlockPos}). */
    @Instead(value = "net/minecraft/nbt/NbtUtils.writeBlockPos",
            descriptor = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/CompoundTag;")
    public static CompoundTag write(net.minecraft.core.BlockPos pos) {
        CompoundTag out = new CompoundTag();
        out.putInt("X", pos.getX());
        out.putInt("Y", pos.getY());
        out.putInt("Z", pos.getZ());
        return out;
    }

    /** From 1.20.5: named whole, or the one above would stand in for it, as what it gives is a tag too. */
    @Instead(value = "net/minecraft/nbt/NbtUtils.writeBlockPos",
            descriptor = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/Tag;")
    public static net.minecraft.nbt.Tag numbers(net.minecraft.core.BlockPos pos) {
        return new net.minecraft.nbt.IntArrayTag(new int[] { pos.getX(), pos.getY(), pos.getZ() });
    }

    @Instead("net/minecraft/nbt/NbtUtils.readBlockPos")
    public static net.minecraft.core.BlockPos pos(CompoundTag tag) {
        return new net.minecraft.core.BlockPos(tag.getIntOr("X", 0), tag.getIntOr("Y", 0), tag.getIntOr("Z", 0));
    }
}
