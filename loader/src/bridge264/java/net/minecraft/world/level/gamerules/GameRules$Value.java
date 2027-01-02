package net.minecraft.world.level.gamerules;

import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * The value of a game rule, as rules held it until they held the plain value.
 * One asked of a world's rules is that world's: read there, and set there.
 */
public abstract class GameRules$Value<T extends GameRules$Value<T>> {
    protected final GameRules$Type<T> type;
    protected @Nullable GameRules rules;
    protected @Nullable GameRule<?> rule;

    public GameRules$Value(GameRules$Type<T> type) {
        this.type = type;
    }

    /** The value of a rule in a world's rules. */
    public static GameRules$Value<?> of(GameRules rules, GameRule<?> rule) {
        Object now = rules.get(rule);
        GameRules$Value<?> value = now instanceof Integer number ? new GameRules$IntegerValue(null, number)
                : new GameRules$BooleanValue(null, Boolean.TRUE.equals(now));
        value.rules = rules;
        value.rule = rule;
        return value;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    protected Object read(Object own) {
        return rules == null ? own : rules.get((GameRule) rule);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    protected void write(Object value, @Nullable MinecraftServer server) {
        if (rules != null) {
            rules.set((GameRule) rule, value, server);
        } else {
            onChanged(server);
        }
    }

    @SuppressWarnings("unchecked")
    public void onChanged(@Nullable MinecraftServer server) {
        if (server != null && type != null && type.changed != null) {
            type.changed.accept(server, (T) this);
        }
    }

    public abstract int getCommandResult();

    public abstract String serialize();

    public abstract void setFrom(T other, @Nullable MinecraftServer server);

    @Override
    public String toString() {
        return serialize();
    }
}
