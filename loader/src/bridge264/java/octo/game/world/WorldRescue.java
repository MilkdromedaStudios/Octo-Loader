package octo.game.world;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.SavedDataStorage;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.WorldGuard;
import studios.milkdromeda.octo.runtime.OctoRuntime;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Opens a world whatever became of the mods it was played with.
 *
 * <p>The game throws a world's settings away when it cannot read all of them,
 * and goes on with a random seed: a dimension of a mod that is not there is
 * enough. Here only that dimension is left out, and the rest stays as it was.
 */
public final class WorldRescue {
    private static final OctoLog LOG = OctoLog.of(WorldRescue.class);
    private static final String SETTINGS = "world_gen_settings.dat";
    /** Names that are never written into a world, or that nothing in it depends on. */
    private static final Set<String> UNUSED = Set.of("sound_event", "command_argument_type", "stat_type",
            "worldgen/configured_feature", "worldgen/placed_feature", "worldgen/configured_carver",
            "worldgen/template_pool", "worldgen/processor_list", "worldgen/noise", "worldgen/density_function",
            "worldgen/world_preset", "worldgen/flat_level_generator_preset", "worldgen/structure_set");

    private WorldRescue() {
    }

    @Asks("net/minecraft/world/level/storage/LevelStorageSource.getLevelDataAndDimensions("
            + "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
            + "Lcom/mojang/serialization/Dynamic;Lnet/minecraft/world/level/WorldDataConfiguration;"
            + "Lnet/minecraft/core/Registry;Lnet/minecraft/core/HolderLookup$Provider;)"
            + "Lnet/minecraft/world/level/storage/LevelDataAndDimensions;")
    public static Object opening(LevelStorageSource.LevelStorageAccess access, Dynamic<?> levelData,
            WorldDataConfiguration configuration, Registry<LevelStem> dimensions, HolderLookup.Provider registries) {
        try {
            WorldNames names = open(access.getLevelPath(LevelResource.ROOT));

            if (names != null) {
                settle(names, registries, dimensions);
            }
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("what this world calls things could not be looked at: {}", Failures.describe(e));
        }

        return null;
    }

    /** @return {@code null} when the world guard is turned off */
    private static WorldNames open(Path world) {
        if (!WorldGuard.enabled()) {
            return null;
        }

        Map<String, String> mods = new TreeMap<>();
        OctoRuntime.get().loadedMods().forEach(mod -> mods.put(mod.id(), String.valueOf(mod.metadata().version())));
        return WorldNames.open(world, OctoRuntime.get().minecraftVersion(), mods);
    }

    private static void settle(WorldNames names, HolderLookup.Provider registries, Registry<LevelStem> dimensions) {
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            settle(names, registry.key(), registry.keySet());
        }

