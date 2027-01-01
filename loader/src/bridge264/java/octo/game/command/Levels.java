package octo.game.command;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.permissions.PermissionCheck;
import octo.game.data.Registers;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Collection;

/** What commands could be asked that is somewhere else now. */
public final class Levels {
    private Levels() {
    }

    @Instead(value = "net/minecraft/commands/Commands.LEVEL_ALL", kind = Instead.Kind.READ)
    public static PermissionCheck all() {
        return CommandPermissionLevels.LEVEL_ALL;
    }

    @Instead(value = "net/minecraft/commands/Commands.LEVEL_MODERATORS", kind = Instead.Kind.READ)
    public static PermissionCheck moderators() {
        return CommandPermissionLevels.LEVEL_MODERATORS;
    }

    @Instead(value = "net/minecraft/commands/Commands.LEVEL_GAMEMASTERS", kind = Instead.Kind.READ)
    public static PermissionCheck gamemasters() {
        return CommandPermissionLevels.LEVEL_GAMEMASTERS;
    }

    @Instead(value = "net/minecraft/commands/Commands.LEVEL_ADMINS", kind = Instead.Kind.READ)
    public static PermissionCheck admins() {
        return CommandPermissionLevels.LEVEL_ADMINS;
    }

    @Instead(value = "net/minecraft/commands/Commands.LEVEL_OWNERS", kind = Instead.Kind.READ)
    public static PermissionCheck owners() {
        return CommandPermissionLevels.LEVEL_OWNERS;
    }

    @Instead("net/minecraft/commands/CommandSourceStack.registryAccess")
    public static RegistryAccess registryAccess(CommandSourceStack source) {
        return source.getServer().registryAccess();
    }

    @Instead("net/minecraft/commands/CommandSourceStack.getOnlinePlayerNames")
    public static Collection<String> playerNames(CommandSourceStack source) {
        return java.util.List.of(source.getServer().getPlayerNames());
    }

    @Instead("net/minecraft/commands/CommandSourceStack.getAllTeams")
    public static Collection<String> teams(CommandSourceStack source) {
        return source.getServer().getScoreboard().getTeamNames();
    }

    @Instead("net/minecraft/commands/suggestions/SuggestionContext.registryAccess")
    public static RegistryAccess registryAccess(SuggestionContext source) {
        return source.server() != null ? source.server().registryAccess()
                : source.level() != null ? source.level().registryAccess() : Registers.access(source.holderLookups());
    }

    @Instead("net/minecraft/commands/suggestions/SuggestionContext.getOnlinePlayerNames")
    public static Collection<String> playerNames(SuggestionContext source) {
        return source.onlinePlayerNames();
    }

    @Instead("net/minecraft/commands/suggestions/SuggestionContext.getAllTeams")
    public static Collection<String> teams(SuggestionContext source) {
        return source.allTeams();
    }
}
