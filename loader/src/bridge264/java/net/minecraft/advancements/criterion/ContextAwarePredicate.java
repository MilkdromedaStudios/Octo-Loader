package net.minecraft.advancements.criterion;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.mojang.serialization.Codec;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.predicates.AllOfCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.List;

/** What is asked of an entity in an advancement, which is a loot condition by itself since 26.3. */
public class ContextAwarePredicate {
    public static final ContextAwarePredicate ANY = new ContextAwarePredicate(List.of());
    public static final Codec<ContextAwarePredicate> CODEC = LootItemCondition.CODEC.xmap(
            condition -> new ContextAwarePredicate(List.of(condition.value())),
            predicate -> Holder.direct(predicate.condition()));

    private final List<LootItemCondition> conditions;

    public ContextAwarePredicate(List<LootItemCondition> conditions) {
        this.conditions = List.copyOf(conditions);
    }

    public ContextAwarePredicate(LootItemCondition[] conditions) {
        this(List.of(conditions));
    }

    public static ContextAwarePredicate create(LootItemCondition... conditions) {
        return new ContextAwarePredicate(List.of(conditions));
    }

    public boolean isEmpty() {
        return conditions.isEmpty();
    }

    /** All of it as one. */
    public LootItemCondition condition() {
        return conditions.size() == 1 ? conditions.get(0) : AllOfCondition.allOf(HolderSet.direct(Holder::direct, conditions));
    }

    public boolean matches(LootContext context) {
        for (LootItemCondition condition : conditions) {
            if (!condition.test(context)) {
                return false;
            }
        }

        return true;
    }

    public void validate(ValidationContext context) {
        conditions.forEach(condition -> condition.validate(context));
    }

    public JsonElement toJson(SerializationContext context) {
        return JsonNull.INSTANCE;
    }
}