        registries.listRegistryKeys().filter(key -> !BuiltInRegistries.REGISTRY.containsKey(key.identifier()))
                .forEach(key -> dynamic(names, registries, key));
        Set<Identifier> levels = new HashSet<>(dimensions.keySet());
        levels.add(LevelStem.OVERWORLD.identifier());
        levels.add(LevelStem.NETHER.identifier());
        levels.add(LevelStem.END.identifier());
        names.settle("dimension", levels.stream().map(Identifier::toString).toList());
    }

    private static <T> void dynamic(WorldNames names, HolderLookup.Provider registries,
            ResourceKey<? extends Registry<? extends T>> key) {
        List<Identifier> ids = new ArrayList<>();
        registries.lookup(key).ifPresent(lookup -> lookup.listElementIds().forEach(id -> ids.add(id.identifier())));
        settle(names, key, ids);
    }

    private static void settle(WorldNames names, ResourceKey<?> registry, Iterable<Identifier> ids) {
        String name = Kept.name(registry.identifier());

        if (!UNUSED.contains(name) && !name.equals("dimension")) {
            List<String> all = new ArrayList<>();
            ids.forEach(id -> all.add(id.toString()));
            names.settle(name, all);
        }
    }

    /** A dimension that is called something else now has its land under the new name. */
    private static void moveDimensions(WorldNames names, LevelStorageSource.LevelStorageAccess access) {
        names.renamed("dimension").forEach((from, to) -> {
            if (Identifier.tryParse(to) == null || to.isEmpty()) {
                return;
            }

            Path was = access.getDimensionPath(level(from));
            Path is = access.getDimensionPath(level(to));

            if (Files.isDirectory(was) && !Files.exists(is)) {
                try {
                    Files.createDirectories(is.getParent());
                    Files.move(was, is);
                    names.tell("the land of " + from + " was moved to " + to);
                } catch (IOException e) {
                    LOG.warn("the land of {} could not be moved to {}: {}", from, to, e.toString());
                }
            }
        });
    }

    private static ResourceKey<Level> level(String id) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(id));
    }

    @Asks("net/minecraft/world/level/storage/LevelStorageSource.readExistingSavedData("
            + "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
            + "Lnet/minecraft/core/HolderGetter$Provider;Lnet/minecraft/world/level/saveddata/SavedDataType;)"
            + "Lcom/mojang/serialization/DataResult;")
    public static Object settings(LevelStorageSource.LevelStorageAccess access, HolderGetter.Provider registries,
            SavedDataType<?> type) {
        if (type != WorldGenSettings.TYPE) {
            return null;
        }

        Path file = type.id().withSuffix(".dat").resolveAgainst(access.getLevelPath(LevelResource.DATA));
        Path copy = access.getLevelPath(LevelResource.ROOT).resolve("octo").resolve(SETTINGS);

        for (Path from : List.of(file, copy)) {
            if (!Files.isRegularFile(from)) {
                continue;
            }

            try {
                CompoundTag read = NbtIo.readCompressed(from, NbtAccounter.unlimitedHeap());
                CompoundTag data = type.dataFixType().updateToCurrentVersion(DataFixers.getDataFixer(), read,
                        NbtUtils.getDataVersion(read, 1343)).getCompoundOrEmpty("data");
                WorldGenSettings settings = settings(data, registries);

                if (settings != null) {
                    if (from == copy) {
                        tell("this world's settings could not be read; the copy Octo Loader keeps was used");
                    }

                    return DataResult.success(settings);
                }
            } catch (IOException | RuntimeException e) {
                LOG.warn("{} cannot be read: {}", from, Failures.describe(e));
            }
        }

        return null;
    }

    private static WorldGenSettings settings(CompoundTag data, HolderGetter.Provider registries) {
        DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        Optional<WorldOptions> options = WorldOptions.CODEC.codec().parse(ops, data)
                .resultOrPartial(error -> LOG.warn("this world's seed cannot be read: {}", error));

        if (options.isEmpty()) {
            return null;
        }

        Map<ResourceKey<LevelStem>, LevelStem> dimensions = new LinkedHashMap<>();
        CompoundTag all = data.getCompoundOrEmpty("dimensions");

        for (String id : all.keySet()) {
            Identifier name = Identifier.tryParse(id);

            if (name == null) {
                continue;
            }

            DataResult<LevelStem> stem;

            try {
                stem = LevelStem.CODEC.parse(ops, all.get(id));
            } catch (RuntimeException e) {
                stem = DataResult.error(() -> Failures.describe(e));
            }

            stem.ifSuccess(read -> dimensions.put(ResourceKey.create(Registries.LEVEL_STEM, name), read));
            stem.ifError(error -> {
                LOG.debug("{}: {}", id, error.message());
                tell("the dimension " + id + " cannot be read now and is left out, until its mod is back; its land"
                        + " stays where it is");
            });
        }

        if (!dimensions.containsKey(LevelStem.OVERWORLD)) {
            WorldDimensions usual = registries.lookupOrThrow(Registries.WORLD_PRESET)
                    .getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions();
            usual.dimensions().forEach(dimensions::putIfAbsent);
            tell("the settings of the overworld cannot be read; it goes on as a usual one, with the same seed");
        }

        return new WorldGenSettings(options.get(), new WorldDimensions(dimensions));
    }

    /** Once the world is backed up, and before any of its land is read; a new one is first heard of here. */
    @Asks("net/minecraft/server/MinecraftServer.createLevels()V")
    public static Object creating(MinecraftServer server) {
        try {
            WorldNames names = open(server.getWorldPath(LevelResource.ROOT));

            if (names != null && !names.isSettled()) {
                settle(names, server.registryAccess(), server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM));
            }

            if (names != null) {
                moveDimensions(names, Hidden.read(MinecraftServer.class, "storageSource", server));
            }
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("what this world calls things could not be looked at: {}", Failures.describe(e));
        }

        return null;
    }

    /** Once every dimension is there, the names it has now are the ones it will be known by. */
    @Asks(value = "net/minecraft/server/MinecraftServer.loadLevel()V", after = true)
    public static void opened(MinecraftServer server) {
        try {
            WorldNames names = WorldNames.current();

            if (names != null) {
                names.save();
                keepSettings(server, names);
            }
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("what this world calls things could not be written down: {}", Failures.describe(e));
        }
    }

    @Asks(value = "net/minecraft/server/MinecraftServer.stopServer()V", after = true)
    public static void closed(MinecraftServer server) {
        WorldNames names = WorldNames.current();

        if (names != null) {
            keepSettings(server, names);
        }

        WorldNames.close();
        Kept.forget();
    }

    private static void keepSettings(MinecraftServer server, WorldNames names) {
        Path file = server.getWorldPath(LevelResource.DATA).resolve("minecraft").resolve(SETTINGS);

        if (Files.isRegularFile(file)) {
            try {
                Files.createDirectories(names.folder());
                Files.copy(file, names.folder().resolve(SETTINGS), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOG.debug("{}: {}", file, e.toString());
            }
        }
    }

    /**
     * A player who was in a dimension that is not there is put where new
     * players are, not at the same place in another world: that may be inside
     * a mountain, or above nothing.
     */
    @Asks(value = "net/minecraft/server/players/PlayerList.loadPlayerData(Lnet/minecraft/server/players/NameAndId;)"
            + "Ljava/util/Optional;", after = true)
    public static Optional<CompoundTag> player(PlayerList players, NameAndId who, Optional<CompoundTag> loaded) {
        if (loaded.isEmpty()) {
            return loaded;
        }

        CompoundTag tag = loaded.get();
        String dimension = tag.getStringOr("Dimension", "");
        Identifier id = Identifier.tryParse(dimension);

        if (dimension.isEmpty() || id == null
                || players.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id)) != null) {
            return loaded;
        }

        WorldNames names = WorldNames.current();
        String now = names == null ? null : names.now("dimension", dimension);

        if (now != null && players.getServer().getLevel(level(now)) != null) {
            tag.putString("Dimension", now);
        } else {
            tag.remove("Dimension");
            tag.remove("Pos");
            tell(who.name() + " was in " + dimension + ", which is not there, and is where this world starts instead");
        }

        return loaded;
    }

    /** What the game or a mod keeps beside a world, before it is started anew for not being readable. */
    @Asks(value = "net/minecraft/world/level/storage/SavedDataStorage.readSavedData("
            + "Lnet/minecraft/world/level/saveddata/SavedDataType;)"
            + "Lnet/minecraft/world/level/saveddata/SavedData;", after = true)
    public static SavedData data(SavedDataStorage storage, SavedDataType<?> type, SavedData read) {
        WorldNames names = WorldNames.current();

        if (read != null || names == null) {
            return read;
        }

        try {
            Path file = Hidden.call(SavedDataStorage.class, "getDataFile", storage, type.id());

            if (Files.isRegularFile(file)) {
                Path kept = names.folder().resolve("lost").resolve("data")
                        .resolve(type.id().toString().replace(':', '_').replace('/', '_') + "-"
                                + System.currentTimeMillis() + ".dat");
                Files.createDirectories(kept.getParent());
                Files.copy(file, kept);
                names.tell("what " + type.id() + " keeps in this world cannot be read and is started anew; the old is"
                        + " in " + names.folder().relativize(kept));
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("{}: {}", type.id(), e.toString());
        }

        return read;
    }

    private static void tell(String what) {
        WorldNames names = WorldNames.current();

        if (names != null) {
            names.tell(what);
        } else {
            LOG.warn("{}", what);
        }
    }
}
