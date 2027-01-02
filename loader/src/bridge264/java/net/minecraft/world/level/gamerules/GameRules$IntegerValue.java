package net.minecraft.world.level.gamerules;

import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/** The value of a rule that is a number. */
public class GameRules$IntegerValue extends GameRules$Value<GameRules$IntegerValue> {
    private int value;

    public GameRules$IntegerValue(GameRules$Type<GameRules$IntegerValue> type, int value) {
        super(type);
        this.value = value;
    }

    public static GameRules$Type<GameRules$IntegerValue> create(int value) {
        return create(value, null);
    }

    public static GameRules$Type<GameRules$IntegerValue> create(int value,
            @Nullable BiConsumer<MinecraftServer, GameRules$IntegerValue> changed) {
        return create(value, Integer.MIN_VALUE, Integer.MAX_VALUE, changed);
    }

    public static GameRules$Type<GameRules$IntegerValue> create(int value, int least, int most,
            @Nullable BiConsumer<MinecraftServer, GameRules$IntegerValue> changed) {
        return new GameRules$Type<>(value, least, most, type -> new GameRules$IntegerValue(type, value), changed);
    }

    public int get() {
        return read(value) instanceof Integer number ? number : value;
    }

    public void set(int now, @Nullable MinecraftServer server) {
        value = now;
        write(now, server);
    }

    public boolean tryDeserialize(String text) {
        try {
            set(Integer.parseInt(text), null);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    @Override
    public String serialize() {
        return Integer.toString(get());
    }

    @Override
    public int getCommandResult() {
        return get();
    }

    @Override
    public void setFrom(GameRules$IntegerValue other, @Nullable MinecraftServer server) {
        set(other.get(), server);
    }
}
