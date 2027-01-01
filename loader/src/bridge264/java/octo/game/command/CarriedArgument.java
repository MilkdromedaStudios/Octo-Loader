package octo.game.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.flag.FeatureFlags;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

/**
 * An argument of a mod's command, which is Brigadier's own kind, as the game's
 * commands hold one.
 *
 * <p>The client is told of it by the {@code ArgumentTypeInfo} the mod
 * registered; of one without any it is told that it is a word.
 */
public record CarriedArgument<T>(ArgumentType<T> original) implements SerializableArgument.ContextFree<T> {
    public static final SerializableArgument.Type<CarriedArgument<?>> TYPE = new SerializableArgument.Type<>(
            MapCodec.<CarriedArgument<?>>unit(new CarriedArgument<>(StringArgumentType.word()))
                    .validate(any -> DataResult.error(() -> "a mod's argument cannot be written as data")),
            StreamCodec.ofMember(CarriedArgument::write, CarriedArgument::read));

    /** Last, so that the game's own kinds keep the ids every other server and client gives them. */
    @Asks(value = "net/minecraft/commands/arguments/SerializableArgumentTypes.bootstrap"
            + "(Lnet/minecraft/core/WritableRegistry;)V", after = true)
    public static void register(WritableRegistry<SerializableArgument.Type<?>> registry) {
        Registry.register(registry, "octo:argument", TYPE);
    }

    @Asks("net/minecraft/commands/arguments/SerializableArgument.castOrThrow"
            + "(Lcom/mojang/brigadier/arguments/ArgumentType;)"
            + "Lnet/minecraft/commands/arguments/SerializableArgument$BrigadierWrapper;")
    public static SerializableArgument.BrigadierWrapper<?> wrapped(ArgumentType<?> original) {
        return original instanceof SerializableArgument.BrigadierWrapper<?> ? null
                : (SerializableArgument.BrigadierWrapper<?>) asGame(original);
    }

    private static ArgumentType<?> asGame(ArgumentType<?> original) {
        if (original instanceof BoolArgumentType) {
            return BooleanArgument.bool();
        } else if (original instanceof IntegerArgumentType range) {
            return IntegerArgument.integer(range.getMinimum(), range.getMaximum());
        } else if (original instanceof LongArgumentType range) {
            return LongArgument.longArg(range.getMinimum(), range.getMaximum());
        } else if (original instanceof FloatArgumentType range) {
            return FloatArgument.floatArg(range.getMinimum(), range.getMaximum());
        } else if (original instanceof DoubleArgumentType range) {
            return DoubleArgument.doubleArg(range.getMinimum(), range.getMaximum());
        } else if (original instanceof StringArgumentType string) {
            return switch (string.getType()) {
                case SINGLE_WORD -> StringArgument.word();
                case QUOTABLE_PHRASE -> StringArgument.string();
                case GREEDY_PHRASE -> StringArgument.greedyString();
            };
        }

        return new CarriedArgument<>(original).toBrigadier();
    }

    @Override
    public T parse(StringReader reader) throws CommandSyntaxException {
        return original.parse(reader);
    }

    @Override
    public CompletableFuture<Suggestions> listSuggestions(CommandContext<? extends SuggestionContext> context,
            SuggestionsBuilder builder) {
        return original.listSuggestions(context, builder);
    }

    @Override
    public Collection<String> getExamples() {
        return original.getExamples();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public SerializableArgument.Type<? extends SerializableArgument.ContextFree<T>> type() {
        return (SerializableArgument.Type) TYPE;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void write(RegistryFriendlyByteBuf out) {
        ArgumentTypeInfo info = ArgumentTypeInfos.BY_CLASS.get(original.getClass());
        int id = info == null ? -1 : ((Registry) BuiltInRegistries.COMMAND_ARGUMENT_TYPE).getId(info);
        out.writeVarInt(id + 1);

        if (id >= 0) {
            info.serializeToNetwork(info.unpack(original), out);
        }
    }

    private static CarriedArgument<?> read(RegistryFriendlyByteBuf in) {
        int id = in.readVarInt() - 1;

        if (id >= 0 && ((Registry<?>) BuiltInRegistries.COMMAND_ARGUMENT_TYPE).byId(id)
                instanceof ArgumentTypeInfo<?, ?> info) {
            return new CarriedArgument<>(info.deserializeFromNetwork(in)
                    .instantiate(CommandBuildContext.simple(FeatureFlags.DEFAULT_FLAGS)));
        }

        return new CarriedArgument<>(StringArgumentType.word());
    }
}
