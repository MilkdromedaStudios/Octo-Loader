package studios.milkdromeda.octo.bridge;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * A translated mod's recipe files, in the format this game reads.
 *
 * <p>1.21.2 changed how an ingredient is written: {@code {"item": "x"}} became
 * {@code "x"}, {@code {"tag": "t"}} became {@code "#t"}, and a list of items
 * a list of their ids. Every recipe a mod wrote before then is in the old
 * form, and this game cannot read one of them — and stops loading data
 * altogether at the first it cannot read. They are rewritten as they are read;
 * the mod's jar is left as it is.
 *
 * <p>NeoForge's load conditions are honoured where they can be told now: a
 * recipe for when another mod is installed is left out when it is not, as
 * NeoForge itself would. Without NeoForge's patches nothing else reads them.
 */
public final class DataMigration {
    private DataMigration() {
    }

    /**
     * @param modLoaded whether a mod of that id is installed
     * @return the recipe as this game reads it, or {@code null} when its
     *         conditions say it is not to be loaded
     */
    public static JsonElement recipe(JsonElement recipe, Predicate<String> modLoaded) {
        if (recipe instanceof JsonObject object) {
            for (String key : new String[] { "neoforge:conditions", "conditions", "forge:conditions" }) {
                if (object.get(key) instanceof JsonArray conditions && !allHold(conditions, modLoaded)) {
                    return null;
                }
            }
        }

        return ingredients(named(result(recipe)));
    }

    /** What a recipe's name is handed on under, to a serializer that reads JSON itself. */
    public static final String RECIPE_ID = "octo:id";
    /** What its file held, as text. */
    public static final String RECIPE_JSON = "octo:json";

    /**
     * A recipe from a mod made for a Minecraft before 1.21, by where it was:
     * one of the mod's own kinds is given what the file held and what it is
     * called as well, for a serializer that wants exactly those.
     */
    static JsonElement oldRecipe(JsonElement recipe, String id, Predicate<String> modLoaded) {
        JsonElement now = recipe(recipe, modLoaded);
        String type = recipe instanceof JsonObject object ? string(object.get("type")) : null;

        if (now instanceof JsonObject object && type != null && type.indexOf(':') >= 0
                && !type.startsWith("minecraft:")) {
            object.addProperty(RECIPE_ID, id);
            object.addProperty(RECIPE_JSON, recipe.toString());
        }

        return now;
    }

    /** An item and how many, as it was written in a recipe until 1.20.5. */
    public static JsonElement stack(JsonObject json) {
        return LootMigration.stack((JsonObject) named(json));
    }

    /** Items the game has since named otherwise. */
    private static final Map<String, String> ITEMS = Map.of(
            "minecraft:grass", "minecraft:short_grass",
            "minecraft:chain", "minecraft:iron_chain",
            "minecraft:scute", "minecraft:turtle_scute");

    /** Whether this game reads loot and predicates as 26.3 began to. */
    private static volatile boolean newLoot;

    static void readsNewLoot(boolean reads) {
        newLoot = reads;
    }

    /** The names of things this game calls something else, wherever they stand by themselves. */
    public static JsonElement named(JsonElement json) {
        if (!newLoot) {
            return json;
        }

        if (json instanceof JsonPrimitive text && text.isString()) {
            String now = ITEMS.get(text.getAsString());
            return now == null ? json : new JsonPrimitive(now);
        }

        if (json instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(value -> out.add(named(value)));
            return out;
        }

        if (json instanceof JsonObject object) {
            JsonObject out = new JsonObject();
            object.entrySet().forEach(entry -> out.add(entry.getKey(), named(entry.getValue())));
            return out;
        }

        return json;
    }

    /**
     * A loot table, predicate or item modifier as this game reads it, or
     * {@code null} when its conditions say it is not to be loaded.
     */
    public static JsonElement loot(JsonElement json, Predicate<String> modLoaded) {
        return !isWanted(json, modLoaded) ? null : newLoot ? LootMigration.loot(named(json)) : json;
    }

    /**
     * What one of the game's own recipes makes, which until 1.20.5 named it
     * {@code item}, and until 1.21 was the name alone with the count beside it.
     */
    private static JsonElement result(JsonElement recipe) {
        if (!(recipe instanceof JsonObject object) || !newLoot) {
            return recipe;
        }

        String type = string(object.get("type"));

        if (type == null || type.indexOf(':') >= 0 && !type.startsWith("minecraft:")) {
            // A mod's own kind, which it reads for itself: only the
            // components of what it makes are the game's to read.
            return components(recipe);
        }

        JsonObject out = object.deepCopy();
        JsonElement result = out.get("result");

        if (result instanceof JsonObject stack) {
            out.add("result", LootMigration.stack(stack));
        } else if (result instanceof JsonPrimitive name && name.isString() && out.has("count")) {
            JsonObject stack = new JsonObject();
            stack.add("id", name);
            stack.add("count", out.remove("count"));
            out.add("result", stack);
        }

        return out;
    }

