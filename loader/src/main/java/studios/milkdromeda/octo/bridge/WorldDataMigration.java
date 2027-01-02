package studios.milkdromeda.octo.bridge;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * A mod's world data — biomes, features, noise, dimensions — as it was written
 * for 1.20 and 1.21, in the format Minecraft 26.4 reads.
 *
 * <p>The game reads these files before it makes a world, and refuses every
 * world if one cannot be read. What changed is mostly where a thing is said:
 * a feature's settings are beside its type, a biome's sky is an attribute, a
 * block's id is its {@code id}, a density function's inputs are {@code left}
 * and {@code right}. None of that loses anything. What a mod adds of its own
 * — a feature type, a foliage placer — keeps the form the mod reads.
 */
public final class WorldDataMigration {
    private static final String MINECRAFT = "minecraft:";

    /** Where each kind of data is kept now, by where it was. */
    private static final Map<String, String> MOVED = Map.of(
            "worldgen/configured_feature", "worldgen/feature",
            "worldgen/configured_carver", "worldgen/carver");

    /** Features the game has since named otherwise. */
    private static final Map<String, String> FEATURES = Map.of(
            "minecraft:single_piece_of_grass", "minecraft:grass",
            "minecraft:patch_grass", "minecraft:grass",
            "minecraft:patch_tall_grass", "minecraft:tall_grass",
            "minecraft:patch_sunflower", "minecraft:sunflower");

    /** Blocks the game has since named otherwise. */
    static final Map<String, String> BLOCKS = Map.of(
            "minecraft:grass", "minecraft:short_grass",
            "minecraft:chain", "minecraft:iron_chain");

    /** Ways of choosing a block, which lost the rest of their names. */
    private static final Map<String, String> PROVIDERS = Map.of(
            "minecraft:weighted_state_provider", "minecraft:weighted",
            "minecraft:noise_provider", "minecraft:noise",
            "minecraft:noise_threshold_provider", "minecraft:noise_threshold",
            "minecraft:dual_noise_provider", "minecraft:dual_noise",
            "minecraft:rotated_block_provider", "minecraft:rotated",
            "minecraft:randomized_int_state_provider", "minecraft:randomized_int",
            "minecraft:rule_based_state_provider", "minecraft:rule_based");

    /** Features that scattered another about, which placements do now. */
    private static final Set<String> SCATTERED = Set.of("minecraft:random_patch", "minecraft:flower",
            "minecraft:no_bonemeal_flower");

    /** The sky each dimension type asked for, by the type's id: nothing in the type says so any more. */
    private static final Map<String, String> EFFECTS = new ConcurrentHashMap<>();

    private WorldDataMigration() {
    }

    /** What a way of choosing a block, or anything else with a type, is called now. */
    public static String providerNow(String type) {
        return PROVIDERS.getOrDefault(type, type);
    }

    /** Where data kept in {@code directory} before is kept now. */
    public static String directoryNow(String directory) {
        return MOVED.getOrDefault(directory, directory);
    }

    /** Where data the game looks for in {@code directory} was kept before, or the same. */
    public static String directoryBefore(String directory) {
        for (Map.Entry<String, String> moved : MOVED.entrySet()) {
            if (moved.getValue().equals(directory)) {
                return moved.getKey();
            }
        }

        return directory;
    }

    /** The {@code effects} the dimension type of this id was written with, or {@code null}. */
    public static String effectsOf(String dimensionType) {
        return EFFECTS.get(dimensionType);
    }

    /**
     * @param directory the registry's directory as it is now
     * @param id        the entry's id
     */
    public static JsonElement migrate(String directory, String id, JsonElement json) {
        JsonElement states = states(json);
        return switch (directory) {
            case "worldgen/feature" -> feature(states);
            case "worldgen/carver" -> inline(states);
            case "worldgen/placed_feature" -> nested(states);
            case "worldgen/biome" -> biome(states);
            case "worldgen/noise" -> noise(states);
            case "worldgen/noise_settings" -> noiseSettings(states);
            case "worldgen/density_function" -> density(states, 4, 8);
            case "dimension_type" -> dimensionType(states, id);
            case "dimension" -> dimension(states);
            case "trim_material" -> trimMaterial(states, id);
            case "damage_type", "jukebox_song", "enchantment", "banner_pattern", "chat_type", "trim_pattern",
                    "painting_variant", "instrument" -> json;
            default -> nested(states);
        };
    }

