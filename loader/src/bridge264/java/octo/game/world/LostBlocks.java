package octo.game.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The blocks of a chunk that are not there any more: called by their new name
 * when they have one, taken out and kept when they have not, and put back once
 * they are there again, where nothing else was built meanwhile.
 */
public final class LostBlocks {
    private static final OctoLog LOG = OctoLog.of(LostBlocks.class);
    private static final String KIND = "blocks";
    private static final int CELLS = 16 * 16 * 16;
    private static final Set<String> AIR = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air",
            "minecraft:water");
    /** The chunks that are not what their file says, and are to be saved. */
    private static final Set<Object> CHANGED = ConcurrentHashMap.newKeySet();

    private record Place(Object dimension, long pos) {
    }

    private LostBlocks() {
    }

    @Asks("net/minecraft/world/level/chunk/storage/SerializableChunkData.parse("
            + "Lnet/minecraft/world/level/LevelHeightAccessor;"
            + "Lnet/minecraft/world/level/chunk/PalettedContainerFactory;Lnet/minecraft/nbt/CompoundTag;)"
            + "Lnet/minecraft/world/level/chunk/storage/SerializableChunkData;")
    public static Object parse(LevelHeightAccessor height, PalettedContainerFactory factory, CompoundTag chunk) {
        WorldNames names = WorldNames.current();

        if (names != null && height instanceof ServerLevel level) {
            try {
                tidy(names, level, chunk);
            } catch (IOException | RuntimeException e) {
                LOG.warn("a chunk of {} could not be looked through: {}", level.dimension().identifier(),
                        Failures.describe(e));
            }
        }

        return null;
    }

    @Asks(value = "net/minecraft/world/level/chunk/storage/SerializableChunkData.read("
            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/ai/village/poi/PoiManager;"
            + "Lnet/minecraft/world/level/chunk/storage/RegionStorageInfo;Lnet/minecraft/world/level/ChunkPos;)"
            + "Lnet/minecraft/world/level/chunk/ProtoChunk;", after = true)
    public static ProtoChunk read(SerializableChunkData data, ServerLevel level, PoiManager places,
            RegionStorageInfo info, ChunkPos pos, ProtoChunk chunk) {
        if (!CHANGED.isEmpty() && CHANGED.remove(new Place(level.dimension(), pos.pack()))) {
            chunk.markUnsaved();
        }

        return chunk;
    }

    private static void tidy(WorldNames names, ServerLevel level, CompoundTag chunk) throws IOException {
        ChunkPos pos = new ChunkPos(chunk.getIntOr("xPos", 0), chunk.getIntOr("zPos", 0));
        CompoundTag kept = Kept.read(names, level.dimension(), pos, KIND);
        Map<Integer, CompoundTag> lost = new LinkedHashMap<>();
        List<CompoundTag> things = new ArrayList<>();
        boolean changed = names(names, chunk);

        for (Tag each : chunk.getListOrEmpty("sections")) {
            if (each instanceof CompoundTag section) {
                changed |= takeOut(names, section, lost);
            }
        }

        boolean back = false;

        if (kept != null) {
            back = putBack(names, chunk, kept, lost, things);
        }

        ListTag blockEntities = chunk.getListOrEmpty("block_entities");

        for (int i = blockEntities.size() - 1; i >= 0; i--) {
            CompoundTag thing = blockEntities.getCompoundOrEmpty(i);
            String id = thing.getStringOr("id", "");

            if (lost.containsKey(at(thing)) || !id.isEmpty() && names.now("block_entity_type", id) == null) {
                if (!names.isLetGo(id)) {
                    things.add(thing);
                }

                blockEntities.remove(i);
                changed = true;
            }
        }

        if (!lost.isEmpty() || !things.isEmpty()) {
            Kept.write(names, level.dimension(), pos, KIND, pack(lost, things, chunk));
        } else if (back) {
            Kept.done(names, level.dimension(), pos, KIND);
        }

        if (changed || back) {
            chunk.putBoolean("isLightOn", false);
            chunk.remove("Heightmaps");
            CHANGED.add(new Place(level.dimension(), pos.pack()));
        }
    }

    /** What is due to happen to blocks that are gone, and the structures that are called something else. */
    private static boolean names(WorldNames names, CompoundTag chunk) {
        boolean changed = false;

        for (String ticks : List.of("block_ticks", "fluid_ticks")) {
            ListTag all = chunk.getListOrEmpty(ticks);

            for (int i = all.size() - 1; i >= 0; i--) {
                CompoundTag tick = all.getCompoundOrEmpty(i);
                String id = tick.getStringOr("i", "");
                String registry = ticks.startsWith("block") ? "block" : "fluid";

                if (id.isEmpty() || names.has(registry, id)) {
                    continue;
                }

                String now = names.now(registry, id);

                if (now == null) {
                    all.remove(i);
                } else {
                    tick.putString("i", now);
                }

                changed = true;
            }
        }

        CompoundTag structures = chunk.getCompoundOrEmpty("structures");

        for (String part : List.of("starts", "References")) {
            CompoundTag all = structures.getCompoundOrEmpty(part);

            for (String id : List.copyOf(all.keySet())) {
                String now = names.has("worldgen/structure", id) ? null : names.now("worldgen/structure", id);

                if (now != null && !all.contains(now)) {
                    Tag structure = all.get(id);

                    if (structure instanceof CompoundTag start && start.getStringOr("id", "").equals(id)) {
                        start.putString("id", now);
                    }

                    all.remove(id);
                    all.put(now, structure);
                    changed = true;
                }
            }
        }

        return changed;
    }

    private static boolean takeOut(WorldNames names, CompoundTag section, Map<Integer, CompoundTag> lost) {
        CompoundTag states = section.getCompoundOrEmpty("block_states");
        ListTag palette = states.getListOrEmpty("palette");
        BitSet gone = new BitSet();
        boolean changed = false;

        for (int i = 0; i < palette.size(); i++) {
            String id = id(palette.get(i));

            if (id.isEmpty() || names.has("block", id)) {
                continue;
            }

            CompoundTag state = state(palette.get(i));
            palette.set(i, state);

            String now = names.now("block", id);
            changed = true;

            if (now != null) {
                state.putString("id", now);
            } else {
                gone.set(i);
            }
        }

        if (!gone.isEmpty()) {
            int[] cells = cells(states, palette.size());
            int y = section.getByteOr("Y", (byte) 0);

            for (int cell = 0; cell < CELLS; cell++) {
                CompoundTag state = gone.get(cells[cell]) ? palette.getCompoundOrEmpty(cells[cell]) : null;

                if (state != null && !names.isLetGo(state.getStringOr("id", ""))) {
                    lost.put(y * CELLS + cell, state);
                }
            }

            gone.stream().forEach(i -> {
                CompoundTag state = palette.getCompoundOrEmpty(i);
                String id = state.getStringOr("id", "");
                names.tell("block " + id + " is not there any more: each is taken out" + (names.isLetGo(id) ? ""
                        : ", and kept in octo/lost until it is back"));
                CompoundTag instead = new CompoundTag();
                instead.putString("id", state.getCompoundOrEmpty("properties").getStringOr("waterlogged", "")
                        .equals("true") ? "minecraft:water" : "minecraft:air");
                palette.set(i, instead);
            });
        }

        return changed;
    }

    /** @return whether anything could be put back; what could not is in {@code lost} and {@code things} after */
    private static boolean putBack(WorldNames names, CompoundTag chunk, CompoundTag kept,
            Map<Integer, CompoundTag> lost, List<CompoundTag> things) {
        Map<Integer, CompoundTag> back = new HashMap<>();

        for (Tag each : kept.getListOrEmpty("blocks")) {
            CompoundTag entry = (CompoundTag) each;
            CompoundTag state = entry.getCompoundOrEmpty("state");
            String now = names.now("block", state.getStringOr("id", ""));

            for (int at : entry.getIntArray("at").orElse(new int[0])) {
                if (now == null) {
                    lost.putIfAbsent(at, state);
                } else {
                    CompoundTag renamed = state.copy();
                    renamed.putString("id", now);
                    back.put(at, renamed);
                }
            }
        }

        Set<Integer> placed = new HashSet<>();

        for (Tag each : chunk.getListOrEmpty("sections")) {
            if (each instanceof CompoundTag section && !back.isEmpty()) {
                placeIn(section, back, placed);
            }
        }

        ListTag blockEntities = chunk.getListOrEmpty("block_entities");
        Set<Integer> taken = new HashSet<>();
        blockEntities.forEach(thing -> taken.add(at((CompoundTag) thing)));
        boolean changed = !back.isEmpty();

        for (Tag each : kept.getListOrEmpty("block_entities")) {
            CompoundTag thing = (CompoundTag) each;
            int at = at(thing);

            if (lost.containsKey(at) || names.now("block_entity_type", thing.getStringOr("id", "")) == null) {
                things.add(thing);
            } else {
                changed = true;

                if ((placed.contains(at) || !back.containsKey(at)) && taken.add(at)) {
                    blockEntities.add(thing);
                }
            }
        }

        chunk.put("block_entities", blockEntities);

        if (!placed.isEmpty()) {
            names.tell("blocks that were kept in octo/lost are back where they were, chunk by chunk");
        }

        return changed;
    }

    private static void placeIn(CompoundTag section, Map<Integer, CompoundTag> back, Set<Integer> placed) {
        int base = section.getByteOr("Y", (byte) 0) * CELLS;
        CompoundTag states = section.getCompound("block_states").orElse(null);

        if (states == null) {
            return;
        }

        ListTag palette = states.getListOrEmpty("palette");
        int[] cells = null;

        for (Map.Entry<Integer, CompoundTag> entry : back.entrySet()) {
            int cell = entry.getKey() - base;

            if (cell < 0 || cell >= CELLS) {
                continue;
            }

            if (cells == null) {
                cells = cells(states, palette.size());
            }

            if (AIR.contains(id(palette.get(cells[cell])))) {
                int index = palette.indexOf(entry.getValue());

                if (index < 0) {
                    index = palette.size();
                    palette.add(entry.getValue());
                }

                cells[cell] = index;
                placed.add(entry.getKey());
            }
        }

        if (cells != null && palette.size() > 1) {
            states.putLongArray("data", new SimpleBitStorage(bits(palette.size()), CELLS, cells).getRaw());
        }
    }

    /** A block in its usual state is saved as its name alone. */
    private static String id(Tag state) {
        return state instanceof CompoundTag all ? all.getStringOr("id", "") : state.asString().orElse("");
    }

    private static CompoundTag state(Tag state) {
        if (state instanceof CompoundTag all) {
            return all;
        }

        CompoundTag all = new CompoundTag();
        all.putString("id", id(state));
        return all;
    }

    private static int[] cells(CompoundTag states, int names) {
        int[] cells = new int[CELLS];

        if (names > 1) {
            new SimpleBitStorage(bits(names), CELLS, states.getLongArray("data").orElseThrow()).unpack(cells);
        }

        return cells;
    }

    private static int bits(int names) {
        return Math.max(4, Mth.ceillog2(names));
    }

    /** Where in its chunk a block entity is, as its block is counted. */
    private static int at(CompoundTag thing) {
        int y = thing.getIntOr("y", 0);
        return (y >> 4) * CELLS + ((y & 15) << 8 | (thing.getIntOr("z", 0) & 15) << 4 | thing.getIntOr("x", 0) & 15);
    }

    private static CompoundTag pack(Map<Integer, CompoundTag> lost, List<CompoundTag> things, CompoundTag chunk) {
        Map<CompoundTag, List<Integer>> places = new LinkedHashMap<>();
        lost.forEach((at, state) -> places.computeIfAbsent(state, key -> new ArrayList<>()).add(at));
        ListTag blocks = new ListTag();
        places.forEach((state, at) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("state", state);
            entry.putIntArray("at", at.stream().mapToInt(Integer::intValue).toArray());
            blocks.add(entry);
        });
        ListTag entities = new ListTag();
        entities.addAll(things);
        CompoundTag out = new CompoundTag();
        out.putInt("DataVersion", chunk.getIntOr("DataVersion", 0));
        out.put("blocks", blocks);
        out.put("block_entities", entities);
        return out;
    }

    /**
     * A chunk that cannot be read at all is made anew by the game, which then
     * saves the new one over it: the old is set aside first. And it is made
     * anew whatever is wrong with it, where the game stopped for some.
     */
    @Asks(value = "net/minecraft/server/level/ChunkMap.handleChunkLoadFailure(Ljava/lang/Throwable;"
            + "Lnet/minecraft/world/level/ChunkPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;", changes = 1)
    public static Throwable failed(ChunkMap chunks, Throwable failure, ChunkPos pos) {
        Throwable cause = Failures.unwrap(failure);
        WorldNames names = WorldNames.current();

        if (names != null) {
            ServerLevel level = Hidden.read(ChunkMap.class, "level", chunks);
            LOG.error("the chunk at {} in {} cannot be loaded and is made anew", pos, level.dimension().identifier(),
                    cause);
            chunks.read(pos).thenAccept(read -> read.ifPresent(tag -> {
                try {
                    Kept.write(names, level.dimension(), pos, "broken", tag);
                    names.tell("the chunk " + pos + " of " + level.dimension().identifier() + " could not be loaded"
                            + " and was made anew; the old one is kept in octo/lost");
                } catch (IOException e) {
                    LOG.warn("the chunk at {} could not be kept: {}", pos, e.toString());
                }
            }));
        }

        for (Throwable each = failure; each != null && each != each.getCause(); each = each.getCause()) {
            if (Failures.isFatal(each)) {
                return failure;
            }
        }

        return new IllegalStateException(Failures.describe(cause), new RuntimeException(cause));
    }
}
