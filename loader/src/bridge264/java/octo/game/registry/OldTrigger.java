package octo.game.registry;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.criterion.ContextAwarePredicate;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's advancement trigger from before 1.20.2, which reads what is asked of it from JSON. */
@Overridden("net/minecraft/advancements/triggers/CriterionTrigger")
public interface OldTrigger {
    AbstractCriterionTriggerInstance createInstance(JsonObject json, ContextAwarePredicate player,
            DeserializationContext context);

    static Codec<? extends CriterionTriggerInstance> codec(OldTrigger trigger) {
        return OldJson.codec(json -> {
            DeserializationContext context = new DeserializationContext(Triggers.id(trigger));
            return trigger.createInstance(json, Triggers.entity(json, "player", context), context);
        });
    }
}