    // Blocks and fluids

    /** Every {@code {"Name": …, "Properties": …}} in the tree as {@code {"id": …, "properties": …}}. */
    private static JsonElement states(JsonElement element) {
        if (element instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(one -> out.add(states(one)));
            return out;
        }

        if (!(element instanceof JsonObject object)) {
            return element;
        }

        String name = string(object.get("Name"));

        if (name != null && (object.size() == 1 || object.size() == 2 && object.get("Properties") instanceof JsonObject)) {
            JsonObject out = new JsonObject();
            out.addProperty("id", BLOCKS.getOrDefault(namespaced(name), namespaced(name)));

            if (object.get("Properties") instanceof JsonObject properties && properties.size() > 0) {
                out.add("properties", properties);
            }

            return out;
        }

        JsonObject out = new JsonObject();
        object.entrySet().forEach(entry -> out.add(entry.getKey(), states(entry.getValue())));
        String type = string(out.get("type"));

        if (type == null) {
            return out;
        }

        type = namespaced(type);

        if (type.equals("minecraft:simple_state_provider") && out.has("state")) {
            return out.get("state");
        } else if (PROVIDERS.containsKey(type)) {
            out.addProperty("type", PROVIDERS.get(type));
        } else if (type.equals("minecraft:random_offset")) {
            out.addProperty("type", "minecraft:offset");
            out.add("x", out.get("xz_spread"));
            out.add("y", out.remove("y_spread"));
            out.add("z", out.remove("xz_spread"));
        }

        return out;
    }

    /** A spring's state is a fluid's: the falling and the flowing are states of one fluid now. */
    private static JsonElement fluid(JsonElement state) {
        if (!(state instanceof JsonObject object) || string(object.get("id")) == null) {
            return state;
        }

        String id = string(object.get("id"));

        if (!id.equals("minecraft:water") && !id.equals("minecraft:lava") && !id.equals("minecraft:flowing_water")
                && !id.equals("minecraft:flowing_lava")) {
            return state;
        }

        JsonObject before = object.get("properties") instanceof JsonObject properties ? properties : new JsonObject();
        boolean flowing = id.contains("flowing_");
        JsonObject properties = new JsonObject();
        properties.addProperty("level", before.has("level") ? string(before.get("level")) : "8");
        properties.addProperty("source", flowing ? "false" : "true");
        JsonObject out = new JsonObject();
        out.addProperty("id", id.replace("flowing_", ""));
        out.add("properties", properties);
        return out;
    }

    // Features

    /** A feature, its settings beside its type. */
    private static JsonElement feature(JsonElement element) {
        String named = string(element);

        if (named != null) {
            return new JsonPrimitive(FEATURES.getOrDefault(namespaced(named), named));
        }

        if (!(element instanceof JsonObject object) || string(object.get("type")) == null) {
            return nested(element);
        }

        String type = namespaced(string(object.get("type")));
        JsonObject config = object.get("config") instanceof JsonObject settings ? settings : null;

        if (config == null) {
            return nested(object);
        }

        if (!type.startsWith(MINECRAFT)) {
            // The mod's own, which reads its settings where it put them.
            JsonObject out = new JsonObject();
            out.addProperty("type", type);
            out.add("config", nested(config));
            return out;
        }

        if (SCATTERED.contains(type)) {
            return scattered(config);
        }

        JsonObject out = new JsonObject();
        out.addProperty("type", type);

        for (Map.Entry<String, JsonElement> entry : config.entrySet()) {
            out.add(entry.getKey(), nested(entry.getValue()));
        }

        if (type.equals("minecraft:tree")) {
            tree(out);
        } else if (type.equals("minecraft:spring_feature")) {
            out.add("state", fluid(out.get("state")));
        }

        return out;
    }

