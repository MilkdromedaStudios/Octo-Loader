package octo.legacy;

import java.util.function.Supplier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What mods attached to a level, kept with its saved data as Forge's patched game keeps it. */
public final class LevelCaps extends SavedData {
    private static final SavedDataType<LevelCaps> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forge", "capabilities"), () -> new LevelCaps(new CompoundTag()),
            CompoundTag.CODEC.xmap(LevelCaps::new, LevelCaps::written), DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final CompoundTag read;
    private Supplier<Object> writer;

    private LevelCaps(CompoundTag read) {
        this.read = read;
    }

    private CompoundTag written() {
        return writer != null && writer.get() instanceof CompoundTag tag ? tag : read;
    }

    /** Whatever is attached can change without saying so, so it is written with every save. */
    @Override
    public boolean isDirty() {
        return writer != null;
    }

    /**
     * @param writer makes the tag to save; asked at each save
     * @return what the level had saved, or {@code null} for a level that keeps nothing
     */
    public static Object open(Object level, Supplier<Object> writer) {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }

        LevelCaps data = server.getDataStorage().computeIfAbsent(TYPE);
        data.writer = writer;
        return data.read;
    }
}