    private static JsonElement components(JsonElement json) {
        if (json instanceof JsonArray array) {
            JsonArray out = new JsonArray();
            array.forEach(value -> out.add(components(value)));
            return out;
        }

        if (json instanceof JsonObject object) {
            JsonObject out = new JsonObject();
            object.entrySet().forEach(entry -> out.add(entry.getKey(), entry.getKey().equals("components")
                    && entry.getValue() instanceof JsonObject components ? LootMigration.components(components)
                            : components(entry.getValue())));
            return out;
        }

        return json;
    }

    /**
     * An advancement as this game reads it, or {@code null} when its
     * conditions say it is not to be loaded.
     *
     * <p>Every recipe a mod adds comes with an advancement that unlocks it,
     * one criterion asking whether the recipe is known already, under the
     * {@code recipe} key 26.x no longer reads. Left as it was, each of those
     * thousands failed to load, Create's alone 1,048 of them.
     */
    public static JsonElement advancement(JsonElement advancement, Predicate<String> modLoaded) {
        if (!(advancement instanceof JsonObject object)) {
            return advancement;
        }

        for (String key : new String[] { "neoforge:conditions", "conditions", "forge:conditions" }) {
            if (object.get(key) instanceof JsonArray conditions && !allHold(conditions, modLoaded)) {
                return null;
            }
        }

        if (object.get("criteria") instanceof JsonObject criteria) {
            for (var entry : criteria.entrySet()) {
                if (entry.getValue() instanceof JsonObject criterion
                        && "minecraft:recipe_unlocked".equals(string(criterion.get("trigger")))
                        && criterion.get("conditions") instanceof JsonObject conditions
                        && conditions.has("recipe") && !conditions.has("recipes")) {
                    // Never met, rather than naming the recipe: 26.x holds
                    // recipes in a registry, and a name for one this game
                    // left out is a reference that stops the server. The
                    // criterion only asks whether the recipe is known already;
                    // the item beside it is what unlocks it.
                    criterion.remove("conditions");
                    criterion.addProperty("trigger", "minecraft:impossible");
                }
            }
        }

        return newLoot ? LootMigration.advancement((JsonObject) named(object)) : object;
    }

