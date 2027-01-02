package octo.game.world;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import studios.milkdromeda.octo.transform.bridge.Wraps;
import studios.milkdromeda.octo.world.WorldNames;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * An item of a mod that is not there, as a slip of paper that says which.
 *
 * <p>The game leaves such an item out, and the next save has it no more. The
 * slip holds all of it instead, and is the item again the next time it is
 * read with the mod there. An item only part of which cannot be read loses
 * that part, not itself.
 */
public final class LostItems<T> extends MapCodec<T> {
    private static final String KEPT = "octo:lost_item";

    private final MapCodec<T> game;
    private final Function<T, CustomData> data;
    private final BiFunction<DataComponentPatch, Integer, T> slip;

    private LostItems(MapCodec<T> game, Function<T, CustomData> data,
            BiFunction<DataComponentPatch, Integer, T> slip) {
        this.game = game;
        this.data = data;
        this.slip = slip;
    }

    @Wraps("net/minecraft/world/item/ItemStack.MAP_CODEC")
    public static MapCodec<ItemStack> stacks(MapCodec<ItemStack> game) {
        return new LostItems<>(game, stack -> stack.get(DataComponents.CUSTOM_DATA),
                (patch, count) -> new ItemStack(Items.PAPER.builtInRegistryHolder(), count, patch));
    }

    @Wraps("net/minecraft/world/item/ItemStackTemplate.MAP_CODEC")
    public static MapCodec<ItemStackTemplate> templates(MapCodec<ItemStackTemplate> game) {
        return new LostItems<>(game, template -> template.components().get(DataComponentMap.EMPTY,
                DataComponents.CUSTOM_DATA), (patch, count) -> new ItemStackTemplate(Items.PAPER.builtInRegistryHolder(), count, patch));
    }

    @Override
    public <S> DataResult<T> decode(DynamicOps<S> ops, MapLike<S> input) {
        DataResult<T> result = game.decode(ops, input);
        WorldNames names = WorldNames.current();

        if (names == null || !(ops.empty() instanceof Tag)) {
            return result;
        }

        int count = input.get("count") == null ? 1
                : ops.getNumberValue(input.get("count")).result().map(Number::intValue).orElse(1);

        if (result.isSuccess()) {
            CustomData kept = data.apply(result.getOrThrow());
            return kept == null || kept.isEmpty() ? result : back(ops, names, kept.copyTag(), count, result);
        }

        String id = input.get("id") == null ? null : ops.getStringValue(input.get("id")).result().orElse(null);

        if (id == null) {
            return result;
        }

        if (names.now("item", id) == null) {
            if (names.isLetGo(id)) {
                return result;
            }

            names.tell("item " + id + " is not there any more: each is a slip of paper that says so, until it is"
                    + " back");
            return DataResult.success(slip(id, (Tag) input.get("components"), Math.max(1, Math.min(count, 99))));
        }

        String error = result.error().map(DataResult.Error::message).orElse("");
        return result.resultOrPartial().map(partial -> {
            names.tell("part of an item " + id + " cannot be read and is left out: " + error);
            return DataResult.success(partial);
        }).orElse(result);
    }

    @SuppressWarnings("unchecked")
    private <S> DataResult<T> back(DynamicOps<S> ops, WorldNames names, CompoundTag kept, int count,
            DataResult<T> slip) {
        CompoundTag item = kept.getCompound(KEPT).orElse(null);

        if (item == null || names.now("item", item.getStringOr("id", "")) == null) {
            return slip;
        }

        item.putInt("count", count);
        DataResult<T> back = game.codec().parse((DynamicOps<Tag>) ops, item);
        return back.resultOrPartial().map(DataResult::success).orElse(slip);
    }

    private T slip(String id, Tag components, int count) {
        CompoundTag item = new CompoundTag();
        item.putString("id", id);

        if (components != null) {
            item.put("components", components.copy());
        }

        CompoundTag kept = new CompoundTag();
        kept.put(KEPT, item);
        return slip.apply(DataComponentPatch.builder().set(DataComponents.CUSTOM_DATA, CustomData.of(kept))
                .set(DataComponents.ITEM_NAME, Component.literal(id + " (missing)"))
                .set(DataComponents.LORE, new ItemLore(List.of(
                        Component.literal("Its mod is not loaded, or no longer has it."),
                        Component.literal("Keep this: it turns back once the mod does."))))
                .set(DataComponents.MAX_STACK_SIZE, count > 64 ? 99 : 64).build(), count);
    }

    @Override
    public <S> RecordBuilder<S> encode(T input, DynamicOps<S> ops, RecordBuilder<S> prefix) {
        return game.encode(input, ops, prefix);
    }

    @Override
    public <S> Stream<S> keys(DynamicOps<S> ops) {
        return game.keys(ops);
    }

    @Override
    public String toString() {
        return game.toString();
    }
}