    /** What goes under a trunk is one provider: always, or only where trees cannot stand on what is there. */
    private static void tree(JsonObject tree) {
        JsonElement dirt = tree.remove("dirt_provider");
        JsonElement forced = tree.remove("force_dirt");

        if (tree.has("below_trunk_provider")) {
            return;
        }

        boolean always = forced instanceof JsonPrimitive flag && flag.getAsBoolean();
        tree.add("below_trunk_provider", always && dirt != null ? dirt
                : new JsonPrimitive("minecraft:soil_beneath_tree"));
    }

    /**
     * A patch, which placed its feature again and again about one spot. That is
     * placements' work now, so it is the choice of one feature, placed so.
     */
    private static JsonObject scattered(JsonObject config) {
        JsonObject placed = nested(config.get("feature")) instanceof JsonObject inner ? inner : new JsonObject();
        JsonArray placement = new JsonArray();
        JsonObject count = new JsonObject();
        count.addProperty("type", "minecraft:count");
        count.add("count", config.has("tries") ? config.get("tries") : new JsonPrimitive(128));
        placement.add(count);
        JsonObject offset = new JsonObject();
        offset.addProperty("type", "minecraft:offset");
        int wide = number(config.get("xz_spread"), 7);
        int high = number(config.get("y_spread"), 3);
        offset.add("x", about(wide));
        offset.add("y", about(high));
        offset.add("z", about(wide));
        placement.add(offset);

        if (placed.get("placement") instanceof JsonArray own) {
            placement.addAll(own);
        }

        JsonObject each = new JsonObject();
        each.add("feature", placed.get("feature"));
        each.add("placement", placement);
        JsonObject out = new JsonObject();
        out.addProperty("type", "minecraft:random_selector");
        out.add("features", new JsonArray());
        out.add("default", each);
        return out;
    }

    /** Likelier near than far, as the difference of two throws was. */
    private static JsonObject about(int spread) {
        JsonObject out = new JsonObject();
        out.addProperty("type", "minecraft:trapezoid");
        out.addProperty("min", -spread);
        out.addProperty("max", spread);
        out.addProperty("plateau", 0);
        return out;
    }

    /** Features written inside something else: in a placed feature, a selector, a structure. */
    private static JsonElement nested(JsonElement element) {
        if (element instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(one -> out.add(nested(one)));
            return out;
        }

        if (!(element instanceof JsonObject object)) {
            return element;
        }

        if (string(object.get("type")) != null && object.get("config") instanceof JsonObject && object.size() == 2) {
            return feature(object);
        }

        // A placed feature is the one thing that names a feature by this key
        // and has placements beside it; elsewhere the key names a placed one.
        boolean placed = object.get("placement") instanceof JsonArray && object.has("feature");
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            out.add(entry.getKey(), placed && entry.getKey().equals("feature") ? feature(entry.getValue())
                    : nested(entry.getValue()));
        }

