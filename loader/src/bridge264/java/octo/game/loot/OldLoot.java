package octo.game.loot;

import com.mojang.datafixers.Products;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntries;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryType;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.AllOfCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import octo.game.Hidden;
import octo.game.level.CodecType;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * What mods add to loot tables: their own functions, conditions and entries,
 * from when each answered a type and carried a list of conditions.
 *
 * <p>A loot table that names one the game cannot read is left out whole, so a
 * mod whose every block doubled its drops had blocks that dropped nothing.
 */
@SuppressWarnings({ "unchecked", "rawtypes" })
public final class OldLoot {
    private static final String LOOT = "net/minecraft/world/level/storage/loot/";
    private static final String CONDITIONAL = LOOT + "functions/LootItemConditionalFunction";
    private static final String ENTRY = LOOT + "entries/LootPoolEntryContainer";
    private static final String COMPOSITE = LOOT + "entries/CompositeEntryBase";

    /** One condition where a mod knows a list of them, and back. */
    private static final MapCodec<List<LootItemCondition>> CONDITIONS = LootItemCondition.CODEC
            .optionalFieldOf("condition").xmap(OldLoot::each, OldLoot::together);

    private OldLoot() {
    }

    /** A list of conditions as the one the game keeps. */
    public static Optional<Holder<LootItemCondition>> together(List<LootItemCondition> conditions) {
        if (conditions == null || conditions.isEmpty()) {
            return Optional.empty();
        }

        List<Holder<LootItemCondition>> held = conditions.stream().map(Holder::direct).toList();
        return Optional.of(held.size() == 1 ? held.getFirst()
                : Holder.direct(AllOfCondition.allOf(HolderSet.direct(held))));
    }

    /** The condition the game keeps as a mod's list. */
    public static List<LootItemCondition> each(Optional<Holder<LootItemCondition>> condition) {
        return condition == null ? List.of() : condition.map(Holder::value).stream().toList();
    }

    // ------------------------------------------------------------------ the type each answers

    @Overridden("net/minecraft/world/level/storage/loot/predicates/LootItemCondition")
    public interface Condition {
        LootItemConditionType getType();

        static MapCodec<?> codec(Condition condition) {
            return condition.getType();
        }
    }

    @Overridden("net/minecraft/world/level/storage/loot/functions/LootItemFunction")
    public interface Applied {
        LootItemFunctionType getType();

        static MapCodec<?> codec(Applied function) {
            return function.getType();
        }
    }

    @Overridden(ENTRY)
    public interface Entry {
        LootPoolEntryType getType();

        static MapCodec<?> codec(Entry entry) {
            return entry.getType();
        }
    }

    @Instead(value = { LOOT + "predicates/LootItemConditionType.codec", LOOT + "functions/LootItemFunctionType.codec",
            LOOT + "entries/LootPoolEntryType.codec", LOOT + "providers/nbt/LootNbtProviderType.codec",
            LOOT + "providers/score/LootScoreProviderType.codec" },
            descriptor = "(*)Lcom/mojang/serialization/MapCodec;")
    public static MapCodec<?> codec(Object type) {
        return CodecType.held(type);
    }

    // ------------------------------------------------------------------ functions

    /** The function mods extend, whose conditions were a list. */
    @InPlaceOf(CONDITIONAL)
    public abstract static class Conditional extends LootItemConditionalFunction {
        protected final List<LootItemCondition> predicates;

        protected Conditional(List<LootItemCondition> conditions) {
            super(together(conditions));
            predicates = conditions;
        }

        protected Conditional(LootItemCondition[] conditions) {
            this(List.of(conditions));
        }

        protected Conditional(Optional<Holder<LootItemCondition>> condition) {
            super(condition);
            predicates = each(condition);
        }

        @Override
        protected void validateCustom(ValidationContext context) {
        }

        /** Called on the mod's own class, which has it from here. */
        @SuppressWarnings("rawtypes")
        protected static <T extends LootItemConditionalFunction> Products.P1 commonFields(
                RecordCodecBuilder.Instance<T> fields) {
            return functionFields(fields);
        }

        static Builder<?> simple(Function<List<LootItemCondition>, LootItemFunction> made) {
            return simpleBuilder(condition -> made.apply(each(condition)));
        }

