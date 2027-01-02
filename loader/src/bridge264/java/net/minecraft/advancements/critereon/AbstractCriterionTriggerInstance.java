package net.minecraft.advancements.critereon;

import com.google.gson.JsonObject;
import net.minecraft.advancements.criterion.ContextAwarePredicate;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Optional;

/** What a mod's advancement asks for, as mods from before 1.20.2 extend it. */
public abstract class AbstractCriterionTriggerInstance implements SimpleCriterionTrigger.SimpleInstance {
    private final Identifier criterion;
    private final ContextAwarePredicate player;

    public AbstractCriterionTriggerInstance(Identifier criterion, ContextAwarePredicate player) {
        this.criterion = criterion;
        this.player = player;
    }

    public Identifier getCriterion() {
        return criterion;
    }

    public ContextAwarePredicate getPlayerPredicate() {
        return player;
    }

    public ContextAwarePredicate getPlayer() {
        return player;
    }

    public JsonObject serializeToJson(SerializationContext context) {
        return new JsonObject();
    }

    @Override
    public Optional<Holder<LootItemCondition>> player() {
        return player == null || player.isEmpty() ? Optional.empty() : Optional.of(Holder.direct(player.condition()));
    }

    @Override
    public String toString() {
        return "AbstractCriterionInstance{criterion=" + criterion + "}";
    }
}
