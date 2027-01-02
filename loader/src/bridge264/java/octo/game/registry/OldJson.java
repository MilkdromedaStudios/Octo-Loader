package octo.game.registry;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.RegistryOps;
import octo.game.data.Access;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.util.Failures;

import java.util.function.Function;

/**
 * What a mod from before 1.20.2 reads from JSON itself, where the game reads
 * everything with codecs and hands them what its registries hold.
 */
public final class OldJson {
    /** The registries of what is being read on this thread, for the JSON in it. */
    private static final ThreadLocal<RegistryOps<JsonElement>> OPS = new ThreadLocal<>();

    private OldJson() {
    }

    /** How JSON is read here: as part of what is being loaded, or else of the game that is running. */
    public static RegistryOps<JsonElement> ops() {
        RegistryOps<JsonElement> loading = OPS.get();
        return loading != null ? loading : RegistryOps.create(JsonOps.INSTANCE, Access.lookup());
    }

    /** Reads JSON with a codec of the game's, or fails as the game's own readers did. */
    public static <T> T read(Codec<T> codec, JsonElement json) {
        return codec.parse(ops(), json).getOrThrow(JsonParseException::new);
    }

    /** Has a mod's reader read what a codec was given, as the JSON it was. */
    public static <O, T> DataResult<T> reading(DynamicOps<O> ops, O input, Function<JsonObject, T> reader) {
        RegistryOps<JsonElement> outer = OPS.get();

        try {
            if (ops instanceof RegistryOps<O> registries) {
                OPS.set(registries.withParent(JsonOps.INSTANCE));
            }

            JsonElement json = Dynamic.convert(ops, JsonOps.INSTANCE, input);
            T read = reader.apply(json instanceof JsonObject object ? object : new JsonObject());
            return read == null ? DataResult.error(() -> "nothing was read from " + json) : DataResult.success(read);
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            String why = Failures.describe(Failures.unwrap(e));
            return DataResult.error(() -> why);
        } finally {
            OPS.set(outer);
        }
    }

    /** A codec that only reads, through a mod's reader. */
    public static <T> Codec<T> codec(Function<JsonObject, T> reader) {
        return Codec.of(new Encoder<>() {
            @Override
            public <O> DataResult<O> encode(T value, DynamicOps<O> ops, O prefix) {
                return DataResult.error(() -> value + " is only ever read");
            }
        }, new Decoder<>() {
            @Override
            public <O> DataResult<Pair<T, O>> decode(DynamicOps<O> ops, O input) {
                return reading(ops, input, reader).map(value -> Pair.of(value, ops.empty()));
            }
        });
    }

    /** What is registered with a codec of its fields, where any codec did. */
    @Converts
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static MapCodec<?> fields(Codec<?> codec) {
        return codec instanceof MapCodec.MapCodecCodec<?> fields ? fields.codec()
                : codec == null ? null : MapCodec.assumeMapUnsafe((Codec) codec);
    }
}
