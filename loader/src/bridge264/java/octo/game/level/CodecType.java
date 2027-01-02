package octo.game.level;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;

import java.util.stream.Stream;

/**
 * A type that was only ever a holder for its codec, where the game registers
 * the codec itself now: the codec it holds, so that it can be registered as
 * it is and taken from the registry as what was put there.
 */
public abstract class CodecType<T> extends MapCodec<T> {
    private final MapCodec<T> codec;

    @SuppressWarnings("unchecked")
    protected CodecType(MapCodec<? extends T> codec) {
        this.codec = (MapCodec<T>) codec;
    }

    /** From before 1.20.5, when they held a codec of a whole value. */
    @SuppressWarnings("unchecked")
    protected CodecType(Codec<? extends T> codec) {
        this(codec instanceof MapCodecCodec<?> fields ? (MapCodec<T>) fields.codec()
                : MapCodec.assumeMapUnsafe((Codec<T>) codec));
    }

    /** The codec a type held, for a mod that asks it. */
    public static MapCodec<?> held(Object type) {
        return type instanceof CodecType<?> known ? known.codec : TypeCodec.of(type);
    }

    @Override
    public <O> Stream<O> keys(DynamicOps<O> ops) {
        return codec.keys(ops);
    }

    @Override
    public <O> DataResult<T> decode(DynamicOps<O> ops, MapLike<O> input) {
        return codec.decode(ops, input);
    }

    @Override
    public <O> RecordBuilder<O> encode(T input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
        return codec.encode(input, ops, prefix);
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[" + codec + "]";
    }
}
