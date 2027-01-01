package octo.game.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.PermissionSetSupplier;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.function.Predicate;

/**
 * The game keeps the commands it runs apart from those it suggests, and the
 * second are asked about without the source that runs them. What a mod wrote
 * was written for that source, so it is given one.
 */
public final class Sources {
    private Sources() {
    }

    /** The source a mod expects, for whoever a suggestion is for; on a client, what there is. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static <S> CommandContext<S> old(CommandContext<?> context) {
        CommandSourceStack source = stack(context.getSource());
        return source == null ? (CommandContext<S>) context : ((CommandContext) context).copyFor(source);
    }

    private static CommandSourceStack stack(Object source) {
        if (source instanceof CommandSourceStack stack) {
            return stack;
        }

        return source instanceof SuggestionContext suggestions && suggestions.entity() instanceof ServerPlayer player
                ? player.createCommandSourceStack() : null;
    }

    @Asks("net/minecraft/commands/suggestions/CustomSuggestion.castOrThrow"
            + "(Lcom/mojang/brigadier/suggestion/SuggestionProvider;)"
            + "Lnet/minecraft/commands/suggestions/CustomSuggestion$BrigadierWrapper;")
    public static CustomSuggestion.BrigadierWrapper<?> suggestions(SuggestionProvider<?> original) {
        if (original instanceof CustomSuggestion.BrigadierWrapper<?>) {
            return null;
        }

        ServerOnlyCustomSuggestion asked = (server, context, builder) ->
                original.getSuggestions(old(context), builder);
        return new CustomSuggestion.BrigadierWrapper<>(asked);
    }

    /** Whether someone may do what took this level, from 0 for everyone to 4. */
    public static boolean allows(net.minecraft.server.permissions.PermissionSet permissions, int level) {
        return level <= 0 || permissions.hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(
                net.minecraft.server.permissions.PermissionLevel.byId(level)));
    }

    @Instead("net/minecraft/commands/CommandSourceStack.hasPermission")
    public static boolean allows(CommandSourceStack source, int level) {
        return allows(source.permissions(), level);
    }

    /** Who may use a command, which a mod says with any test at all. */
    @Asks("net/minecraft/commands/CommandBox.convertNodePermissionCheck(Ljava/util/function/Predicate;)"
            + "Ljava/util/function/Predicate;")
    public static Predicate<?> permission(Predicate<?> original) {
        if (original instanceof PermissionProviderCheck<?> || original instanceof Carried) {
            return null;
        }

        return new Carried(original);
    }

    /** The same test, asked where the game lists what each command needs. */
    @Asks("net/minecraft/commands/CommandBox.canNodeRun(Lcom/mojang/brigadier/tree/CommandNode;"
            + "Lnet/minecraft/server/permissions/PermissionSetSupplier;)Z")
    public static Boolean canRun(CommandNode<?> node, PermissionSetSupplier source) {
        return node.getRequirement() instanceof Carried carried ? carried.test(source) : null;
    }

    private record Carried(Predicate<?> original) implements Predicate<PermissionSetSupplier> {
        @SuppressWarnings({"unchecked", "rawtypes"})
        @Override
        public boolean test(PermissionSetSupplier source) {
            CommandSourceStack stack = stack(source);

            try {
                return ((Predicate) original).test(stack == null ? source : stack);
            } catch (ClassCastException e) {
                // Written for a source this is not: the server, which has one, will say.
                return true;
            }
        }
    }
}
