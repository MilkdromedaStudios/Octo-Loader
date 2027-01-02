package studios.milkdromeda.octo.bridge;

import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * A translated mod's loot tables, predicates and advancements, as 26.x reads them.
 *
 * <p>A condition says what it is under {@code type} now, where it did under
 * {@code condition}; a function does too, where it did under {@code function};
 * and what has them has one {@code condition} and one {@code modifier}, where
 * it had a list of {@code conditions} and of {@code functions}. None of it is
 * an error to get wrong: the game reads the keys it knows and passes over the
 * rest, so a mod's ore dropped one of itself whatever it was mined with and
 * its mobs dropped everything they could, every time.
 *
 * <p>What a predicate asks of an entity is keyed by the kind of question, and
 * a few conditions and functions have been renamed or folded into others.
 * What is already in the new form is left as it is.
 */
final class LootMigration {
    private static final Map<String, String> TARGETS = Map.of("killer", "attacker", "direct_killer",
            "direct_attacker", "killer_player", "attacking_player");
    private static final Map<String, String> OPERATIONS = Map.of("addition", "add_value", "multiply_base",
            "add_multiplied_base", "multiply_total", "add_multiplied_total");
    private static final Set<String> AMOUNTS = Set.of("rolls", "bonus_rolls", "count", "levels", "damage", "amount",
            "duration", "chance");
    /** What an advancement asks of an entity, which might be written as the predicate alone. */
    private static final Set<String> ENTITIES = Set.of("player", "entity", "villager", "zombie", "parent", "partner",
            "child", "projectile", "source", "lightning", "bystander");
    /** The kinds of entity a question is about, by the name they had under {@code type_specific}. */
    private static final Map<String, String> SPECIFIC = Map.of("slime", "cube_mob", "magma_cube", "cube_mob");
    private static final Set<String> SPECIFIC_KINDS = Set.of("player", "lightning", "fishing_hook", "raider", "sheep",
            "cube_mob");

    private LootMigration() {
    }

    /** A loot table, a predicate or an item modifier: whatever is a condition or a function in it. */
    static JsonElement loot(JsonElement json) {
        if (json instanceof JsonArray array && !array.isEmpty() && isCondition(array.get(0))) {
            return condition(array);
        }

        return tree(json);
    }

    /** An advancement's criteria, and what it is shown with. */
    static JsonObject advancement(JsonObject advancement) {
        if (advancement.get("criteria") instanceof JsonObject criteria) {
            for (Map.Entry<String, JsonElement> entry : criteria.entrySet()) {
                if (entry.getValue() instanceof JsonObject criterion
                        && criterion.get("conditions") instanceof JsonObject asked) {
                    criterion.add("conditions", trigger(asked));
                }
            }
        }

        if (advancement.get("display") instanceof JsonObject display) {
            if (display.get("icon") instanceof JsonObject icon) {
                display.add("icon", stack(icon));
            }

            String background = string(display.get("background"));

            // A texture's file, where it is the texture's name now.
            if (background != null && background.endsWith(".png")) {
                int colon = background.indexOf(':');
                String path = background.substring(colon + 1, background.length() - 4);
                display.addProperty("background", background.substring(0, colon + 1)
                        + (path.startsWith("textures/") ? path.substring(9) : path));
            }
        }

        return advancement;
    }

    private static JsonObject trigger(JsonObject asked) {
        JsonObject out = new JsonObject();

        asked.entrySet().forEach(entry -> {
            String key = entry.getKey();
            JsonElement value = entry.getValue();

            if (value instanceof JsonArray array && !array.isEmpty() && isCondition(array.get(0))) {
                out.add(key, condition(array));
            } else if (ENTITIES.contains(key) && value instanceof JsonObject object && !object.has("condition")
                    && !(object.has("type") && object.has("predicate"))) {
                JsonObject condition = new JsonObject();
                condition.addProperty("type", "minecraft:entity_properties");
                condition.addProperty("entity", "this");
                condition.add("predicate", entity(object));
                out.add(key, condition);
            } else if (key.equals("item") && value instanceof JsonObject object) {
                out.add(key, item(object));
            } else if (key.equals("items") && value instanceof JsonArray array) {
                JsonArray items = new JsonArray();
                array.forEach(item -> items.add(item instanceof JsonObject object ? item(object) : item));
                out.add(key, items);
            } else if (key.equals("killing_blow") && value instanceof JsonObject object) {
                out.add(key, damage(object));
            } else if (key.equals("damage") && value instanceof JsonObject object) {
                out.add(key, blow(object));
            } else {
                out.add(key, tree(value));
            }
        });

        return out;
    }

