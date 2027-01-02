package octo.game.level;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.Codec;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gamerules.GameRules$Type;
import net.minecraft.world.level.gamerules.GameRules$Value;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRuleTypeVisitor;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Game rules, from when each was a key to a value that was an object: read,
 * set and made that way still.
 */
@SuppressWarnings({ "unchecked", "rawtypes" })
public final class OldRules {
    private static final String RULES = "net/minecraft/world/level/gamerules/GameRules.";

    /** What mods do when a rule of theirs changes. */
    private static final Map<GameRule<?>, GameRules$Type<?>> MADE = new MapMaker().weakKeys().makeMap();

    private OldRules() {
    }

    /** Fire ticked or did not; now it has a distance, and none is not at all. */
    @Instead(value = RULES + "RULE_DOFIRETICK", kind = Instead.Kind.READ)
    public static GameRule<?> fire() {
        return GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER;
    }

    @Instead(value = RULES + "RULE_MINECART_MAX_SPEED", kind = Instead.Kind.READ)
    public static GameRule<?> minecarts() {
        return GameRules.MAX_MINECART_SPEED;
    }

    @Instead(RULES + "getBoolean")
    public static boolean isOn(GameRules rules, GameRule<?> rule) {
        return rules instanceof Wrapped wrapped ? wrapped.getBoolean(rule) : on(rule == null ? null : rules.get(rule));
    }

    @Instead(RULES + "getInt")
    public static int number(GameRules rules, GameRule<?> rule) {
        return rules instanceof Wrapped wrapped ? wrapped.getInt(rule) : of(rule == null ? null : rules.get(rule));
    }

    private static boolean on(Object value) {
        return value instanceof Number number ? number.intValue() != 0 : Boolean.TRUE.equals(value);
    }

    private static int of(Object value) {
        return value instanceof Number number ? number.intValue() : Boolean.TRUE.equals(value) ? 1 : 0;
    }

    @Instead(RULES + "getRule")
    public static GameRules$Value<?> value(GameRules rules, GameRule<?> rule) {
        return rules instanceof Wrapped wrapped ? wrapped.getRule(rule) : GameRules$Value.of(rules, rule);
    }

    /** The rules a mod extends, to answer some of a world's its own way. */
    @InPlaceOf("net/minecraft/world/level/gamerules/GameRules")
    public static class Wrapped extends GameRules {
        private final ThreadLocal<Boolean> own = ThreadLocal.withInitial(() -> false);

        protected Wrapped() {
            this(FeatureFlags.DEFAULT_FLAGS);
        }

        protected Wrapped(FeatureFlagSet features) {
            super(features);
        }

        private Object kept(GameRule<?> rule) {
            return rule == null ? null : super.get(rule);
        }

        public boolean getBoolean(GameRule<?> rule) {
            return on(kept(rule));
        }

        public int getInt(GameRule<?> rule) {
            return of(kept(rule));
        }

        public GameRules$Value<?> getRule(GameRule<?> rule) {
            return GameRules$Value.of(this, rule);
        }

        /** What the game asks now, answered by what it asked then. */
        @Override
        public <T> T get(GameRule<T> rule) {
            if (own.get()) {
                return super.get(rule);
            }

            own.set(true);

            try {
                return rule.valueClass() == Boolean.class ? (T) (Object) getBoolean(rule)
                        : rule.valueClass() == Integer.class ? (T) (Object) getInt(rule) : super.get(rule);
            } finally {
                own.set(false);
            }
        }
    }

    // ------------------------------------------------------------------ a mod's own

    @Instead(value = RULES + "register", descriptor = "(Ljava/lang/String;"
            + "Lnet/minecraft/world/level/gamerules/GameRuleCategory;"
            + "Lnet/minecraft/world/level/gamerules/GameRules$Type;)Lnet/minecraft/world/level/gamerules/GameRule;")
    public static GameRule<?> register(String name, GameRuleCategory category, GameRules$Type<?> type) {
        Identifier id = id(name);
        GameRule<?> known = BuiltInRegistries.GAME_RULE.getValue(id);

        if (known != null) {
            return known;
        }

        GameRule<?> rule;

        if (type.first instanceof Integer first) {
            MinMaxBounds.Bounds<Integer> bounds = MinMaxBounds.Bounds.between(type.least, type.most);
            rule = new GameRule<>(category, GameRuleType.INT, new IntegerArgument(bounds),
                    GameRuleTypeVisitor::visitInteger, ExtraCodecs.inRange(Codec.INT, bounds.asRange()),
                    value -> value, first, FeatureFlagSet.of());
        } else {
            rule = new GameRule<>(category, GameRuleType.BOOL, BooleanArgument.INSTANCE,
                    GameRuleTypeVisitor::visitBoolean, Codec.BOOL, value -> value ? 1 : 0, (Boolean) type.first,
                    FeatureFlagSet.of());
        }

        MADE.put(rule, type);
        return Registry.register(BuiltInRegistries.GAME_RULE, id, rule);
    }

    /** {@code accessories.keepAccessoryInventory} as {@code accessories:keep_accessory_inventory}. */
    static Identifier id(String name) {
        String plain = name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_.:/-]", "_");
        int colon = plain.indexOf(':');

        if (colon < 0) {
            colon = plain.indexOf('.');
        }

        return colon <= 0 ? Identifier.withDefaultNamespace(plain)
                : Identifier.fromNamespaceAndPath(plain.substring(0, colon), plain.substring(colon + 1)
                        .replace(':', '_'));
    }

    @Asks(value = "net/minecraft/server/MinecraftServer.onGameRuleChanged("
            + "Lnet/minecraft/world/level/gamerules/GameRule;Ljava/lang/Object;)V")
    public static Object changed(MinecraftServer server, GameRule<?> rule, Object value) {
        GameRules$Type<?> type = MADE.get(rule);

        if (type != null && type.changed != null) {
            ((BiConsumer) type.changed).accept(server, GameRules$Value.of(server.getGameRules(), rule));
        }

        return null;
    }
}
