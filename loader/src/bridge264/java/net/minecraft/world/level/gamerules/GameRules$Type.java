package net.minecraft.world.level.gamerules;

import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Function;

/** What a mod's rule is: its first value, what it may be, and what to do when it changes. */
public class GameRules$Type<T extends GameRules$Value<T>> {
    public final Object first;
    public final int least;
    public final int most;
    public final @Nullable BiConsumer<MinecraftServer, T> changed;
    private final Function<GameRules$Type<T>, T> made;

    public GameRules$Type(Object first, int least, int most, Function<GameRules$Type<T>, T> made,
            @Nullable BiConsumer<MinecraftServer, T> changed) {
        this.first = first;
        this.least = least;
        this.most = most;
        this.made = made;
        this.changed = changed;
    }

    public T createRule() {
        return made.apply(this);
    }
}
