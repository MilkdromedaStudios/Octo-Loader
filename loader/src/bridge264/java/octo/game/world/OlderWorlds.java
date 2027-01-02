package octo.game.world;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.fixes.References;
import studios.milkdromeda.octo.bridge.WorldDataMigration;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.List;
import java.util.Set;

/**
 * What mods left in a world an older Minecraft saved.
 *
 * <p>The game brings such a world up to date by a description of everything in
 * it, and mods' things are not described. One mob of a mod in a chunk kept
 * every mob there as it was, the game's own included: zombies lost what they
 * held. And what mods' mobs and machines hold stayed written the old way, which
 * nothing reads any more.
 */
public final class OlderWorlds {
    private static final OctoLog LOG = OctoLog.of(OlderWorlds.class);
    private static final ThreadLocal<Boolean> ASKING = ThreadLocal.withInitial(() -> false);
    /** Mobs of the game with nothing of their own, upgraded in the name of a mod's. */
    private static final String MOB = "minecraft:silverfish";
    private static final String THING = "minecraft:evoker_fangs";
    private static final String NAME = "octo:id";
    /** Kept by mobs in a form of their own, which the game's upgrade reads. */
    private static final Set<String> HELD = Set.of("HandItems", "ArmorItems", "equipment", "Passengers");
    private static final int DEEPEST = 24;

    private OlderWorlds() {
    }

    @Asks("net/minecraft/util/datafix/DataFixTypes.update(Lcom/mojang/datafixers/DataFixer;"
            + "Lnet/minecraft/nbt/CompoundTag;II)Lnet/minecraft/nbt/CompoundTag;")
    public static CompoundTag update(DataFixTypes type, DataFixer fixer, CompoundTag tag, int from, int to) {
        if (from >= to || ASKING.get() || Boolean.FALSE.toString().equals(System.getProperty("octo.worldGuard"))) {
            return null;
        }

        Upgrade upgrade = new Upgrade(fixer, from, to);

        return switch (type) {
            case ENTITY_CHUNK -> upgrade.entities(tag);
            case CHUNK -> upgrade.chunk(tag);
            case PLAYER -> upgrade.player(tag);
            // What mods keep beside a world is read as this, SavedDataFactories says so.
            case SAVED_DATA_COMMAND_STORAGE -> upgrade.kept(tag);
            default -> null;
        };
    }

    private record Upgrade(DataFixer fixer, int from, int to) {
        private CompoundTag games(DataFixTypes type, CompoundTag tag) {
            ASKING.set(true);

            try {
                return type.update(this.fixer, tag, this.from, this.to);
            } finally {
                ASKING.set(false);
            }
        }

        private CompoundTag entities(CompoundTag chunk) {
            ListTag entities = chunk.getListOrEmpty("Entities");

            if (entities.stream().noneMatch(entity -> entity instanceof CompoundTag tag && modded(tag))) {
                return null;
            }

            ListTag all = new ListTag();
            CompoundTag rest = null;

            for (Tag each : entities) {
                CompoundTag entity = (CompoundTag) each.copy();
                name(entity);
                CompoundTag alone = chunk.copy();
                ListTag only = new ListTag();
                only.add(entity);
                alone.put("Entities", only);

                try {
                    CompoundTag done = games(DataFixTypes.ENTITY_CHUNK, alone);
                    entity = (CompoundTag) done.getListOrEmpty("Entities").getFirst();
                    rest = done;
                } catch (RuntimeException | StackOverflowError e) {
                    LOG.warn("a {} from an older Minecraft is kept as it was: {}", entity.getStringOr("id", "mob"),
                            Failures.describe(e));
                }

                unname(entity, (CompoundTag) each);
                all.add(entity);
            }

            CompoundTag done = rest == null ? chunk.copy() : rest;
            done.put("Entities", all);
            return done;
        }

        private static boolean modded(CompoundTag entity) {
            return foreign(entity.getStringOr("id", "")) || entity.getListOrEmpty("Passengers").stream()
                    .anyMatch(rider -> rider instanceof CompoundTag tag && modded(tag));
        }

        private static void name(CompoundTag entity) {
            String id = entity.getStringOr("id", "");

            if (foreign(id)) {
                entity.putString(NAME, id);
                entity.putString("id", entity.contains("Health") ? MOB : THING);
            }

            for (Tag rider : entity.getListOrEmpty("Passengers")) {
                if (rider instanceof CompoundTag tag) {
                    name(tag);
                }
            }
        }

        /** Its own name again, and whatever the upgrade did not touch looked through for items. */
        private void unname(CompoundTag entity, CompoundTag before) {
            String id = entity.getStringOr(NAME, "");

            if (!id.isEmpty()) {
                entity.remove(NAME);
                entity.putString("id", id);

                for (String key : List.copyOf(entity.keySet())) {
                    if (!HELD.contains(key) && entity.get(key).equals(before.get(key))) {
                        entity.put(key, now(entity.get(key), 0));
                    }
                }
            }

            ListTag riders = entity.getListOrEmpty("Passengers");
            ListTag were = before.getListOrEmpty("Passengers");

            for (int i = 0; i < Math.min(riders.size(), were.size()); i++) {
                if (riders.get(i) instanceof CompoundTag rider && were.get(i) instanceof CompoundTag was) {
                    unname(rider, was);
                }
            }
        }

