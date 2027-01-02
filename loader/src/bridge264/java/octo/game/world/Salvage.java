package octo.game.world;

import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import studios.milkdromeda.octo.util.Failures;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reads what can be read of something written that cannot be read whole: takes
 * out as little as it can, by trying. Knows nothing of what it reads.
 *
 * @param <T> what it is read as
 */
final class Salvage<T> {
    private static final long LONGEST_NANOS = 4_000_000_000L;

    private final CompoundTag root = new CompoundTag();
    private final Function<Tag, T> read;
    private final long until = System.nanoTime() + LONGEST_NANOS;
    private final List<String> dropped = new ArrayList<>();
    private T best;

    private Salvage(Tag written, Function<Tag, T> read) {
        this.root.put("it", written.copy());
        this.read = read;
    }

    /** What could be read, and what had to go for it. */
    record Saved<T>(T value, List<String> dropped) {
    }

    /** @return {@code null} if nothing of it can be read */
    static <T> Saved<T> of(Tag written, Function<Tag, T> read) {
        Salvage<T> salvage = new Salvage<>(written, read);

        if (!salvage.reads() && !salvage.mend(salvage.root.get("it"), "") || !salvage.reads()) {
            return null;
        }

        return new Saved<>(salvage.best, salvage.dropped);
    }

    private boolean reads() {
        if (System.nanoTime() > this.until) {
            return false;
        }

        try {
            T value = this.read.apply(this.root.get("it"));

            if (value != null) {
                this.best = value;
                return true;
            }
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            Failures.rethrowIfFatal(e);
        }

        return false;
    }

    /** Takes out of this what keeps the whole from being read. As it was, if that is not enough. */
    private boolean mend(Tag holder, String path) {
        if (!(holder instanceof CompoundTag) && !(holder instanceof ListTag)) {
            return false;
        }

        List<Map.Entry<String, Tag>> all = entries(holder);

        if (all.isEmpty()) {
            return false;
        }

        clear(holder);

        if (reads()) {
            add(holder, all, path);
            return true;
        }

        if (holder instanceof CompoundTag compound) {
            // Some of it has to be there: first without what its parts hold.
            List<Map.Entry<String, Tag>> full = new ArrayList<>();

            for (Map.Entry<String, Tag> entry : all) {
                if (entry.getValue() instanceof CompoundTag || entry.getValue() instanceof ListTag) {
                    full.add(Map.entry(entry.getKey(), entry.getValue().copy()));
                    clear(entry.getValue());
                }

                compound.put(entry.getKey(), entry.getValue());
            }

            boolean reads = reads();

            for (Map.Entry<String, Tag> entry : full) {
                Tag empty = compound.get(entry.getKey());
                compound.put(entry.getKey(), entry.getValue());

                if (reads && !reads() && !mend(entry.getValue(), path + "/" + entry.getKey())) {
                    compound.put(entry.getKey(), empty);
                    this.dropped.add(path + "/" + entry.getKey());
                }
            }

            if (reads) {
                return true;
            }

            // Or one part of it alone is at fault.
            for (Map.Entry<String, Tag> entry : all) {
                Tag was = compound.get(entry.getKey());

                if (mend(was, path + "/" + entry.getKey())) {
                    return true;
                }

                compound.remove(entry.getKey());

                if (reads()) {
                    this.dropped.add(path + "/" + entry.getKey());
                    return true;
                }

                compound.put(entry.getKey(), was);
            }

            return false;
        }

        all.forEach(entry -> put(holder, entry));
        return false;
    }

    private void add(Tag holder, List<Map.Entry<String, Tag>> some, String path) {
        some.forEach(entry -> put(holder, entry));

        if (reads()) {
            return;
        }

        if (some.size() > 1) {
            some.forEach(entry -> remove(holder, entry));
            add(holder, some.subList(0, some.size() / 2), path);
            add(holder, some.subList(some.size() / 2, some.size()), path);
            return;
        }

        String at = path + "/" + some.getFirst().getKey();

        if (!mend(some.getFirst().getValue(), at)) {
            remove(holder, some.getFirst());
            this.dropped.add(at);
        }
    }

    private static List<Map.Entry<String, Tag>> entries(Tag holder) {
        List<Map.Entry<String, Tag>> out = new ArrayList<>();

        if (holder instanceof CompoundTag compound) {
            compound.forEach((key, value) -> out.add(Map.entry(key, value)));
        } else {
            for (Tag each : (ListTag) holder) {
                out.add(Map.entry(Integer.toString(out.size()), each));
            }
        }

        return out;
    }

    private static void clear(Tag holder) {
        if (holder instanceof CompoundTag compound) {
            List.copyOf(compound.keySet()).forEach(compound::remove);
        } else {
            ((CollectionTag) holder).clear();
        }
    }

    private static void put(Tag holder, Map.Entry<String, Tag> entry) {
        if (holder instanceof CompoundTag compound) {
            compound.put(entry.getKey(), entry.getValue());
        } else {
            ((ListTag) holder).add(entry.getValue());
        }
    }

    private static void remove(Tag holder, Map.Entry<String, Tag> entry) {
        if (holder instanceof CompoundTag compound) {
            compound.remove(entry.getKey());
        } else {
            ((ListTag) holder).removeIf(each -> each == entry.getValue());
        }
    }
}
