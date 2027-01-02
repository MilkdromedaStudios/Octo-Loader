package octo.game.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The mobs and things of a mod that is not there, or that cannot be read: kept
 * beside the world, and there again once they can be.
 */
public final class LostEntities {
    private static final OctoLog LOG = OctoLog.of(LostEntities.class);
    private static final String KIND = "entities";

    private LostEntities() {
    }

    @Asks("net/minecraft/world/entity/EntityType.loadStaticEntity("
            + "Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/entity/EntitySpawnRequest;)Ljava/util/Optional;")
    public static Object load(ValueInput input, Level level, EntitySpawnRequest request) {
        WorldNames names = WorldNames.current();

        if (names == null || !(level instanceof ServerLevel server) || request.reason() != EntitySpawnReason.LOAD
                || !(input instanceof TagValueInput)) {
            return null;
        }

        String id = input.getStringOr("id", "");

        if (!id.isEmpty() && names.now("entity_type", id) == null) {
            if (names.isLetGo(id)) {
                return Optional.empty();
            }

            names.tell("entity " + id + " is not there any more: each is taken out, and kept in octo/lost until it is"
                    + " back");
            keep(names, server, input);
            return Optional.empty();
        }

        try {
            return EntityType.create(input, level, request);
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            names.tell("an entity " + id + " could not be loaded and is kept in octo/lost: " + Failures.describe(e));
            LOG.debug("{}", id, e);
            keep(names, server, input);
            return Optional.empty();
        }
    }

    private static void keep(WorldNames names, ServerLevel level, ValueInput input) {
        CompoundTag entity = Hidden.read(TagValueInput.class, "input", input);
        ListTag pos = entity.getListOrEmpty("Pos");
        ChunkPos chunk = new ChunkPos((int) Math.floor(pos.getDoubleOr(0, 0)) >> 4,
                (int) Math.floor(pos.getDoubleOr(2, 0)) >> 4);

        synchronized (LostEntities.class) {
            CompoundTag kept = Kept.read(names, level.dimension(), chunk, KIND);
            ListTag all = kept == null ? new ListTag() : kept.getListOrEmpty("entities");
            Tag uuid = entity.get("UUID");
            all.removeIf(other -> uuid != null && uuid.equals(((CompoundTag) other).get("UUID")));
            all.add(entity.copy());
            write(names, level, chunk, all);
        }
    }

    private static void write(WorldNames names, ServerLevel level, ChunkPos chunk, ListTag all) {
        try {
            CompoundTag out = new CompoundTag();
            out.put("entities", all);
            Kept.write(names, level.dimension(), chunk, KIND, out);
        } catch (IOException e) {
            LOG.warn("the entities at {} could not be kept: {}", chunk, e.toString());
        }
    }

    @Asks(value = "net/minecraft/world/level/chunk/storage/EntityStorage.loadEntities("
            + "Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;", after = true)
    public static CompletableFuture<ChunkEntities<Entity>> loaded(EntityStorage storage, ChunkPos pos,
            CompletableFuture<ChunkEntities<Entity>> loading) {
        WorldNames names = WorldNames.current();
        ServerLevel level = names == null ? null : Hidden.read(EntityStorage.class, "level", storage);

        if (names == null || Kept.read(names, level.dimension(), pos, KIND) == null) {
            return loading;
        }

        return loading.thenApply(loaded -> {
            try {
                return back(names, level, pos, loaded);
            } catch (IOException | RuntimeException e) {
                LOG.warn("the entities kept for {} could not be looked at: {}", pos, Failures.describe(e));
                return loaded;
            }
        });
    }

    private static ChunkEntities<Entity> back(WorldNames names, ServerLevel level, ChunkPos pos,
            ChunkEntities<Entity> loaded) throws IOException {
        CompoundTag kept;

        synchronized (LostEntities.class) {
            kept = Kept.read(names, level.dimension(), pos, KIND);
        }

        if (kept == null) {
            return loaded;
        }

        List<Entity> entities = new ArrayList<>(loaded.getEntities().toList());
        ListTag still = new ListTag();
        int before = entities.size();

        for (Tag each : kept.getListOrEmpty("entities")) {
            CompoundTag tag = (CompoundTag) each;
            Entity entity = names.now("entity_type", tag.getStringOr("id", "")) == null ? null
                    : EntityType.loadEntityRecursive(tag, level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false),
                            EntityProcessor.NOP);

            if (entity == null) {
                still.add(tag);
            } else if (entities.stream().noneMatch(other -> other.getUUID().equals(entity.getUUID()))) {
                entity.getSelfAndPassengers().forEach(entities::add);
            }
        }

        if (entities.size() == before) {
            return loaded;
        }

        names.tell("entities that were kept in octo/lost are back where they were");

        synchronized (LostEntities.class) {
            if (still.isEmpty()) {
                Kept.done(names, level.dimension(), pos, KIND);
            } else {
                write(names, level, pos, still);
            }
        }

        return new ChunkEntities<>(pos, entities);
    }
}
