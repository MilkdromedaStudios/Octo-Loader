package net.minecraft.world.level.gamerules;

import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/** The value of a rule that is on or off. */
public class GameRules$BooleanValue extends GameRules$Value<GameRules$BooleanValue> {
    private boolean value;

    public GameRules$BooleanValue(GameRules$Type<GameRules$BooleanValue> type, boolean value) {
        super(type);
        this.value = value;
    }

    public static GameRules$Type<GameRules$BooleanValue> create(boolean value) {
        return create(value, null);
    }

    public static GameRules$Type<GameRules$BooleanValue> create(boolean value,
            @Nullable BiConsumer<MinecraftServer, GameRules$BooleanValue> changed) {
        return new GameRules$Type<>(value, Integer.MIN_VALUE, Integer.MAX_VALUE,
                type -> new GameRules$BooleanValue(type, value), changed);
    }

    public boolean get() {
        return Boolean.TRUE.equals(read(value));
    }

    public void set(boolean now, @Nullable MinecraftServer server) {
        value = now;
        write(now, server);
    }

    @Override
    public String serialize() {
        return Boolean.toString(get());
    }

    @Override
    public int getCommandResult() {
        return get() ? 1 : 0;
    }

    @Override
    public void setFrom(GameRules$BooleanValue other, @Nullable MinecraftServer server) {
        set(other.get(), server);
    }
}