    private static String string(JsonElement element) {
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    /** Whether an entry's own conditions let it load: another mod's being there, for one. */
    static boolean isWanted(JsonElement entry, Predicate<String> modLoaded) {
        if (entry instanceof JsonObject object) {
            for (String key : new String[] { "neoforge:conditions", "conditions", "forge:conditions" }) {
                if (object.get(key) instanceof JsonArray conditions && !allHold(conditions, modLoaded)) {
                    return false;
                }
            }
        }

        return true;
    }

    private static boolean allHold(JsonArray conditions, Predicate<String> modLoaded) {
        for (JsonElement condition : conditions) {
            if (Boolean.FALSE.equals(holds(condition, modLoaded))) {
                return false;
            }
        }

        return true;
    }

    /** @return whether the condition holds, or {@code null} when that cannot be told before the game has loaded */
    private static Boolean holds(JsonElement condition, Predicate<String> modLoaded) {
        if (!(condition instanceof JsonObject object) || !(object.get("type") instanceof JsonPrimitive type)) {
            return null;
        }

        String name = type.getAsString();
        name = name.substring(name.indexOf(':') + 1);

        return switch (name) {
            case "mod_loaded" -> object.get("modid") instanceof JsonPrimitive modid
                    ? modLoaded.test(modid.getAsString()) : null;
            case "not" -> {
                Boolean inner = holds(object.get("value"), modLoaded);
                yield inner == null ? null : !inner;
            }
            case "and" -> object.get("values") instanceof JsonArray values ? allOf(values, modLoaded) : null;
            case "or" -> object.get("values") instanceof JsonArray values ? anyOf(values, modLoaded) : null;
            case "true" -> true;
            case "false" -> false;
            default -> null;
        };
    }

    private static Boolean allOf(JsonArray values, Predicate<String> modLoaded) {
        boolean unknown = false;

        for (JsonElement value : values) {
            Boolean result = holds(value, modLoaded);

            if (Boolean.FALSE.equals(result)) {
                return false;
            }

            unknown |= result == null;
        }

        return unknown ? null : true;
    }

    private static Boolean anyOf(JsonArray values, Predicate<String> modLoaded) {
        boolean unknown = false;

        for (JsonElement value : values) {
            Boolean result = holds(value, modLoaded);

            if (Boolean.TRUE.equals(result)) {
                return true;
            }

            unknown |= result == null;
        }

        return unknown ? null : false;
    }

    /**
     * A translated mod's tag file, with every entry it adds made optional.
     *
     * <p>The game refuses a whole tag when one entry names nothing, and a tag
     * other tags include takes them down with it. A mod from another version
     * often has a block or two this game could not register: Farmer's
     * Delight's rope fence gate missing from {@code minecraft:fence_gates}
     * took {@code blocks_motion}, every tag built on it, and then the
     * enchantments asking for those, and the server would not start. Optional,
     * the missing entry is left out and the rest of the tag stands.
     */
    public static JsonElement tag(JsonElement tag) {
        if (!(tag instanceof JsonObject object) || !(object.get("values") instanceof JsonArray values)) {
            return tag;
        }

        JsonArray optional = new JsonArray();

        for (JsonElement value : (JsonArray) named(values)) {
            if (value instanceof JsonPrimitive id && id.isString()) {
                JsonObject entry = new JsonObject();
                entry.add("id", id);
                entry.addProperty("required", false);
                optional.add(entry);
            } else if (value instanceof JsonObject entry && entry.has("id")) {
                JsonObject copy = entry.deepCopy();
                copy.addProperty("required", false);
                optional.add(copy);
            } else {
                optional.add(value);
            }
        }

        JsonObject out = object.deepCopy();
        out.add("values", optional);
        return out;
    }

    /** Every old-form ingredient in the tree, written the new way. */
    /**
     * A fluid ingredient as NeoForge wrote it until 26.x — {@code {"type":
     * "neoforge:single", "fluid": ..., "amount": 250}}, {@code "neoforge:tag"}
     * with a {@code "tag"}, or a compound of single fluids — as 26.x reads one
     * in a map: the
     * components ingredient over that fluid or tag, which asks nothing of
     * components unless told. The amount stays beside it, where the recipe's
     * own codec reads it. Every Create recipe that takes a fluid was left out
     * without it: Steam 'n' Rails' 1,063 mixing recipes, chocolate, honey.
     *
     * @return the rewritten ingredient, or {@code null} when it is not one
     */
    private static JsonElement fluidIngredient(JsonObject object) {
        String type = string(object.get("type"));
        JsonElement fluids;

        if ("neoforge:single".equals(type) && string(object.get("fluid")) != null) {
            fluids = new JsonPrimitive(string(object.get("fluid")));
        } else if ("neoforge:tag".equals(type) && string(object.get("tag")) != null) {
            fluids = new JsonPrimitive("#" + string(object.get("tag")));
        } else if ("neoforge:components".equals(type) && object.has("fluids")
                && !object.has("neoforge:ingredient_type")) {
            // Already a components ingredient, missing only the key 26.x's
            // own codec dispatches on: Steam 'n' Rails' paint, by colour.
            JsonObject out = object.deepCopy();
            out.addProperty("neoforge:ingredient_type", "neoforge:components");
            return out;
        } else if ("neoforge:compound".equals(type) && object.get("ingredients") instanceof JsonArray children) {
            // Several fluids: one set of them, as long as each is a plain fluid.
            JsonArray ids = new JsonArray();

            for (JsonElement child : children) {
                String id = child instanceof JsonObject single ? string(single.get("fluid")) : string(child);

                if (id == null) {
                    return null;
                }

                ids.add(id);
            }

            fluids = ids;
        } else {
            return null;
        }

        JsonObject out = new JsonObject();
        // Both keys: 26.x's own ingredient codec dispatches on the first, and
        // Create reads its fluid ingredients' type from the second beside it.
        out.addProperty("type", "neoforge:components");
        out.addProperty("neoforge:ingredient_type", "neoforge:components");
        out.add("fluids", fluids);
        out.add("components", new JsonObject());
        out.addProperty("strict", false);

        if (object.has("amount")) {
            out.add("amount", object.get("amount"));
        }

        return out;
    }

    /** What asks about blocks rather than items, which mods read themselves: The Aether's placement bans. */
    private static final Set<String> BLOCKS = Set.of("bypass");

    static JsonElement ingredients(JsonElement element) {
        if (element instanceof JsonObject object) {
            if (object.size() == 1 && object.get("item") instanceof JsonPrimitive item && item.isString()) {
                return item;
            }

            if (object.size() == 1 && object.get("tag") instanceof JsonPrimitive tag && tag.isString()) {
                return new JsonPrimitive("#" + tag.getAsString());
            }

            JsonElement fluid = fluidIngredient(object);

            if (fluid != null) {
                return fluid;
            }

            JsonObject out = new JsonObject();

            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                out.add(entry.getKey(), BLOCKS.contains(entry.getKey()) ? entry.getValue()
                        : ingredients(entry.getValue()));
            }

            return out;
        }

        if (element instanceof JsonArray array) {
            JsonArray out = new JsonArray();

            for (JsonElement value : array) {
                out.add(ingredients(value));
            }

            return out;
        }

        return element;
    }
}
