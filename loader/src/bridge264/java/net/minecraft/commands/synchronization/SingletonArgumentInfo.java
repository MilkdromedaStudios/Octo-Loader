package net.minecraft.commands.synchronization;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.Function;
import java.util.function.Supplier;

/** A kind of argument there is nothing to tell about but that it is one. */
public class SingletonArgumentInfo<A extends ArgumentType<?>>
        implements ArgumentTypeInfo<A, SingletonArgumentInfo<A>.Template> {
    private final Template only;

    private SingletonArgumentInfo(Function<CommandBuildContext, A> made) {
        this.only = new Template(made);
    }

    public static <T extends ArgumentType<?>> SingletonArgumentInfo<T> contextFree(Supplier<T> made) {
        return new SingletonArgumentInfo<>(context -> made.get());
    }

    public static <T extends ArgumentType<?>> SingletonArgumentInfo<T> contextAware(
            Function<CommandBuildContext, T> made) {
        return new SingletonArgumentInfo<>(made);
    }

    @Override
    public void serializeToNetwork(Template template, FriendlyByteBuf out) {
    }

    @Override
    public void serializeToJson(Template template, JsonObject out) {
    }

    @Override
    public Template deserializeFromNetwork(FriendlyByteBuf in) {
        return only;
    }

    @Override
    public Template unpack(A argument) {
        return only;
    }

    public final class Template implements ArgumentTypeInfo.Template<A> {
        private final Function<CommandBuildContext, A> made;

        public Template(Function<CommandBuildContext, A> made) {
            this.made = made;
        }

        @Override
        public A instantiate(CommandBuildContext context) {
            return made.apply(context);
        }

        @Override
        public ArgumentTypeInfo<A, ?> type() {
            return SingletonArgumentInfo.this;
        }
    }
}
