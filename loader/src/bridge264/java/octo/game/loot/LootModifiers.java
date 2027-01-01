package octo.game.loot;

import com.mojang.datafixers.Products;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctions;
import net.minecraft.world.level.storage.loot.predicates.AllOfCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Supplies;

import java.util.List;
import java.util.Optional;

/**
 * NeoForge's loot modifiers as they were: a list of conditions, where there is
 * one now and a priority besides.
 */
public final class LootModifiers {
    private static final String MODIFIER = "net/neoforged/neoforge/common/loot/LootModifier";

    /** What names a condition or a function was called as what it is before 26.x called it a type. */
    private static <T> Codec<T> renamed(Codec<T> codec, String before) {
        return new Codec<>() {
            @Override
            public <V> DataResult<Pair<T, V>> decode(DynamicOps<V> ops, V input) {
                Dynamic<V> value = new Dynamic<>(ops, input);

                if (value.get("type").result().isEmpty() && value.get(before).result().isPresent()) {
                    value = value.renameField(before, "type");
                }

                return codec.decode(ops, value.getValue());
            }

            @Override
            public <V> DataResult<V> encode(T input, DynamicOps<V> ops, V prefix) {
                return codec.encode(input, ops, prefix);
            }
        };
    }

    private static final Codec<LootItemCondition[]> CONDITIONS = renamed(LootItemCondition.DIRECT_CODEC, "condition")
            .listOf().xmap(list -> list.toArray(LootItemCondition[]::new), List::of);
    private static final Codec<LootItemFunction> FUNCTION = renamed(LootItemFunctions.DIRECT_CODEC, "function");

    private LootModifiers() {
    }

    @Instead(value = MODIFIER + ".LOOT_CONDITIONS_CODEC", kind = Instead.Kind.READ)
    public static Codec<LootItemCondition[]> conditionsCodec() {
        return CONDITIONS;
    }

    @Instead(value = "net/minecraft/world/level/storage/loot/functions/LootItemFunctions.ROOT_CODEC",
            kind = Instead.Kind.READ)
    public static Codec<LootItemFunction> functionCodec() {
        return FUNCTION;
    }

    @Instead(MODIFIER + ".codecStart")
    public static <T> Products.P1<RecordCodecBuilder.Mu<T>, LootItemCondition[]> codecStart(
            RecordCodecBuilder.Instance<T> instance) {
        return instance.group(CONDITIONS.fieldOf("conditions").forGetter(LootModifiers::conditions));
    }

    @Instead(value = MODIFIER + ".conditions", kind = Instead.Kind.READ,
            descriptor = "(L" + MODIFIER + ";)[Lnet/minecraft/world/level/storage/loot/predicates/LootItemCondition;")
    public static LootItemCondition[] conditions(Object modifier) {
        try {
            Optional<Holder<LootItemCondition>> condition = Hidden.read(Class.forName(MODIFIER.replace('/', '.'),
                    false, modifier.getClass().getClassLoader()), "condition", modifier);
            return condition.map(holder -> new LootItemCondition[] { holder.value() })
                    .orElseGet(() -> new LootItemCondition[0]);
        } catch (ClassNotFoundException e) {
            return new LootItemCondition[0];
        }
    }

    @Converts
    public static Optional<Holder<LootItemCondition>> condition(LootItemCondition[] conditions) {
        return conditions == null || conditions.length == 0 ? Optional.empty()
                : Optional.of(Holder.direct(conditions.length == 1 ? conditions[0]
                        : AllOfCondition.allOf(HolderSet.direct(Holder::direct, conditions))));
    }

    /** One that says nothing of its place has the one NeoForge gives by default. */
    @Supplies(MODIFIER)
    public static int priority() {
        return 1000;
    }
}