        private CompoundTag chunk(CompoundTag tag) {
            CompoundTag done = games(DataFixTypes.CHUNK, tag);
            ListTag machines = done.getListOrEmpty("block_entities");

            for (int i = 0; i < machines.size(); i++) {
                if (machines.get(i) instanceof CompoundTag machine && foreign(machine.getStringOr("id", ""))) {
                    machines.set(i, parts(machine, 0));
                }
            }

            CompoundTag starts = done.getCompoundOrEmpty("structures").getCompoundOrEmpty("starts");

            for (String structure : starts.keySet()) {
                ListTag pieces = starts.getCompoundOrEmpty(structure).getListOrEmpty("Children");

                for (int i = 0; i < pieces.size(); i++) {
                    if (pieces.get(i) instanceof CompoundTag piece && foreign(piece.getStringOr("id", ""))) {
                        pieces.set(i, parts(piece, 0));
                    }
                }
            }

            return done;
        }

        /** A mod's data beside the world: Create's trains, with whatever they carry. */
        private CompoundTag kept(CompoundTag tag) {
            CompoundTag done = games(DataFixTypes.SAVED_DATA_COMMAND_STORAGE, tag);

            // Commands' own storage is as its map's maker wrote it.
            if (done.get("data") instanceof CompoundTag data && !data.contains("contents")) {
                done.put("data", parts(data, 0));
            }

            return done;
        }

        /** What mods added to a player goes by names of their own, or their loader's. */
        private CompoundTag player(CompoundTag tag) {
            CompoundTag done = games(DataFixTypes.PLAYER, tag);

            for (String key : List.copyOf(done.keySet())) {
                if (key.contains(":") || key.startsWith("Forge") || key.startsWith("NeoForge")
                        || key.startsWith("cardinal_")) {
                    done.put(key, now(done.get(key), 0));
                }
            }

            return done;
        }

        /** The same with every item, and every block, in it written as it is now. */
        private Tag now(Tag tag, int depth) {
            if (depth > DEEPEST) {
                return tag;
            }

            if (tag instanceof ListTag list) {
                ListTag out = new ListTag();
                list.forEach(each -> out.add(now(each, depth + 1)));
                return out;
            }

            if (!(tag instanceof CompoundTag compound)) {
                return tag;
            }

            if (isItem(compound)) {
                CompoundTag item = (CompoundTag) fixed(References.ITEM_STACK, compound);
                item.getCompound("components").ifPresent(components -> components.getCompound("minecraft:custom_data")
                        .ifPresent(own -> components.put("minecraft:custom_data", now(own, depth + 1))));
                return item;
            }

            if (isBlock(compound)) {
                Tag block = fixed(References.BLOCK_STATE, compound);

                // One without properties may be written as its name alone, which mods do not look for.
                if (block instanceof StringTag name) {
                    CompoundTag out = new CompoundTag();
                    out.put("id", name);
                    return out;
                }

                return block;
            }

            return parts(compound, depth);
        }

        private CompoundTag parts(CompoundTag tag, int depth) {
            CompoundTag out = new CompoundTag();
            tag.forEach((key, value) -> {
                // One way of choosing a block lost its name: the block itself is written there.
                if (value instanceof CompoundTag way && way.contains("state")
                        && way.getStringOr("type", "").equals("minecraft:simple_state_provider")) {
                    out.put(key, now(way.get("state"), depth + 1));
                } else {
                    out.put(key, now(value, depth + 1));
                }
            });
            out.getString("type").map(WorldDataMigration::providerNow).ifPresent(type -> out.putString("type", type));
            return out;
        }

        private Tag fixed(DSL.TypeReference type, CompoundTag tag) {
            try {
                return this.fixer.update(type, new Dynamic<Tag>(NbtOps.INSTANCE, tag), this.from, this.to).getValue()
                        .copy();
            } catch (RuntimeException | StackOverflowError e) {
                LOG.debug("{} from an older Minecraft is kept as it was", tag, e);
                return tag.copy();
            }
        }

        private static boolean isBlock(CompoundTag tag) {
            return Identifier.tryParse(tag.getStringOr("Name", "")) != null && tag.getStringOr("Name", "").contains(":")
                    && (tag.size() == 1 || tag.size() == 2 && tag.get("Properties") instanceof CompoundTag);
        }

        private static boolean isItem(CompoundTag tag) {
            return tag.getStringOr("id", "").indexOf(':') > 0
                    && (tag.get("Count") instanceof NumericTag || tag.get("count") instanceof NumericTag);
        }

        private static boolean foreign(String id) {
            return id.indexOf(':') > 0 && !id.startsWith("minecraft:");
        }
    }
}
