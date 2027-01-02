package octo.game.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What was taken out of a world, kept beside it in {@code octo/lost}: a file
 * for each chunk that lost something, until what it lost is there again.
 */
final class Kept {
    private static final OctoLog LOG = OctoLog.of(Kept.class);
    /** The files of each folder, so that a chunk that lost nothing costs nothing. */
    private static final Map<Path, Set<String>> THERE = new ConcurrentHashMap<>();

    private Kept() {
    }

    static String name(Identifier id) {
        return id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
    }

    private static Path folder(WorldNames names, ResourceKey<Level> dimension) {
        return names.folder().resolve("lost").resolve(dimension.identifier().getNamespace())
                .resolve(dimension.identifier().getPath().replace('/', '_'));
    }

    private static String file(ChunkPos pos, String kind) {
        return pos.x() + "." + pos.z() + "." + kind + ".nbt";
    }

    private static Set<String> there(Path folder) {
        return THERE.computeIfAbsent(folder, key -> {
            if (!Files.isDirectory(folder)) {
                return ConcurrentHashMap.newKeySet();
            }

            try (Stream<Path> files = Files.list(folder)) {
                return files.map(file -> file.getFileName().toString())
                        .collect(Collectors.toCollection(ConcurrentHashMap::newKeySet));
            } catch (IOException e) {
                LOG.warn("{} cannot be looked through: {}", folder, e.toString());
                return ConcurrentHashMap.newKeySet();
            }
        });
    }

    static void forget() {
        THERE.clear();
    }

    /** What a chunk lost, or {@code null} when it lost nothing. */
    static CompoundTag read(WorldNames names, ResourceKey<Level> dimension, ChunkPos pos, String kind) {
        Path folder = folder(names, dimension);
        String file = file(pos, kind);

        if (!there(folder).contains(file)) {
            return null;
        }

        try {
            return NbtIo.readCompressed(folder.resolve(file), NbtAccounter.unlimitedHeap());
        } catch (IOException | RuntimeException e) {
            LOG.warn("{} cannot be read: {}", folder.resolve(file), e.toString());
            return null;
        }
    }

    static void write(WorldNames names, ResourceKey<Level> dimension, ChunkPos pos, String kind, CompoundTag lost)
            throws IOException {
        Path folder = folder(names, dimension);
        String file = file(pos, kind);
        Files.createDirectories(folder);
        Path unfinished = folder.resolve(file + ".part");
        NbtIo.writeCompressed(lost, unfinished);
        Files.move(unfinished, folder.resolve(file), StandardCopyOption.REPLACE_EXISTING);
        there(folder).add(file);
    }

    /** Once all of it is back. It stays there under another name, for who wants to be sure. */
    static void done(WorldNames names, ResourceKey<Level> dimension, ChunkPos pos, String kind) throws IOException {
        Path folder = folder(names, dimension);
        String file = file(pos, kind);
        Files.move(folder.resolve(file), folder.resolve(file + ".back"), StandardCopyOption.REPLACE_EXISTING);
        there(folder).remove(file);
    }
}
