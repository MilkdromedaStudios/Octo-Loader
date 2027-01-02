package octo.game.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What the game and mods keep beside a world: where it was before, and as much of it as can be read. */
public final class LostData {
    private static final OctoLog LOG = OctoLog.of(LostData.class);
    private static final String READ = "net/minecraft/world/level/storage/SavedDataStorage.readSavedData("
            + "Lnet/minecraft/world/level/saveddata/SavedDataType;)Lnet/minecraft/world/level/saveddata/SavedData;";

    private LostData() {
    }

    /**
     * The game moved its own data elsewhere as it brought the world up to
     * date, and left mods' where it was: Create's tracks and trains were in
     * {@code data/create_tracks.dat}, where nothing looks any more.
     */
    @Asks(READ)
    public static SavedData find(SavedDataStorage storage, SavedDataType<?> type) {
        WorldNames names = WorldNames.current();

        if (names == null) {
            return null;
        }

        try {
            Path file = Hidden.call(SavedDataStorage.class, "getDataFile", storage, type.id());
            Path before = Files.exists(file) ? null
                    : before(names.folder().getParent(), Hidden.read(SavedDataStorage.class, "dataFolder", storage),
                            type.id());

            if (before != null) {
                Files.createDirectories(file.getParent());
                Files.copy(before, file);
                names.tell("what " + type.id() + " keeps in this world was found where older versions of Minecraft put"
                        + " it: " + names.folder().getParent().relativize(before));
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("{}: {}", type.id(), e.toString());
        }

        return null;
    }

    /** @param folder where this storage keeps its files now */
    private static Path before(Path world, Path folder, Identifier id) throws IOException {
        String now = world.toAbsolutePath().normalize().relativize(folder.toAbsolutePath().normalize()).toString()
                .replace('\\', '/');
        Path then = world.resolve(Map.of("dimensions/minecraft/overworld/data", "data",
                "dimensions/minecraft/the_nether/data", "DIM-1/data",
                "dimensions/minecraft/the_end/data", "DIM1/data").getOrDefault(now, now));

        if (!Files.isDirectory(then)) {
            return null;
        }

        Set<String> called = Set.of(plain(id.getPath()), plain(id.getNamespace() + "_" + id.getPath()));
        // The game's and the loaders' own went by nothing but their name.
        boolean bare = Set.of(Identifier.DEFAULT_NAMESPACE, "forge", "neoforge", "fabric").contains(id.getNamespace());

        try (DirectoryStream<Path> files = Files.newDirectoryStream(then, "*.dat")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                name = name.substring(0, name.length() - ".dat".length());

                if (called.contains(plain(name)) && (bare
                        || !plain(name).equals(plain(id.getPath())) || name.contains(id.getNamespace()))) {
                    return file;
                }
            }
        }

        return null;
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_");
    }

    /** As much as can be read of what cannot be read whole; the file as it was is kept. */
    @Asks(value = READ, after = true)
    public static SavedData read(SavedDataStorage storage, SavedDataType<?> type, SavedData read) {
        WorldNames names = WorldNames.current();

        if (read != null || names == null) {
            return read;
        }

        try {
            Path file = Hidden.call(SavedDataStorage.class, "getDataFile", storage, type.id());

            if (!Files.isRegularFile(file)) {
                return null;
            }

            Path kept = names.folder().resolve("lost").resolve("data")
                    .resolve(type.id().toString().replace(':', '_').replace('/', '_') + "-"
                            + System.currentTimeMillis() + ".dat");
            Files.createDirectories(kept.getParent());
            Files.copy(file, kept);
            Salvage.Saved<SavedData> saved = some(storage, type, file);

            if (saved == null) {
                names.tell("what " + type.id() + " keeps in this world cannot be read and is started anew; the old is"
                        + " in " + names.folder().relativize(kept));
                return null;
            }

            List<String> dropped = saved.dropped();
            names.tell("of what " + type.id() + " keeps in this world, " + dropped.size() + " part(s) cannot be read"
                    + " and are left out: " + String.join(", ", dropped.subList(0, Math.min(8, dropped.size())))
                    + (dropped.size() > 8 ? "…" : "") + "; all of it is in " + names.folder().relativize(kept));
            return saved.value();
        } catch (IOException | RuntimeException e) {
            LOG.debug("{}: {}", type.id(), Failures.describe(e));
        }

        return null;
    }

    private static Salvage.Saved<SavedData> some(SavedDataStorage storage, SavedDataType<?> type, Path file) {
        try {
            CompoundTag tag = storage.readTagFromDisk(file, type.dataFixType(),
                    SharedConstants.getCurrentVersion().dataVersion().version());
            HolderLookup.Provider registries = Hidden.read(SavedDataStorage.class, "registries", storage);
            RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
            return tag.get("data") == null ? null : Salvage.of(tag.get("data"),
                    written -> (SavedData) type.codec().parse(ops, written).result().orElse(null));
        } catch (IOException | RuntimeException e) {
            LOG.debug("{}: {}", type.id(), Failures.describe(e));
            return null;
        }
    }
}