        static Optional<Holder<LootItemCondition>> conditionOf(LootItemConditionalFunction function) {
            return Hidden.read(LootItemConditionalFunction.class, "condition", function);
        }
    }

    @Instead(value = CONDITIONAL + ".commonFields", always = true)
    public static <T extends LootItemConditionalFunction> Products.P1<RecordCodecBuilder.Mu<T>, List<LootItemCondition>>
            functionFields(RecordCodecBuilder.Instance<T> fields) {
        return fields.group(CONDITIONS.forGetter(function -> each(Conditional.conditionOf(function))));
    }

    @Instead(value = CONDITIONAL + ".simpleBuilder", always = true)
    public static LootItemConditionalFunction.Builder<?> builder(
            Function<List<LootItemCondition>, LootItemFunction> made) {
        return Conditional.simple(made);
    }

    @Instead(CONDITIONAL + "$Builder.getConditions")
    public static List<LootItemCondition> conditions(LootItemConditionalFunction.Builder<?> builder) {
        return each((Optional<Holder<LootItemCondition>>) Hidden.call(LootItemConditionalFunction.Builder.class,
                "getCondition", builder));
    }

    // ------------------------------------------------------------------ entries

    /** The entry of several others mods extend. */
    @InPlaceOf(COMPOSITE)
    public abstract static class Composite extends CompositeEntryBase {
        protected final List<LootItemCondition> conditions;

        protected Composite(List<LootPoolEntryContainer> children, List<LootItemCondition> conditions) {
            super(children, together(conditions), Optional.empty());
            this.conditions = conditions;
        }

        protected Composite(List<LootPoolEntryContainer> children, Optional<Holder<LootItemCondition>> condition,
                Optional<Holder<LootItemFunction>> modifier) {
            super(children, condition, modifier);
            conditions = each(condition);
        }
    }

    /** The entry mods extend. */
    @InPlaceOf(ENTRY)
    public abstract static class Single extends LootPoolEntryContainer {
        protected final List<LootItemCondition> conditions;

        protected Single(List<LootItemCondition> conditions) {
            super(together(conditions), Optional.empty());
            this.conditions = conditions;
        }

        protected Single(Optional<Holder<LootItemCondition>> condition, Optional<Holder<LootItemFunction>> modifier) {
            super(condition, modifier);
            conditions = each(condition);
        }
    }

    @Instead(ENTRY + ".commonFields")
    public static <T extends LootPoolEntryContainer> Products.P1<RecordCodecBuilder.Mu<T>, List<LootItemCondition>>
            entryFields(RecordCodecBuilder.Instance<T> fields) {
        return fields.group(CONDITIONS.forGetter(OldLoot::conditionsOf));
    }

    @Instead(ENTRY + "$Builder.getConditions")
    public static List<LootItemCondition> conditions(LootPoolEntryContainer.Builder<?> builder) {
        return each((Optional<Holder<LootItemCondition>>) Hidden.call(LootPoolEntryContainer.Builder.class,
                "getCondition", builder));
    }

    private static List<LootItemCondition> conditionsOf(LootPoolEntryContainer entry) {
        return each(Hidden.read(LootPoolEntryContainer.class, "condition", entry));
    }

    /**
     * The codec of an entry made from its children and conditions. The maker
     * is a lambda in the form it had, which the game cannot call.
     */
    @Instead(value = COMPOSITE + ".createCodec", always = true)
    public static MapCodec<?> composite(CompositeEntryBase.CompositeEntryConstructor<?> made) {
        Codec<List<LootPoolEntryContainer>> children = LootPoolEntries.CODEC.listOf();
        return RecordCodecBuilder.<CompositeEntryBase>mapCodec(fields -> fields.group(
                children.optionalFieldOf("children", List.of()).forGetter(
                        entry -> Hidden.read(CompositeEntryBase.class, "children", entry)),
                CONDITIONS.forGetter(OldLoot::conditionsOf)).apply(fields, (entries, conditions) -> {
                    try {
                        var make = made.getClass().getMethod("create", List.class, List.class);
                        make.setAccessible(true);
                        return (CompositeEntryBase) make.invoke(made, entries, conditions);
                    } catch (NoSuchMethodException e) {
                        return made.create(entries, together(conditions), Optional.empty());
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                }));
    }
}
