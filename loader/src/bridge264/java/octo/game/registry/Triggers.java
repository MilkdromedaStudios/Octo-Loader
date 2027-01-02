package octo.game.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.criterion.ContextAwarePredicate;
import net.minecraft.advancements.predicates.DamageSourcePredicate;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.advancements.predicates.LocationPredicate;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.advancements.predicates.entity.EntityPredicate;
import net.minecraft.advancements.triggers.CriterionTrigger;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Advancement triggers from before 1.20.2, and what they asked with. What an
 * advancement asks has been rewritten for this game before it gets here, so
 * each of these reads what the game's own would.
 */
public final class Triggers {
    private static final String PREDICATES = "net/minecraft/advancements/predicates/";

    private Triggers() {
    }

    /** The name a trigger has for itself. */
    static Identifier id(Object trigger) {
        for (Method method : trigger.getClass().getMethods()) {
            if (method.getParameterCount() == 0 && method.getReturnType() == Identifier.class) {
                try {
                    method.setAccessible(true);
                    return (Identifier) method.invoke(trigger);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(trigger + " does not say what it is called", e);
                }
            }
        }

        throw new IllegalStateException(trigger + " does not say what it is called");
    }

    @Instead("net/minecraft/advancements/triggers/CriteriaTriggers.register")
    public static CriterionTrigger<?> register(CriterionTrigger<?> trigger) {
        return Registry.register(BuiltInRegistries.TRIGGER_TYPES, id(trigger), trigger);
    }

    @Instead(PREDICATES + "entity/EntityPredicate.fromJson")
    public static ContextAwarePredicate entity(JsonObject json, String key, DeserializationContext context) {
        JsonElement asked = json.get(key);

        if (asked == null || asked.isJsonNull()) {
            return ContextAwarePredicate.ANY;
        }

        List<LootItemCondition> conditions = new ArrayList<>();

        for (JsonElement one : asked instanceof JsonArray several ? several : List.of(asked)) {
            conditions.add(OldJson.read(LootItemCondition.DIRECT_CODEC, one));
        }

        return new ContextAwarePredicate(conditions);
    }

    @Instead(PREDICATES + "entity/EntityPredicate.fromJson")
    public static EntityPredicate entity(JsonElement json) {
        return OldJson.read(EntityPredicate.CODEC, given(json));
    }

    @Instead(PREDICATES + "ItemPredicate.fromJson")
    public static ItemPredicate item(JsonElement json) {
        return OldJson.read(ItemPredicate.CODEC, given(json));
    }

    @Instead(PREDICATES + "LocationPredicate.fromJson")
    public static LocationPredicate location(JsonElement json) {
        return OldJson.read(LocationPredicate.CODEC, given(json));
    }

    @Instead(PREDICATES + "DamageSourcePredicate.fromJson")
    public static DamageSourcePredicate damage(JsonElement json) {
        return OldJson.read(DamageSourcePredicate.CODEC, given(json));
    }

    @Instead(PREDICATES + "MinMaxBounds$Ints.fromJson")
    public static MinMaxBounds.Ints ints(JsonElement json) {
        return json == null || json.isJsonNull() ? MinMaxBounds.Ints.ANY : OldJson.read(MinMaxBounds.Ints.CODEC, json);
    }

    @Instead(PREDICATES + "MinMaxBounds$Doubles.fromJson")
    public static MinMaxBounds.Doubles doubles(JsonElement json) {
        return json == null || json.isJsonNull() ? MinMaxBounds.Doubles.ANY
                : OldJson.read(MinMaxBounds.Doubles.CODEC, json);
    }

    /** Nothing asked is anything allowed. */
    private static JsonElement given(JsonElement json) {
        return json == null || json.isJsonNull() || json instanceof JsonPrimitive ? new JsonObject() : json;
    }
}
