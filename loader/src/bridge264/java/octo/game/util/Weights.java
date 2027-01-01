package octo.game.util;

import com.mojang.serialization.Codec;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Optional;

/** What weighted lists answered to while there were two kinds of them. */
public final class Weights {
    private static final String LIST = "net/minecraft/util/random/WeightedList.";

    private Weights() {
    }

    @Instead(LIST + "getRandomValue")
    public static <E> Optional<E> random(WeightedList<E> list, RandomSource random) {
        return list.getRandom(random);
    }

    @Instead(LIST + "empty")
    public static <E> WeightedList<E> empty() {
        return WeightedList.of();
    }

    @Instead(LIST + "single")
    public static <E> WeightedList<E> single(E value) {
        return WeightedList.of(value);
    }

    @Instead(LIST + "create")
    public static <E> WeightedList<E> create(Weighted<E>... entries) {
        return WeightedList.of(entries);
    }

    @Instead(LIST + "wrappedCodecAllowingEmpty")
    public static <E> Codec<WeightedList<E>> codec(Codec<E> of) {
        return WeightedList.codec(of);
    }

    @Instead(LIST + "wrappedCodec")
    public static <E> Codec<WeightedList<E>> codecOfSome(Codec<E> of) {
        return WeightedList.nonEmptyCodec(of);
    }

    @Instead({"net/minecraft/util/random/Weighted.data", "net/minecraft/util/random/Weighted.getData"})
    public static <E> Object value(Weighted<E> entry) {
        return entry.value();
    }

    @Instead("net/minecraft/util/random/WeightedEntry.wrap")
    public static <E> Weighted<E> wrap(E value, int weight) {
        return new Weighted<>(value, weight);
    }
}
