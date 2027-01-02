package octo.game.network;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamDecoder;
import net.minecraft.network.codec.StreamEncoder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import octo.game.data.Access;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * What a packet wrote for itself before the game had codecs for it all.
 *
 * <p>Until 1.20.5 it was handed a {@code FriendlyByteBuf.Reader} or {@code
 * Writer}, which are a function and a consumer; a stream decoder or encoder
 * since.
 */
public final class Buffers {
    private static final String BUFFER = "net/minecraft/network/FriendlyByteBuf.";
    private static final String B = "(Lnet/minecraft/network/FriendlyByteBuf;";
    private static final String READER = "Lnet/minecraft/network/FriendlyByteBuf$Reader;";
    private static final String WRITER = "Lnet/minecraft/network/FriendlyByteBuf$Writer;";

    private Buffers() {
    }

    /** The same buffer, knowing the registries: what was written by name or number still is. */
    private static RegistryFriendlyByteBuf known(FriendlyByteBuf buffer) {
        return buffer instanceof RegistryFriendlyByteBuf known ? known
                : new RegistryFriendlyByteBuf(buffer, Access.registries());
    }

    // ------------------------------------------------------------------- lists

    @Instead(value = BUFFER + "readCollection", descriptor = B + "Ljava/util/function/IntFunction;" + READER
            + ")Ljava/util/Collection;")
    public static Collection<Object> readCollection(FriendlyByteBuf buffer, IntFunction<Collection<Object>> into,
            Function<FriendlyByteBuf, Object> reader) {
        int size = buffer.readVarInt();
        Collection<Object> out = into.apply(size);

        for (int i = 0; i < size; i++) {
            out.add(reader.apply(buffer));
        }

        return out;
    }

    @Instead(BUFFER + "readCollection")
    public static Collection<Object> readCollection(FriendlyByteBuf buffer, IntFunction<Collection<Object>> into,
            StreamDecoder<FriendlyByteBuf, Object> reader) {
        return readCollection(buffer, into, (Function<FriendlyByteBuf, Object>) reader::decode);
    }

    @Instead(value = BUFFER + "readList", descriptor = B + READER + ")Ljava/util/List;")
    public static List<Object> readList(FriendlyByteBuf buffer, Function<FriendlyByteBuf, Object> reader) {
        return (List<Object>) readCollection(buffer, ArrayList::new, reader);
    }

    @Instead(BUFFER + "readList")
    public static List<Object> readList(FriendlyByteBuf buffer, StreamDecoder<FriendlyByteBuf, Object> reader) {
        return (List<Object>) readCollection(buffer, ArrayList::new, reader);
    }

    @Instead(value = BUFFER + "writeCollection", descriptor = B + "Ljava/util/Collection;" + WRITER + ")V")
    public static void writeCollection(FriendlyByteBuf buffer, Collection<Object> values,
            BiConsumer<FriendlyByteBuf, Object> writer) {
        buffer.writeVarInt(values.size());

        for (Object value : values) {
            writer.accept(buffer, value);
        }
    }

    @Instead(BUFFER + "writeCollection")
    public static void writeCollection(FriendlyByteBuf buffer, Collection<Object> values,
            StreamEncoder<FriendlyByteBuf, Object> writer) {
        writeCollection(buffer, values, (BiConsumer<FriendlyByteBuf, Object>) writer::encode);
    }

    @Instead(BUFFER + "readWithCount")
    public static void readWithCount(FriendlyByteBuf buffer, Consumer<FriendlyByteBuf> reader) {
        int size = buffer.readVarInt();

        for (int i = 0; i < size; i++) {
            reader.accept(buffer);
        }
    }

    // -------------------------------------------------------------------- maps

    @Instead(value = BUFFER + "readMap", descriptor = B + "Ljava/util/function/IntFunction;" + READER + READER
            + ")Ljava/util/Map;")
    public static Map<Object, Object> readMap(FriendlyByteBuf buffer, IntFunction<Map<Object, Object>> into,
            Function<FriendlyByteBuf, Object> keys, Function<FriendlyByteBuf, Object> values) {
        int size = buffer.readVarInt();
        Map<Object, Object> out = into.apply(size);

        for (int i = 0; i < size; i++) {
            Object key = keys.apply(buffer);
            out.put(key, values.apply(buffer));
        }

        return out;
    }