        return out;
    }

    /** {@code {"type": …, "config": {…}}} with the settings beside the type. */
    private static JsonElement inline(JsonElement element) {
        if (!(element instanceof JsonObject object) || !(object.get("config") instanceof JsonObject config)
                || !String.valueOf(string(object.get("type"))).startsWith(MINECRAFT)) {
            return element;
        }

        JsonObject out = new JsonObject();
        out.add("type", object.get("type"));
        config.entrySet().forEach(entry -> out.add(entry.getKey(), entry.getValue()));
        return out;
    }

    // Noise

    /**
     * A noise's octaves. How strong each is was made even by a rule that has
     * changed, so the strength that rule gave is written down.
     */
    private static JsonElement noise(JsonElement element) {
        if (!(element instanceof JsonObject object) || !object.has("firstOctave")
                || !(object.get("amplitudes") instanceof JsonArray amplitudes) || amplitudes.isEmpty()) {
            return element;
        }

        double[] modifiers = new double[amplitudes.size()];

        for (int i = 0; i < modifiers.length; i++) {
            modifiers[i] = amplitudes.get(i).getAsDouble();
        }

        JsonObject out = new JsonObject();
        out.addProperty("base_octave", object.get("firstOctave").getAsInt());
        out.addProperty("octave_count", modifiers.length);
        out.addProperty("base_amplitude", strength(modifiers));
        out.add("amplitude_modifiers", amplitudes);
        return out;
    }

    /** The {@code base_amplitude} that makes a noise as strong as these amplitudes did. */
    static double strength(double[] amplitudes) {
        int count = amplitudes.length;
        double amplitude = Math.pow(0.5, -(count - 1)) / (Math.pow(0.5, -count) - 1.0);
        double sum = 0.0;
        double variance = 0.0;
        int first = Integer.MAX_VALUE;
        int last = Integer.MIN_VALUE;

        for (int i = 0; i < count; i++) {
            if (amplitudes[i] != 0.0) {
                double octave = Math.abs(amplitude * amplitudes[i]);
                double deviation = 0.2702247831245211 * octave;
                sum += octave;
                variance += deviation * deviation;
                first = Math.min(first, i);
                last = Math.max(last, i);
            }

            amplitude *= 0.5;
        }

        if (variance == 0.0) {
            return 1.0;
        }

        double now = sum / 3.0 / (Math.sqrt(variance) * Math.sqrt(2.0));
        double before = 0.5 / 3.0 / (0.1 * (1.0 + 1.0 / (last - first + 1)));
        return before / now;
    }

    /** A dimension's terrain: what it is made of, its noise and its surface. */
    private static JsonElement noiseSettings(JsonElement element) {
        if (!(element instanceof JsonObject object) || !object.has("default_block")) {
            return element;
        }

        JsonObject out = new JsonObject();
        int cellWidth = 4;
        int cellHeight = 8;

        if (object.get("noise") instanceof JsonObject noise) {
            cellWidth = 4 * number(noise.get("size_horizontal"), 1);
            cellHeight = 4 * number(noise.get("size_vertical"), 2);
            JsonObject shape = new JsonObject();
            shape.add("min_y", noise.get("min_y"));
            shape.add("height", noise.get("height"));
            out.add("noise", shape);
        }

        for (String kept : List.of("spawn_target", "sea_level", "disable_mob_generation", "legacy_random_source")) {
            if (object.has(kept)) {
                out.add(kept, object.get(kept));
            }
        }

        // The fluid as the block it was: only which one is asked now.
        out.add("default_fluid", object.get("default_fluid") instanceof JsonObject fluid && fluid.has("id")
                ? fluid.get("id") : object.get("default_fluid"));
        JsonObject router = object.get("noise_router") instanceof JsonObject given ? given : new JsonObject();
        JsonObject routed = new JsonObject();

        for (String kept : List.of("temperature", "vegetation", "continents", "erosion", "depth", "ridges")) {
            routed.add(kept, router.has(kept) ? density(router.get(kept), cellWidth, cellHeight) : new JsonPrimitive(0.0));
        }

        // Where the ground is thought to be, before it is made.
        JsonElement surface = router.has("preliminary_surface_level") ? router.get("preliminary_surface_level")
                : new JsonPrimitive(0.0);
        routed.add("chunk_surface_level", density(surface, cellWidth, cellHeight));
        JsonObject withStructures = new JsonObject();
        withStructures.addProperty("type", "minecraft:add");
        withStructures.add("left", router.has("final_density")
                ? density(router.get("final_density"), cellWidth, cellHeight) : new JsonPrimitive(0.0));
        JsonObject structures = new JsonObject();
        structures.addProperty("type", "minecraft:beardifier");
        withStructures.add("right", structures);
        routed.add("final_density", withStructures);
        out.add("noise_router", routed);

        // What no surface rule covers was the default block; now it is a rule.
        JsonArray rules = new JsonArray();

        if (object.has("surface_rule")) {
            rules.add(object.get("surface_rule"));
        }

        JsonObject rest = new JsonObject();
        rest.addProperty("type", "minecraft:block");
        rest.add("result_state", object.get("default_block"));
        rules.add(rest);
        JsonObject material = new JsonObject();
        material.addProperty("type", "minecraft:sequence");
        material.add("sequence", rules);
        out.add("material_rule", material);
        return out;
    }

    /** A density function, each of its inputs under the name it has now. */
    static JsonElement density(JsonElement element, int cellWidth, int cellHeight) {
        if (element instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(one -> out.add(density(one, cellWidth, cellHeight)));
            return out;
        }

        if (!(element instanceof JsonObject object)) {
            return element;
        }

        JsonObject inner = new JsonObject();
        object.entrySet().forEach(entry -> inner.add(entry.getKey(), density(entry.getValue(), cellWidth, cellHeight)));
        String type = string(object.get("type"));

        if (type == null) {
            return inner;
        }

        switch (namespaced(type).substring(namespaced(type).indexOf(':') + 1)) {
            case "add", "mul", "min", "max" -> {
                rename(inner, "argument1", "left");
                rename(inner, "argument2", "right");
            }
            case "abs", "square", "cube", "half_negative", "quarter_negative", "squeeze", "blend_density", "invert" ->
                    rename(inner, "argument", "input");
            case "y_clamped_gradient" -> {
                inner.addProperty("type", "minecraft:gradient");
                inner.addProperty("axis", "y");
                rename(inner, "from_y", "from_coordinate");
                rename(inner, "to_y", "to_coordinate");
            }
            case "shifted_noise" -> inner.addProperty("type", "minecraft:noise");
            case "interpolated" -> {
                inner.addProperty("type", "minecraft:upscale");
                rename(inner, "argument", "input");
                inner.add("x", cells(cellWidth));
                inner.add("y", cells(cellHeight));
                inner.add("z", cells(cellWidth));
            }
            case "flat_cache", "cache_2d", "cache_once", "cache_all_in_cell" -> {
                inner.addProperty("type", "minecraft:cache");
                rename(inner, "argument", "input");
            }
            default -> {
            }
        }

        return inner;
    }

    private static JsonObject cells(int size) {
        JsonObject out = new JsonObject();
        out.addProperty("cell_size", size);
        out.addProperty("mode", "interpolate_linear");
        return out;
    }

    // Biomes

    /** A biome, its sky, sounds and mobs as attributes. */
    private static JsonElement biome(JsonElement element) {
        if (!(element instanceof JsonObject object)) {
            return element;
        }

        JsonObject attributes = object.get("attributes") instanceof JsonObject given ? given.deepCopy()
                : new JsonObject();
        JsonObject effects = object.get("effects") instanceof JsonObject given ? given : new JsonObject();
        JsonObject left = new JsonObject();

        for (String color : List.of("water_color", "foliage_color", "dry_foliage_color", "grass_color")) {
            if (effects.has(color)) {
                left.add(color, color(effects.get(color)));
            }
        }

        if (!left.has("water_color")) {
            left.addProperty("water_color", "#3f76e4");
        }

        if (effects.has("grass_color_modifier")) {
            left.add("grass_color_modifier", effects.get("grass_color_modifier"));
        }

        put(attributes, "visual/fog_color", color(effects.get("fog_color")));
        put(attributes, "visual/sky_color", color(effects.get("sky_color")));
        put(attributes, "visual/water_fog_color", color(effects.get("water_fog_color")));
        music(attributes, effects.get("music"));
        sounds(attributes, effects);

        if (effects.get("particle") instanceof JsonObject particle && particle.has("options")) {
            JsonObject one = new JsonObject();
            one.add("particle", particle.get("options"));
            one.add("probability", particle.get("probability"));
            JsonArray all = new JsonArray();
            all.add(one);
            put(attributes, "visual/ambient_particles", all);
        }

        spawns(attributes, object);

        if (object.has("creature_spawn_probability")) {
            put(attributes, "gameplay/creature_world_gen_spawn_probability", object.get("creature_spawn_probability"));
        }

        JsonObject out = new JsonObject();

        for (String kept : List.of("has_precipitation", "temperature", "temperature_modifier", "downfall")) {
            if (object.has(kept)) {
                out.add(kept, object.get(kept));
            }
        }

        // 1.19.3 and before said which, not whether.
        if (!out.has("has_precipitation")) {
            out.addProperty("has_precipitation", !"none".equals(string(object.get("precipitation"))));
        }

        out.add("effects", left);
        out.add("attributes", attributes);
        out.add("carvers", carvers(object.get("carvers")));
        out.add("features", nested(object.has("features") ? object.get("features") : new JsonArray()));
        return out;
    }

    /** Caves were carved in steps, of which one was left in use; they are one list. */
    private static JsonElement carvers(JsonElement before) {
        if (!(before instanceof JsonObject steps)) {
            return before == null ? new JsonArray() : before;
        }

        JsonArray out = new JsonArray();

        for (String step : List.of("air", "liquid")) {
            if (steps.get(step) instanceof JsonArray all) {
                out.addAll(all);
            } else if (steps.has(step)) {
                if (steps.size() == 1) {
                    return steps.get(step);
                }

                out.add(steps.get(step));
            }
        }

        return out;
    }

    private static void music(JsonObject attributes, JsonElement music) {
        JsonObject one = null;

        if (music instanceof JsonObject plain) {
            one = plain;
        } else if (music instanceof JsonArray weighted && !weighted.isEmpty()
                && weighted.get(0) instanceof JsonObject entry && entry.get("data") instanceof JsonObject data) {
            one = data;
        }

        if (one == null || !one.has("sound")) {
            return;
        }

        JsonObject out = new JsonObject();
        out.add("default", one);
        put(attributes, "audio/background_music", out);
    }

    private static void sounds(JsonObject attributes, JsonObject effects) {
        JsonObject out = new JsonObject();

        if (effects.has("ambient_sound")) {
            out.add("loop", effects.get("ambient_sound"));
        }

        if (effects.has("mood_sound")) {
            out.add("mood", effects.get("mood_sound"));
        }

        if (effects.has("additions_sound")) {
            out.add("additions", effects.get("additions_sound"));
        }

        if (out.size() > 0) {
            put(attributes, "audio/ambient_sounds", out);
        }
    }

    private static void spawns(JsonObject attributes, JsonObject biome) {
        JsonObject byCategory = new JsonObject();

        if (biome.get("spawners") instanceof JsonObject spawners) {
            for (Map.Entry<String, JsonElement> category : spawners.entrySet()) {
                JsonArray mobs = new JsonArray();

                if (category.getValue() instanceof JsonArray all) {
                    for (JsonElement mob : all) {
                        mobs.add(mob instanceof JsonObject spawner ? spawner(spawner) : mob);
                    }
                }

                if (!mobs.isEmpty()) {
                    byCategory.add(category.getKey(), mobs);
                }
            }
        }

        JsonObject costs = biome.get("spawn_costs") instanceof JsonObject given ? given : new JsonObject();

        if (byCategory.size() == 0 && costs.size() == 0) {
            return;
        }

        JsonObject argument = new JsonObject();
        argument.add("spawns_by_category", byCategory);
        argument.add("spawn_costs", costs);
        JsonObject out = new JsonObject();
        out.add("argument", argument);
        out.addProperty("modifier", "overlay");
        put(attributes, "gameplay/natural_mob_spawns", out);
    }

    private static JsonObject spawner(JsonObject before) {
        // 1.21.5 wrote what it spawns under the weight.
        JsonObject data = before.get("data") instanceof JsonObject inside ? inside : before;
        int least = number(data.get("minCount"), 1);
        int most = Math.max(least, number(data.get("maxCount"), least));
        JsonObject out = new JsonObject();
        out.add("type", data.get("type"));

        if (data.has("count")) {
            out.add("count", data.get("count"));
        } else if (least == most) {
            out.addProperty("count", least);
        } else {
            JsonObject range = new JsonObject();
            range.addProperty("type", "minecraft:uniform");
            range.addProperty("min_inclusive", least);
            range.addProperty("max_inclusive", most);
            out.add("count", range);
        }

        out.addProperty("weight", number(before.get("weight"), 1));
        return out;
    }

    // Dimensions

    /** A dimension type, its rules and its sky as attributes. */
    private static JsonElement dimensionType(JsonElement element, String id) {
        if (!(element instanceof JsonObject object)) {
            return element;
        }

        String effects = string(object.get("effects"));

        if (effects != null) {
            EFFECTS.put(id, namespaced(effects));
        }

        if (!object.has("ultrawarm") && !object.has("bed_works")) {
            return element;
        }

        boolean natural = flag(object, "natural", true);
        boolean warm = flag(object, "ultrawarm", false);
        boolean sky = flag(object, "has_skylight", true);
        boolean ceiling = flag(object, "has_ceiling", false);
        JsonObject attributes = object.get("attributes") instanceof JsonObject given ? given.deepCopy()
                : new JsonObject();
        put(attributes, "gameplay/bed_rule", beds(flag(object, "bed_works", true), natural));
        put(attributes, "gameplay/straw_bed_rule", beds(flag(object, "bed_works", true), natural));
        put(attributes, "gameplay/respawn_anchor_works", new JsonPrimitive(flag(object, "respawn_anchor_works", false)));
        put(attributes, "gameplay/can_start_raid", new JsonPrimitive(flag(object, "has_raids", true)));
        put(attributes, "gameplay/piglins_zombify", new JsonPrimitive(!flag(object, "piglin_safe", false)));
        put(attributes, "gameplay/nether_portal_spawns_piglin", new JsonPrimitive(natural));
        put(attributes, "gameplay/water_evaporates", new JsonPrimitive(warm));
        put(attributes, "gameplay/fast_lava", new JsonPrimitive(warm));

        if (sky && !ceiling) {
            put(attributes, "visual/sky_color", new JsonPrimitive("#78a7ff"));
            put(attributes, "visual/fog_color", new JsonPrimitive("#c0d8ff"));
            put(attributes, "visual/cloud_color", new JsonPrimitive("#ccffffff"));
            put(attributes, "visual/cloud_height", new JsonPrimitive(192.33));
            put(attributes, "visual/has_sky_occluder", new JsonPrimitive(true));
            put(attributes, "visual/ambient_light_color", new JsonPrimitive("#0a0a0a"));
        } else {
            put(attributes, "visual/ambient_light_color", new JsonPrimitive(warm ? "#302821" : "#0a0a0a"));
        }

        JsonObject out = new JsonObject();

        for (String kept : List.of("has_skylight", "has_ceiling", "coordinate_scale", "min_y", "height",
                "logical_height", "infiniburn", "ambient_light", "monster_spawn_light_level",
                "monster_spawn_block_light_limit", "timelines", "default_clock", "skybox", "cardinal_light")) {
            if (object.has(kept)) {
                out.add(kept, provider(object.get(kept)));
            }
        }

        out.addProperty("has_ender_dragon_fight", "minecraft:the_end".equals(effects));

        if (object.has("fixed_time")) {
            out.addProperty("has_fixed_time", true);
        } else if (sky && !out.has("timelines")) {
            // Day and night, which a dimension with a sky had without asking.
            out.addProperty("timelines", "#minecraft:in_overworld");
        }

        if (!out.has("default_clock")) {
            out.addProperty("default_clock", "minecraft:overworld");
        }

        out.add("attributes", attributes);
        return out;
    }

    /** A number drawn at random, whose range stood apart from its kind until 1.20.5. */
    static JsonElement provider(JsonElement element) {
        if (!(element instanceof JsonObject object) || object.size() != 2 || !object.has("type")
                || !(object.get("value") instanceof JsonObject range)) {
            return element;
        }

        JsonObject out = range.deepCopy();
        out.add("type", object.get("type"));
        return out;
    }

    private static JsonObject beds(boolean work, boolean natural) {
        JsonObject out = new JsonObject();
        out.addProperty("can_set_spawn", work ? "always" : "never");
        out.addProperty("can_sleep", work && natural ? "when_dark" : "never");

        if (!work) {
            out.addProperty("destroy_on_use", true);
        }

        return out;
    }

    private static JsonElement dimension(JsonElement element) {
        if (!(element instanceof JsonObject object) || !(object.get("generator") instanceof JsonObject generator)) {
            return element;
        }

        JsonObject out = object.deepCopy();
        JsonObject made = generator.deepCopy();

        if (made.get("settings") instanceof JsonObject settings) {
            made.add("settings", noiseSettings(settings));
        }

        out.add("generator", made);
        return out;
    }

    /** The colours a material trims armour in are a palette's, by its whole id. */
    private static JsonElement trimMaterial(JsonElement element, String id) {
        if (!(element instanceof JsonObject object) || object.has("palette_id")) {
            return element;
        }

        String asset = string(object.get("asset_name"));
        JsonObject out = new JsonObject();
        out.addProperty("palette_id", id.substring(0, Math.max(0, id.indexOf(':'))) + ":trim/"
                + (asset == null ? id.substring(id.indexOf(':') + 1) : asset.substring(asset.indexOf(':') + 1)));
        out.add("description", object.get("description"));
        return out;
    }

    // Leaving things out

    /**
     * The entry without what names {@code id}: a biome without the feature, a
     * set without the structure.
     *
     * @return the entry itself when nothing in it names the id, and {@code
     *         null} when it is nothing without it
     */
    public static JsonElement without(JsonElement element, String id) {
        if (element instanceof JsonArray array) {
            JsonArray out = new JsonArray();

            for (JsonElement one : array) {
                JsonElement left = names(one, id) ? null : without(one, id);

                if (left != null) {
                    out.add(left);
                }
            }

            return out;
        }

        if (!(element instanceof JsonObject object)) {
            return element;
        }

        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            JsonElement left = names(entry.getValue(), id) ? null : without(entry.getValue(), id);

            if (left == null) {
                return null;
            }

            out.add(entry.getKey(), left);
        }

        return out;
    }

    private static boolean names(JsonElement element, String id) {
        String text = string(element);
        return text != null && (text.equals(id) || namespaced(text).equals(id));
    }

    // JSON

    private static void rename(JsonObject object, String from, String to) {
        if (object.has(from)) {
            object.add(to, object.remove(from));
        }
    }

    private static void put(JsonObject attributes, String name, JsonElement value) {
        if (value != null && !attributes.has(MINECRAFT + name)) {
            attributes.add(MINECRAFT + name, value);
        }
    }

    private static boolean flag(JsonObject object, String name, boolean otherwise) {
        return object.get(name) instanceof JsonPrimitive value && value.isBoolean() ? value.getAsBoolean() : otherwise;
    }

    private static int number(JsonElement element, int otherwise) {
        return element instanceof JsonPrimitive value && value.isNumber() ? value.getAsInt() : otherwise;
    }

    private static JsonElement color(JsonElement color) {
        return color instanceof JsonPrimitive value && value.isNumber()
                ? new JsonPrimitive(String.format(java.util.Locale.ROOT, "#%06x", value.getAsInt() & 0xFFFFFF)) : color;
    }

    private static String string(JsonElement element) {
        return element instanceof JsonPrimitive value && value.isString() ? value.getAsString() : null;
    }

    private static String namespaced(String id) {
        return id.indexOf(':') < 0 ? MINECRAFT + id : id;
    }
}