    private static boolean isCondition(JsonElement element) {
        return element instanceof JsonObject object && string(object.get("condition")) != null && !object.has("type");
    }

    private static JsonElement tree(JsonElement json) {
        if (json instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(value -> out.add(tree(value)));
            return out;
        }

        if (!(json instanceof JsonObject object)) {
            return json;
        }

        if (isCondition(object)) {
            return condition(object);
        }

        if (string(object.get("function")) != null) {
            return function(object);
        }

        JsonObject out = holder(object);
        String type = type(out);

        if ("minecraft:item".equals(type) && "minecraft:air".equals(string(out.get("name")))) {
            return nothing(out);
        } else if ("minecraft:loot_table".equals(type) && out.has("name") && !out.has("value")) {
            out.add("value", out.remove("name"));
        } else if ("minecraft:tag".equals(type) && string(out.get("name")) != null) {
            out.addProperty("items", "#" + string(out.remove("name")));
        }

        return out;
    }

    /** Something with conditions and functions of its own: a table, a pool, an entry or a function. */
    private static JsonObject holder(JsonObject object) {
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            String key = entry.getKey();
            JsonElement value = entry.getValue();

            if (key.equals("conditions") && value instanceof JsonArray conditions) {
                if (!conditions.isEmpty()) {
                    out.add("condition", condition(conditions));
                }
            } else if (key.equals("functions") && value instanceof JsonArray functions) {
                if (!functions.isEmpty()) {
                    JsonArray modifier = new JsonArray();
                    functions.forEach(function -> modifier.add(tree(function)));
                    out.add("modifier", modifier);
                }
            } else if (AMOUNTS.contains(key)) {
                out.add(key, amount(value));
            } else {
                out.add(key, tree(value));
            }
        }

