package octo.game.client.assets;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import studios.milkdromeda.octo.util.OctoLog;

import java.io.Reader;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the mods' model files ask for, read once for each time the game loads
 * its resources: the textures, the models they build on, and the blocks that
 * have nothing that says how they look.
 *
 * <p>The game lets go of the whole of what it cannot answer, and draws black
 * and purple. Here each such thing is given the nearest there is: a texture
 * from wherever it lies, a shape of the block's own texture, or what is now
 * called nearly the same.
 */
final class ModAssets {
    static final OctoLog LOG = OctoLog.of(ModAssets.class);
    /** Where an item's texture goes among the blocks', for a block that is drawn with one. */
    private static final String AMONG_BLOCKS = "block/octo/";

    /**
     * One model file: what it builds on, its own textures by slot, and the
     * models it is drawn as where it is held otherwise, by where.
     */
    record File(Identifier parent, Map<String, Identifier> textures, boolean overrides,
            Map<String, JsonObject> perspectives) {
    }

    private static WeakReference<ResourceManager> from = new WeakReference<>(null);
    private static ModAssets last;

    private final WeakReference<ResourceManager> manager;
    final Map<Identifier, File> models;
    /** Textures to put among the blocks' besides the ones the game finds: as what, and which. */
    final Map<Identifier, Identifier> amongBlocks = new HashMap<>();
    /** Blocks with no word on how they look, but a texture called what they are. */
    final Map<Identifier, Identifier> cubes = new HashMap<>();

    private ModAssets(ResourceManager manager) {
        this.manager = new WeakReference<>(manager);
        Map<Identifier, File> read = new ConcurrentHashMap<>();
        manager.listResources("models", id -> isMods(id) && id.getPath().endsWith(".json")).entrySet().parallelStream()
                .forEach(entry -> {
                    String path = entry.getKey().getPath();
                    File file = read(entry.getValue());

                    if (file != null) {
                        read.put(entry.getKey().withPath(path.substring("models/".length(), path.length() - 5)), file);
                    }
                });
        models = read;
        Set<Identifier> asked = new HashSet<>();

        models.forEach((id, file) -> {
            for (Identifier texture : file.textures().values()) {
                if (texture.getPath().startsWith("item/")) {
                    if (!id.getPath().startsWith("item/")) {
                        amongBlocks.put(amongBlocks(texture), texture);
                    }
                } else if (!texture.getPath().startsWith("block/")) {
                    asked.add(texture);
                }
            }
        });

        for (Identifier texture : asked) {
            if (has(manager, "textures/", texture, ".png")) {
                amongBlocks.put(texture, texture);
            }
        }

        amongBlocks.values().removeIf(texture -> !has(manager, "textures/", texture, ".png"));

        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);

            if (isMods(id) && block.defaultBlockState().getRenderShape() == RenderShape.MODEL
                    && !has(manager, "blockstates/", id, ".json")
                    && !models.containsKey(id.withPrefix("block/"))
                    && has(manager, "textures/block/", id, ".png")) {
                cubes.put(cube(id), id.withPrefix("block/"));
            }
        }
    }

    static synchronized ModAssets of(ResourceManager manager) {
        if (from.get() != manager) {
            last = new ModAssets(manager);
            from = new WeakReference<>(manager);
        }

        return last;
    }

    ResourceManager manager() {
        return manager.get();
    }

    static boolean isMods(Identifier id) {
        return !id.getNamespace().equals("minecraft");
    }

    static Identifier amongBlocks(Identifier texture) {
        return texture.withPrefix(AMONG_BLOCKS);
    }

    /** The model made for a block of nothing but its texture. */
    static Identifier cube(Identifier block) {
        return block.withPrefix("octo/cube/");
    }

    static boolean has(ResourceManager manager, String prefix, Identifier id, String suffix) {
        return manager.getResource(id.withPath(path -> prefix + path + suffix)).isPresent();
    }

    static JsonObject json(Resource resource) {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader) instanceof JsonObject object ? object : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static File read(Resource resource) {
        JsonObject json = json(resource);

        if (json == null) {
            return null;
        }

        Map<String, Identifier> textures = new HashMap<>();
        Map<String, JsonObject> perspectives = new HashMap<>();
        collect(json.get("base") instanceof JsonObject base ? base : json, textures);

        if (json.get("perspectives") instanceof JsonObject ways) {
            ways.entrySet().forEach(way -> {
                if (way.getValue() instanceof JsonObject model) {
                    perspectives.put(way.getKey(), model);
                }
            });
        }

        return new File(json.get("parent") instanceof JsonElement parent && parent.isJsonPrimitive()
                ? Identifier.tryParse(parent.getAsString()) : null, textures, json.has("overrides"), perspectives);
    }

    /** The model made of one of the ways a model is held. */
    static Identifier held(Identifier model, String way) {
        return model.withPrefix("octo/held/" + way + "/");
    }

    /** Its textures, and those of the parts a mod's own kind of model is made of. */
    private static void collect(JsonObject json, Map<String, Identifier> textures) {
        if (json.get("textures") instanceof JsonObject slots) {
            slots.entrySet().forEach(slot -> {
                JsonElement value = slot.getValue() instanceof JsonObject full ? full.get("sprite") : slot.getValue();

                if (value != null && value.isJsonPrimitive() && !value.getAsString().startsWith("#")) {
                    Identifier id = Identifier.tryParse(value.getAsString());

                    if (id != null) {
                        textures.put(slot.getKey(), id);
                    }
                }
            });
        }

        if (json.get("children") instanceof JsonObject children) {
            children.entrySet().forEach(child -> {
                if (child.getValue() instanceof JsonObject part) {
                    Map<String, Identifier> own = new HashMap<>();
                    collect(part, own);
                    own.forEach((slot, id) -> textures.put(child.getKey() + "/" + slot, id));
                }
            });
        }
    }

    /**
     * What there is now that is likest to something asked for: the same name
     * in a folder that was called otherwise, or the name nearest to it.
     */
    static Identifier nearest(Identifier asked, Collection<Identifier> there) {
        String path = asked.getPath();

        if (path.startsWith("items/") || path.startsWith("blocks/")) {
            Identifier now = asked.withPath(path.replaceFirst("s/", "/"));

            if (there.contains(now)) {
                return now;
            }

            asked = now;
        }

        String name = path.substring(path.lastIndexOf('/') + 1);
        List<String> names = new ArrayList<>();
        Identifier same = null;

        for (Identifier id : there) {
            if (!id.getNamespace().equals(asked.getNamespace())) {
                continue;
            }

            if (id.getPath().substring(id.getPath().lastIndexOf('/') + 1).equals(name)
                    && (same == null || id.compareTo(same) < 0)) {
                same = id;
            }

            names.add(id.toString());
        }

        if (same != null) {
            return same;
        }

        var match = studios.milkdromeda.octo.world.NameMatcher.find(asked.toString(), names, any -> true);
        return match == null ? null : Identifier.parse(match.name());
    }
}