    @Instead(value = BUFFER + "readMap", descriptor = B + READER + READER + ")Ljava/util/Map;")
    public static Map<Object, Object> readMap(FriendlyByteBuf buffer, Function<FriendlyByteBuf, Object> keys,
            Function<FriendlyByteBuf, Object> values) {
        return readMap(buffer, HashMap::new, keys, values);
    }

    @Instead(BUFFER + "readMap")
    public static Map<Object, Object> readMap(FriendlyByteBuf buffer, IntFunction<Map<Object, Object>> into,
            StreamDecoder<FriendlyByteBuf, Object> keys, StreamDecoder<FriendlyByteBuf, Object> values) {
        return readMap(buffer, into, (Function<FriendlyByteBuf, Object>) keys::decode, values::decode);
    }

    @Instead(BUFFER + "readMap")
    public static Map<Object, Object> readMap(FriendlyByteBuf buffer, StreamDecoder<FriendlyByteBuf, Object> keys,
            StreamDecoder<FriendlyByteBuf, Object> values) {
        return readMap(buffer, HashMap::new, keys, values);
    }

    @Instead(value = BUFFER + "writeMap", descriptor = B + "Ljava/util/Map;" + WRITER + WRITER + ")V")
    public static void writeMap(FriendlyByteBuf buffer, Map<Object, Object> map,
            BiConsumer<FriendlyByteBuf, Object> keys, BiConsumer<FriendlyByteBuf, Object> values) {
        buffer.writeVarInt(map.size());
        map.forEach((key, value) -> {
            keys.accept(buffer, key);
            values.accept(buffer, value);
        });
    }

    @Instead(BUFFER + "writeMap")
    public static void writeMap(FriendlyByteBuf buffer, Map<Object, Object> map,
            StreamEncoder<FriendlyByteBuf, Object> keys, StreamEncoder<FriendlyByteBuf, Object> values) {
        writeMap(buffer, map, (BiConsumer<FriendlyByteBuf, Object>) keys::encode, values::encode);
    }

    @Instead(value = BUFFER + "readNullable", descriptor = B + READER + ")Ljava/lang/Object;")
    public static Object readNullable(FriendlyByteBuf buffer, Function<FriendlyByteBuf, Object> reader) {
        return buffer.readBoolean() ? reader.apply(buffer) : null;
    }

    @Instead(value = BUFFER + "writeNullable", descriptor = B + "Ljava/lang/Object;" + WRITER + ")V")
    public static void writeNullable(FriendlyByteBuf buffer, Object value,
            BiConsumer<FriendlyByteBuf, Object> writer) {
        buffer.writeBoolean(value != null);

        if (value != null) {
            writer.accept(buffer, value);
        }
    }

    // ------------------------------------------------------------ game objects

    @Instead(BUFFER + "readItem")
    public static ItemStack readItem(FriendlyByteBuf buffer) {
        return ItemStack.OPTIONAL_STREAM_CODEC.decode(known(buffer));
    }

    @Instead(BUFFER + "writeItem")
    public static FriendlyByteBuf writeItem(FriendlyByteBuf buffer, ItemStack stack) {
        ItemStack.OPTIONAL_STREAM_CODEC.encode(known(buffer), stack);
        return buffer;
    }

    /** Forge's, for a stack with what only the client or the server would know left in. */
    @Instead(BUFFER + "writeItemStack")
    public static FriendlyByteBuf writeItem(FriendlyByteBuf buffer, ItemStack stack, boolean limited) {
        return writeItem(buffer, stack);
    }

    @Instead("net/minecraft/world/item/crafting/Ingredient.fromNetwork")
    public static Ingredient readIngredient(FriendlyByteBuf buffer) {
        return Ingredient.CONTENTS_STREAM_CODEC.decode(known(buffer));
    }

    @Instead("net/minecraft/world/item/crafting/Ingredient.toNetwork")
    public static void writeIngredient(Ingredient ingredient, FriendlyByteBuf buffer) {
        Ingredient.CONTENTS_STREAM_CODEC.encode(known(buffer), ingredient);
    }

    @Instead("net/minecraft/network/syncher/SynchedEntityData$DataValue.write")
    public static void write(SynchedEntityData.DataValue<?> value, FriendlyByteBuf buffer) {
        value.write(known(buffer));
    }

    @Instead("net/minecraft/network/syncher/SynchedEntityData$DataValue.read")
    public static SynchedEntityData.DataValue<?> read(FriendlyByteBuf buffer, int id) {
        return SynchedEntityData.DataValue.read(known(buffer), id);
    }
}