        return out;
    }

    /**
     * An entry of nothing, which is for what its functions do besides: a
     * present that is a trap. An item has to be one now, so it is any item
     * and none of it.
     */
    private static JsonObject nothing(JsonObject entry) {
        if (!(entry.get("modifier") instanceof JsonArray modifier)) {
            entry.addProperty("type", "minecraft:empty");
            entry.remove("name");
            return entry;
        }

        JsonObject none = new JsonObject();
        none.addProperty("type", "minecraft:set_count");
        none.addProperty("count", 0);
        JsonArray first = new JsonArray();
        first.add(none);
        first.addAll(modifier);
        entry.addProperty("name", "minecraft:stone");
        entry.add("modifier", first);
        return entry;
    }

    /** A number, or where one is taken from: between two others, when it only says which. */
    private static JsonElement amount(JsonElement value) {
        if (!(value instanceof JsonObject object)) {
            return value;
        }

        JsonObject out = new JsonObject();
        object.entrySet().forEach(entry -> out.add(entry.getKey(), amount(entry.getValue())));

        if (!out.has("type") && out.has("min") && out.has("max")) {
            out.addProperty("type", "minecraft:uniform");
        } else if ("minecraft:constant".equals(type(out)) && out.has("value")) {
            return out.get("value");
        }

        return out;
    }

    // ------------------------------------------------------------- conditions

    /** What a list of conditions all asked together, as the one that stands in its place. */
    static JsonElement condition(JsonArray conditions) {
        if (conditions.size() == 1) {
            return tree(conditions.get(0));
        }

        JsonObject all = new JsonObject();
        all.addProperty("type", "minecraft:all_of");
        JsonArray terms = new JsonArray();
        conditions.forEach(condition -> terms.add(tree(condition)));
        all.add("terms", terms);
        return all;
    }

    private static JsonElement condition(JsonObject condition) {
        String type = namespaced(string(condition.get("condition")));
        JsonObject out = new JsonObject();
        out.addProperty("type", type);

        for (Map.Entry<String, JsonElement> entry : condition.entrySet()) {
            switch (entry.getKey()) {
                case "condition" -> {
                }
                case "entity" -> out.add("entity", target(entry.getValue()));
                case "predicate" -> out.add("predicate", predicate(type, entry.getValue()));
                case "chance" -> out.add("chance", amount(entry.getValue()));
                default -> out.add(entry.getKey(), tree(entry.getValue()));
            }
        }

        switch (type) {
            case "minecraft:alternative" -> out.addProperty("type", "minecraft:any_of");
            case "minecraft:reference" -> {
                return out.get("name");
            }
            case "minecraft:random_chance_with_looting" -> {
                double chance = number(out.remove("chance"));
                double more = number(out.remove("looting_multiplier"));
                JsonObject enchanted = new JsonObject();
                enchanted.addProperty("type", "minecraft:linear");
                enchanted.addProperty("base", chance + more);
                enchanted.addProperty("per_level_above_first", more);
                out.addProperty("type", "minecraft:random_chance_with_enchanted_bonus");
                out.addProperty("enchantment", "minecraft:looting");
                out.addProperty("unenchanted_chance", chance);
                out.add("enchanted_chance", enchanted);
            }
            case "minecraft:block_state_property" -> {
                out.addProperty("type", "minecraft:match_block");
                out.add("blocks", out.remove("block"));

                if (out.has("properties")) {
                    out.add("state", out.remove("properties"));
                }
            }
            case "minecraft:time_check" -> {
                if (!out.has("clock")) {
                    out.addProperty("clock", "minecraft:overworld");
                }
            }
            case "minecraft:value_check" -> {
                out.addProperty("type", "minecraft:int_value_check");
                out.add("value", amount(out.get("value")));
                out.add("test", out.remove("range"));
            }
            default -> {
            }
        }

        return out;
    }

    private static JsonElement predicate(String condition, JsonElement predicate) {
        if (!(predicate instanceof JsonObject object)) {
            return predicate;
        }

        return switch (condition) {
            case "minecraft:entity_properties" -> entity(object);
            case "minecraft:match_tool" -> item(object);
            case "minecraft:location_check" -> location(object);
            case "minecraft:damage_source_properties" -> damage(object);
            default -> tree(object);
        };
    }

    // ------------------------------------------------------------- predicates

    /** What is asked of an entity: each question under the name of its kind. */
    static JsonObject entity(JsonObject old) {
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : old.entrySet()) {
            String key = entry.getKey();
            JsonElement value = entry.getValue();

            if (key.indexOf(':') >= 0) {
                out.add(key, value);
                continue;
            }

            switch (key) {
                case "type" -> out.add("minecraft:entity_type", value);
                case "vehicle", "passenger", "targeted_entity" ->
                        out.add("minecraft:" + key, value instanceof JsonObject other ? entity(other) : value);
                case "location", "stepping_on", "movement_affected_by" ->
                        out.add("minecraft:" + key, value instanceof JsonObject place ? location(place) : value);
                case "equipment" -> {
                    JsonObject worn = new JsonObject();

                    if (value instanceof JsonObject slots) {
                        slots.entrySet().forEach(slot -> worn.add(slot.getKey(),
                                slot.getValue() instanceof JsonObject item ? item(item) : slot.getValue()));
                    }

                    out.add("minecraft:equipment", worn);
                }
                case "slots" -> {
                    JsonObject held = new JsonObject();

                    if (value instanceof JsonObject slots) {
                        slots.entrySet().forEach(slot -> held.add(slot.getKey(),
                                slot.getValue() instanceof JsonObject item ? item(item) : slot.getValue()));
                    }

                    out.add("minecraft:slots", held);
                }
                case "type_specific", "player", "lightning_bolt", "fishing_hook", "catType" -> specific(key, value, out);
                default -> out.add("minecraft:" + key, value);
            }
        }

        return out;
    }

    /** What is asked of one kind of entity; of a variety of a kind that has them, nothing is. */
    private static void specific(String key, JsonElement value, JsonObject out) {
        if (!(value instanceof JsonObject object)) {
            return;
        }

        String kind = key.equals("type_specific") ? string(object.get("type")) : key.equals("lightning_bolt")
                ? "lightning" : key;

        if (kind == null) {
            return;
        }

        kind = kind.substring(kind.indexOf(':') + 1);
        kind = SPECIFIC.getOrDefault(kind, kind);

        if (!SPECIFIC_KINDS.contains(kind)) {
            return;
        }

        JsonObject asked = new JsonObject();
        object.entrySet().stream().filter(entry -> !entry.getKey().equals("type") || !key.equals("type_specific"))
                .forEach(entry -> asked.add(entry.getKey(), Set.of("looking_at", "entity_struck")
                        .contains(entry.getKey()) && entry.getValue() instanceof JsonObject other ? entity(other)
                                : entry.getValue()));
        out.add("minecraft:type_specific/" + kind, asked);
    }

    /** What is asked of an item; what was asked of its data is not. */
    static JsonObject item(JsonObject old) {
        JsonObject out = new JsonObject();
        JsonObject predicates = old.get("predicates") instanceof JsonObject known ? known.deepCopy() : new JsonObject();

        for (Map.Entry<String, JsonElement> entry : old.entrySet()) {
            JsonElement value = entry.getValue();

            switch (entry.getKey()) {
                case "item" -> out.add("items", value);
                case "tag" -> out.addProperty("items", "#" + string(value));
                case "enchantments", "stored_enchantments" -> {
                    JsonArray asked = new JsonArray();

                    if (value instanceof JsonArray enchantments) {
                        enchantments.forEach(enchantment -> asked.add(enchantment(enchantment)));
                    }

                    predicates.add("minecraft:" + entry.getKey(), asked);
                }
                case "durability" -> {
                    JsonObject damage = new JsonObject();
                    damage.add("durability", value);
                    predicates.add("minecraft:damage", damage);
                }
                case "potion" -> predicates.add("minecraft:potion_contents", value);
                case "components" -> {
                    if (value instanceof JsonObject components) {
                        out.add("components", components(components));
                    }
                }
                case "nbt", "predicates" -> {
                }
                default -> out.add(entry.getKey(), value);
            }
        }

        if (!predicates.isEmpty()) {
            out.add("predicates", predicates);
        }

        return out;
    }

    private static JsonElement enchantment(JsonElement enchantment) {
        if (enchantment instanceof JsonObject object && object.has("enchantment")) {
            JsonObject out = object.deepCopy();
            out.add("enchantments", out.remove("enchantment"));
            return out;
        }

        return enchantment;
    }

    private static JsonObject location(JsonObject old) {
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : old.entrySet()) {
            JsonElement value = entry.getValue();

            switch (entry.getKey()) {
                case "biome" -> out.add("biomes", value);
                case "structure", "feature" -> out.add("structures", value);
                case "block" -> out.add("block", named(value, "blocks"));
                case "fluid" -> out.add("fluid", named(value, "fluids"));
                default -> out.add(entry.getKey(), value);
            }
        }

        return out;
    }

    /** One block or fluid, or a tag of them, as any of a set. */
    private static JsonElement named(JsonElement asked, String set) {
        if (!(asked instanceof JsonObject old)) {
            return asked;
        }

        JsonObject out = old.deepCopy();

        for (String one : new String[] { "block", "fluid" }) {
            if (out.has(one)) {
                out.add(set, out.remove(one));
            }
        }

        if (string(out.get("tag")) != null) {
            out.addProperty(set, "#" + string(out.remove("tag")));
        }

        return out;
    }

    private static JsonObject damage(JsonObject old) {
        JsonObject out = old.deepCopy();

        for (String who : new String[] { "direct_entity", "source_entity" }) {
            if (out.get(who) instanceof JsonObject entity) {
                out.add(who, entity(entity));
            }
        }

        if (out.get("tags") instanceof JsonArray tags) {
            for (JsonElement tag : tags) {
                // A tag's name, where a set of kinds goes now.
                if (tag instanceof JsonObject asked && asked.has("expected")) {
                    String id = string(asked.get("id"));

                    if (id != null && !id.startsWith("#")) {
                        asked.addProperty("id", "#" + id);
                    }
                }
            }
        }

        return out;
    }

    /** How much was dealt and taken, and by what. */
    private static JsonObject blow(JsonObject old) {
        JsonObject out = old.deepCopy();

        if (out.get("type") instanceof JsonObject source) {
            out.add("type", damage(source));
        }

        if (out.get("source_entity") instanceof JsonObject entity) {
            out.add("source_entity", entity(entity));
        }

        return out;
    }

    // -------------------------------------------------------------- functions

    private static JsonElement function(JsonObject function) {
        String type = namespaced(string(function.get("function")));
        JsonObject rest = function.deepCopy();
        rest.remove("function");

        // What a container was, in the place a function says what it is.
        if (type.equals("minecraft:set_contents") && rest.has("type")) {
            rest.addProperty("component", "minecraft:container");
        }

        rest.remove("type");
        JsonObject out = new JsonObject();
        out.addProperty("type", type);
        holder(rest).entrySet().forEach(entry -> out.add(entry.getKey(), entry.getValue()));

        for (String who : new String[] { "entity", "source" }) {
            if (string(out.get(who)) != null) {
                out.add(who, target(out.get(who)));
            }
        }

        switch (type) {
            case "minecraft:reference" -> {
                return out.get("name");
            }
            case "minecraft:sequence" -> {
                if (function.has("functions")) {
                    out.add("functions", out.has("modifier") ? out.remove("modifier") : new JsonArray());
                }
            }
            case "minecraft:looting_enchant" -> {
                out.addProperty("type", "minecraft:enchanted_count_increase");
                out.addProperty("enchantment", "minecraft:looting");
            }
            case "minecraft:set_nbt" -> out.addProperty("type", "minecraft:set_custom_data");
            case "minecraft:copy_nbt" -> out.addProperty("type", "minecraft:copy_custom_data");
            case "minecraft:enchant_randomly" -> {
                if (out.has("enchantments")) {
                    out.add("options", out.remove("enchantments"));
                }
            }
            case "minecraft:enchant_with_levels" -> {
                if (out.has("treasure")) {
                    boolean treasure = out.remove("treasure") instanceof JsonPrimitive flag && flag.getAsBoolean();
                    out.addProperty("options", treasure ? "#minecraft:on_random_loot"
                            : "#minecraft:in_enchanting_table");
                }
            }
            case "minecraft:set_loot_table" -> {
                if (out.has("name")) {
                    out.add("loot_table_id", out.remove("name"));
                }
            }
            case "minecraft:exploration_map" -> {
                String destination = string(out.get("destination"));

                if (destination != null && !destination.startsWith("#")) {
                    out.addProperty("destination", "#" + destination);
                }
            }
            case "minecraft:set_components" -> {
                if (out.get("components") instanceof JsonObject components) {
                    out.add("components", components(components));
                }
            }
            case "minecraft:set_attributes" -> {
                if (out.get("modifiers") instanceof JsonArray modifiers) {
                    modifiers.forEach(LootMigration::attribute);
                }
            }
            default -> {
            }
        }

        return out;
    }

    private static void attribute(JsonElement modifier) {
        if (!(modifier instanceof JsonObject object)) {
            return;
        }

        String attribute = string(object.get("attribute"));

        if (attribute != null) {
            object.addProperty("attribute", attribute(attribute));
        }

        String operation = string(object.get("operation"));

        if (operation != null) {
            object.addProperty("operation", OPERATIONS.getOrDefault(operation, operation));
        }

        String name = string(object.get("name"));

        if (!object.has("id") && name != null) {
            object.addProperty("id", "octo:" + name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_"));
        }
    }

    /** An attribute's name, which said what sort of thing it is of until 1.21.2. */
    static String attribute(String name) {
        int colon = name.indexOf(':');
        String path = name.substring(colon + 1);

        if (colon >= 0 && !name.startsWith("minecraft:")) {
            return name;
        }

        for (String sort : new String[] { "generic.", "player.", "zombie.", "horse." }) {
            if (path.startsWith(sort)) {
                return "minecraft:" + path.substring(sort.length());
            }
        }

        return name;
    }

    // ------------------------------------------------------------------ items

    /** What an additional tooltip was made of, which is now hidden by name. */
    private static final String[] TOOLTIPS = { "banner_patterns", "bees", "block_entity_data", "block_state",
            "bundle_contents", "charged_projectiles", "container", "container_loot", "firework_explosion",
            "fireworks", "instrument", "map_id", "painting/variant", "pot_decorations", "potion_contents",
            "tropical_fish/pattern", "written_book_content" };

    /** An item with how many and what of it, written {@code item} until 1.20.5. */
    static JsonObject stack(JsonObject old) {
        JsonObject out = new JsonObject();

        for (Map.Entry<String, JsonElement> entry : old.entrySet()) {
            switch (entry.getKey()) {
                case "item" -> out.add(old.has("id") ? "item" : "id", entry.getValue());
                case "nbt" -> {
                }
                case "components" -> out.add("components", entry.getValue() instanceof JsonObject components
                        ? components(components) : entry.getValue());
                default -> out.add(entry.getKey(), entry.getValue());
            }
        }

        return out;
    }

    /** An item's components, for the ones that are written another way since 1.21.1. */
    static JsonObject components(JsonObject old) {
        JsonObject out = new JsonObject();
        JsonArray hidden = new JsonArray();
        boolean hidesAll = false;

        for (Map.Entry<String, JsonElement> entry : old.entrySet()) {
            String name = namespaced(entry.getKey());
            JsonElement value = entry.getValue();

            if (value instanceof JsonObject object && object.get("show_in_tooltip") instanceof JsonPrimitive shown) {
                if (!shown.getAsBoolean()) {
                    hidden.add(name);
                }

                JsonObject copy = object.deepCopy();
                copy.remove("show_in_tooltip");
                value = copy;
            }

            switch (name) {
                case "minecraft:hide_additional_tooltip" -> {
                    for (String tooltip : TOOLTIPS) {
                        hidden.add("minecraft:" + tooltip);
                    }
                }
                case "minecraft:hide_tooltip" -> hidesAll = true;
                case "minecraft:fire_resistant" -> {
                    JsonObject types = new JsonObject();
                    types.addProperty("types", "#minecraft:is_fire");
                    out.add("minecraft:damage_resistant", types);
                }
                case "minecraft:attribute_modifiers" -> {
                    JsonElement modifiers = inner(value, "modifiers");

                    if (modifiers instanceof JsonArray array) {
                        array.forEach(LootMigration::attribute);
                    }

                    out.add(name, modifiers);
                }
                case "minecraft:enchantments", "minecraft:stored_enchantments" -> out.add(name, inner(value, "levels"));
                case "minecraft:dyed_color" -> out.add(name, inner(value, "rgb"));
                case "minecraft:can_break", "minecraft:can_place_on" -> out.add(name, inner(value, "predicates"));
                case "minecraft:custom_model_data" -> {
                    if (value instanceof JsonPrimitive number) {
                        JsonArray floats = new JsonArray();
                        floats.add(number);
                        JsonObject data = new JsonObject();
                        data.add("floats", floats);
                        value = data;
                    }

                    out.add(name, value);
                }
                case "minecraft:custom_name", "minecraft:item_name" -> out.add(name, text(value));
                case "minecraft:lore" -> {
                    JsonArray lines = new JsonArray();

                    if (value instanceof JsonArray array) {
                        array.forEach(line -> lines.add(text(line)));
                    }

                    out.add(name, lines);
                }
                default -> out.add(name, value);
            }
        }

        if (!hidden.isEmpty() || hidesAll) {
            JsonObject display = new JsonObject();

            if (hidesAll) {
                display.addProperty("hide_tooltip", true);
            }

            if (!hidden.isEmpty()) {
                display.add("hidden_components", hidden);
            }

            out.add("minecraft:tooltip_display", display);
        }

        return out;
    }

    private static JsonElement inner(JsonElement value, String key) {
        return value instanceof JsonObject object && object.size() == 1 && object.has(key) ? object.get(key) : value;
    }

    /** Text, which was JSON in a string until 1.21.5. */
    private static JsonElement text(JsonElement value) {
        String written = string(value);

        if (written != null && (written.startsWith("{") || written.startsWith("[") || written.startsWith("\""))) {
            try {
                return com.google.gson.JsonParser.parseString(written);
            } catch (com.google.gson.JsonParseException e) {
                return value;
            }
        }

        return value;
    }

    // ------------------------------------------------------------------ parts

    private static JsonElement target(JsonElement target) {
        String name = string(target);
        return name != null && TARGETS.containsKey(name) ? new JsonPrimitive(TARGETS.get(name)) : target;
    }

    private static String type(JsonObject object) {
        String type = string(object.get("type"));
        return type == null ? null : namespaced(type);
    }

    static String namespaced(String id) {
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    private static double number(JsonElement element) {
        return element instanceof JsonPrimitive number && number.isNumber() ? number.getAsDouble() : 0;
    }

    private static String string(JsonElement element) {
        return element instanceof JsonPrimitive text && text.isString() ? text.getAsString() : null;
    }
}
