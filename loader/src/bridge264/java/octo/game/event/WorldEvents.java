package octo.game.event;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.forge.GameEvents;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.ArrayList;
import java.util.List;

/** What the loaders' patched levels, blocks and data tell mods of. */
public final class WorldEvents {
    private static final String DROPS = "net/minecraft/world/level/block/Block.dropResources("
            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;"
            + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V";
    private static final String PLACES = "net/minecraft/world/item/BlockItem.placeBlock("
            + "Lnet/minecraft/world/item/context/BlockPlaceContext;"
            + "Lnet/minecraft/world/level/block/state/BlockState;)Z";

    private WorldEvents() {
    }

    // ---- blocks

    @Asks("net/minecraft/server/level/ServerPlayerGameMode.destroyBlock(Lnet/minecraft/core/BlockPos;)Z")
    public static Boolean breaks(ServerPlayerGameMode mode, BlockPos pos) {
        if (!Events.wanted("level.block.BreakBlockEvent")) {
            return null;
        }

        ServerPlayer player = Hidden.read(ServerPlayerGameMode.class, "player", mode);
        BlockState state = player.level().getBlockState(pos);
        Fired fired = Events.post("level.block.BreakBlockEvent", player.level(), pos, state, player);

        if (!fired.canceled()) {
            return null;
        }

        player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(pos, state));
        return false;
    }

    private static final ThreadLocal<Object> BEFORE = new ThreadLocal<>();

    @Asks(PLACES)
    public static Boolean places(Object item, BlockPlaceContext context, BlockState state) {
        BEFORE.set(context.getLevel().isClientSide() || !Events.wanted("level.BlockEvent$EntityPlaceEvent") ? null
                : snapshot(context));
        return null;
    }

    /** NeoForge's picture of a block, made by its own method for it. */
    private static Object snapshot(BlockPlaceContext context) {
        Class<?> type = GameEvents.type("net.neoforged.neoforge.common.util.BlockSnapshot");

        if (type == null) {
            type = GameEvents.type("net.minecraftforge.common.util.BlockSnapshot");
        }

        return type == null ? null : Hidden.call(type, "create", null, context.getLevel().dimension(),
                context.getLevel(), context.getClickedPos());
    }

    @Asks(value = PLACES, after = true)
    public static boolean placed(Object item, BlockPlaceContext context, BlockState state, boolean placed) {
        Object before = BEFORE.get();
        BEFORE.remove();

        if (!placed || before == null) {
            return placed;
        }

        BlockPos pos = context.getClickedPos();
        BlockState against = context.getLevel().getBlockState(pos.relative(context.getClickedFace().getOpposite()));

        if (!Events.post("level.BlockEvent$EntityPlaceEvent", before, against, context.getPlayer()).canceled()) {
            return true;
        }

        context.getLevel().setBlock(pos, (BlockState) Hidden.call(before.getClass(), "getState", before), 18);
        return false;
    }

    @Asks(DROPS)
    public static Object drops(BlockState state, Level level, BlockPos pos, BlockEntity blockEntity, Entity breaker,
            ItemStack tool) {
        if (level instanceof ServerLevel && Events.wanted("level.BlockDropsEvent")) {
            Drops.collect(pos);
        }

        return null;
    }

    @Asks(value = DROPS, after = true)
    public static void dropped(BlockState state, Level level, BlockPos pos, BlockEntity blockEntity, Entity breaker,
            ItemStack tool) {
        List<ItemEntity> drops = Drops.collected(pos);

        if (drops != null && !Events.post("level.BlockDropsEvent", level, pos, state, blockEntity, drops, breaker,
                tool).canceled()) {
            drops.forEach(level::addFreshEntity);
        }
    }

    @Asks(value = "net/minecraft/world/level/ServerExplosion.calculateExplodedPositions()Ljava/util/List;",
            after = true)
    public static List<BlockPos> explodes(ServerExplosion explosion, List<BlockPos> blocks) {
        if (!Events.wanted("level.ExplosionEvent$Detonate")) {
            return blocks;
        }

        List<BlockPos> open = new ArrayList<>(blocks);
        Events.post("level.ExplosionEvent$Detonate", explosion.level(), explosion, new ArrayList<Entity>(), open);
        return open;
    }

    // ---- data

    @Asks(value = "net/minecraft/server/ReloadableServerResources.listeners()Ljava/util/List;", after = true)
    public static List<PreparableReloadListener> listeners(ReloadableServerResources resources,
            List<PreparableReloadListener> listeners) {
        HolderLookup.Provider registries = resources.fullRegistries().lookup();
        Fired fired = Events.post("AddReloadListenerEvent", resources,
                registries instanceof RegistryAccess access ? access : null);
        List<PreparableReloadListener> added = fired.get("getListeners", List.of());

        if (added.isEmpty()) {
            return listeners;
        }

        List<PreparableReloadListener> all = new ArrayList<>(listeners);
        all.addAll(octo.game.data.ModListener.all(added));
        return all;
    }

    @Asks(value = "net/minecraft/server/ReloadableServerResources.updateComponentsAndStaticRegistryTags()V",
            after = true)
    public static void tagged(ReloadableServerResources resources) {
        if (Events.wanted("TagsUpdatedEvent$ServerDataLoad")) {
            HolderLookup.Provider registries = resources.fullRegistries().lookup();
            Events.post("TagsUpdatedEvent$ServerDataLoad", resources,
                    registries instanceof RegistryAccess access ? access : null);
        }
    }
}
