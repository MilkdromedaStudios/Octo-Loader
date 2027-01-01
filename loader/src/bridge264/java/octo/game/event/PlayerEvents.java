package octo.game.event;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/** What the loaders' patched players, and the server's side of what they do, tell mods of. */
public final class PlayerEvents {
    private static final String INTERACT = "entity.player.PlayerInteractEvent$";
    private static final String MODE = "net/minecraft/server/level/ServerPlayerGameMode.";

    private PlayerEvents() {
    }

    // ---- what they do with their hands

    @Asks("net/minecraft/world/entity/player/Player.attack(Lnet/minecraft/world/entity/Entity;)V")
    public static Object attacks(Player player, Entity target) {
        return Events.stopped(Events.post("entity.player.AttackEntityEvent", player, target));
    }

    @Asks("net/minecraft/world/entity/player/Player.interactOn(Lnet/minecraft/world/entity/Entity;"
            + "Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/Vec3;)"
            + "Lnet/minecraft/world/InteractionResult;")
    public static InteractionResult interacts(Player player, Entity target, InteractionHand hand, Vec3 at) {
        if (player.isSpectator()) {
            return null;
        }

        // Two events where there is one now: the nearer first.
        InteractionResult specific = result(Events.post(INTERACT + "EntityInteractSpecific", player, hand, target, at));
        return specific != null ? specific : result(Events.post(INTERACT + "EntityInteract", player, hand, target, at));
    }

    static InteractionResult result(Fired fired) {
        return fired.canceled() ? fired.get("getCancellationResult", (InteractionResult) InteractionResult.PASS) : null;
    }

    @Asks(MODE + "useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;"
            + "Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;")
    public static InteractionResult usesOn(ServerPlayerGameMode mode, ServerPlayer player, Level level, ItemStack item,
            InteractionHand hand, BlockHitResult hit) {
        return result(Events.post(INTERACT + "RightClickBlock", player, hand, hit.getBlockPos(), hit));
    }

    @Asks(MODE + "useItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)"
            + "Lnet/minecraft/world/InteractionResult;")
    public static InteractionResult uses(ServerPlayerGameMode mode, ServerPlayer player, Level level, ItemStack item,
            InteractionHand hand) {
        return player.getCooldowns().isOnCooldown(item) ? null
                : result(Events.post(INTERACT + "RightClickItem", player, hand));
    }

    @Asks(MODE + "handleBlockBreakAction(Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;"
            + "Lnet/minecraft/core/Direction;II)V")
    public static Object hits(ServerPlayerGameMode mode, BlockPos pos, ServerboundPlayerActionPacket.Action action,
            Direction face, int top, int sequence) {
        ServerPlayer player = Hidden.read(ServerPlayerGameMode.class, "player", mode);
        String what = switch (action) {
            case START_DESTROY_BLOCK -> "START";
            case STOP_DESTROY_BLOCK -> "STOP";
            case ABORT_DESTROY_BLOCK -> "ABORT";
            default -> null;
        };

        if (what == null || !Events.wanted(INTERACT + "LeftClickBlock") || !player.isWithinBlockInteractionRange(pos, 1)) {
            return null;
        }

        Fired fired = leftClick(player, pos, face, what);

        if (!fired.canceled()) {
            return null;
        }

        player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(pos,
                player.level().getBlockState(pos)));
        return fired;
    }

    static Fired leftClick(Player player, BlockPos pos, Direction face, String action) {
        return Events.post(INTERACT + "LeftClickBlock", player, pos, face,
                Events.constant("event." + INTERACT + "LeftClickBlock$Action", action));
    }

    @Asks(value = "net/minecraft/world/entity/player/Player.getDestroySpeed"
            + "(Lnet/minecraft/world/level/block/state/BlockState;)F", after = true)
    public static float digs(Player player, BlockState state, float speed) {
        if (!Events.wanted("entity.player.PlayerEvent$BreakSpeed")) {
            return speed;
        }

        Fired fired = Events.post("entity.player.PlayerEvent$BreakSpeed", player, state, speed, null);
        return fired.canceled() ? -1 : fired.get("getNewSpeed", speed);
    }

    // ---- what they look at

    @Asks(value = "net/minecraft/world/item/ItemStack.getTooltipLines(Lnet/minecraft/world/item/Item$TooltipContext;"
            + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;",
            after = true)
    public static List<Component> reads(ItemStack item, Item.TooltipContext context, Player player, TooltipFlag flag,
            List<Component> lines) {
        if (!Events.wanted("entity.player.ItemTooltipEvent")) {
            return lines;
        }

        List<Component> open = new ArrayList<>(lines);
        Events.post("entity.player.ItemTooltipEvent", item, player, open, flag, context, item.getOrDefault(
                net.minecraft.core.component.DataComponents.TOOLTIP_DISPLAY,
                net.minecraft.world.item.component.TooltipDisplay.DEFAULT));
        return open;
    }

    @Asks(value = "net/minecraft/server/level/ServerPlayer.openMenu(Lnet/minecraft/world/MenuProvider;)"
            + "Ljava/util/OptionalInt;", after = true)
    public static OptionalInt opens(ServerPlayer player, net.minecraft.world.MenuProvider menu, OptionalInt opened) {
        if (opened.isPresent()) {
            Events.post("entity.player.PlayerContainerEvent$Open", player, player.containerMenu);
        }

        return opened;
    }

    @Asks("net/minecraft/server/level/ServerPlayer.doCloseContainer()V")
    public static Object closes(ServerPlayer player) {
        Events.post("entity.player.PlayerContainerEvent$Close", player, player.containerMenu);
        return null;
    }

    // ---- their lives

    @Asks(value = "net/minecraft/server/level/ServerPlayer.restoreFrom(Lnet/minecraft/server/level/ServerPlayer;Z)V",
            after = true)
    public static void copied(ServerPlayer player, ServerPlayer old, boolean all) {
        Events.post("entity.player.PlayerEvent$Clone", player, old, !all);
    }

    @Asks(value = "net/minecraft/server/players/PlayerList.respawn(Lnet/minecraft/server/level/ServerPlayer;Z"
            + "Lnet/minecraft/world/entity/Entity$RemovalReason;)Lnet/minecraft/server/level/ServerPlayer;",
            after = true)
    public static ServerPlayer returns(PlayerList players, ServerPlayer old, boolean all, Entity.RemovalReason why,
            ServerPlayer player) {
        Events.post("entity.player.PlayerEvent$PlayerRespawnEvent", player, all);
        return player;
    }

    @Asks(value = "net/minecraft/server/level/ServerPlayer.triggerDimensionChangeTriggers"
            + "(Lnet/minecraft/server/level/ServerLevel;)V", after = true)
    public static void travelled(ServerPlayer player, ServerLevel from) {
        Events.post("entity.player.PlayerEvent$PlayerChangedDimensionEvent", player, from.dimension(),
                player.level().dimension());
    }

    @Asks(value = "net/minecraft/server/players/PlayerList.reloadResources()V", after = true)
    public static void reloaded(PlayerList players) {
        Events.post("OnDatapackSyncEvent", players, null);
    }

    @Asks(value = "net/minecraft/server/players/PlayerList.placeNewPlayer(Lnet/minecraft/network/Connection;"
            + "Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/network/CommonListenerCookie;)V",
            after = true)
    public static void joined(PlayerList players, Object connection, ServerPlayer player, Object cookie) {
        Events.post("OnDatapackSyncEvent", players, player);
    }
}
