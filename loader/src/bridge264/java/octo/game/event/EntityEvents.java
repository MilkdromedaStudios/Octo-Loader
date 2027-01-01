package octo.game.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.HitResult;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.transform.bridge.Asks;

/** What the loaders' patched entities tell mods of. */
public final class EntityEvents {
    private EntityEvents() {
    }

    // ---- coming and going

    @Asks("net/minecraft/world/level/entity/PersistentEntitySectionManager.addEntity"
            + "(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z")
    public static Boolean joins(Object manager, EntityAccess added, boolean loaded) {
        return added instanceof Entity entity
                ? Events.refused(Events.post("entity.EntityJoinLevelEvent", entity, entity.level(), loaded)) : null;
    }

    @Asks("net/minecraft/client/multiplayer/ClientLevel.addEntity(Lnet/minecraft/world/entity/Entity;)V")
    public static Object joinsClient(Object level, Entity entity) {
        return Events.stopped(Events.post("entity.EntityJoinLevelEvent", entity, level, false));
    }

    @Asks(value = "net/minecraft/server/level/ServerLevel$EntityCallbacks.onTrackingEnd"
            + "(Lnet/minecraft/world/entity/Entity;)V", after = true)
    public static void leaves(Object callbacks, Entity entity) {
        Events.post("entity.EntityLeaveLevelEvent", entity, entity.level());
    }

    @Asks(value = "net/minecraft/client/multiplayer/ClientLevel$EntityCallbacks.onTrackingEnd"
            + "(Lnet/minecraft/world/entity/Entity;)V", after = true)
    public static void leavesClient(Object callbacks, Entity entity) {
        Events.post("entity.EntityLeaveLevelEvent", entity, entity.level());
    }

    // ---- every tick

    @Asks("net/minecraft/server/level/ServerLevel.tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V")
    public static Object ticks(Object level, Entity entity) {
        return before(entity);
    }

    @Asks(value = "net/minecraft/server/level/ServerLevel.tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V",
            after = true)
    public static void ticked(Object level, Entity entity) {
        after(entity);
    }

    @Asks("net/minecraft/client/multiplayer/ClientLevel.tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V")
    public static Object ticksClient(Object level, Entity entity) {
        return before(entity);
    }

    @Asks(value = "net/minecraft/client/multiplayer/ClientLevel.tickNonPassenger"
            + "(Lnet/minecraft/world/entity/Entity;)V", after = true)
    public static void tickedClient(Object level, Entity entity) {
        after(entity);
    }

    @Asks("net/minecraft/server/level/ServerLevel.tickPassenger"
            + "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V")
    public static Object ticksRiding(Object level, Entity vehicle, Entity entity) {
        return entity.isRemoved() || entity.getVehicle() != vehicle ? null : before(entity);
    }

    @Asks(value = "net/minecraft/server/level/ServerLevel.tickPassenger"
            + "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V", after = true)
    public static void tickedRiding(Object level, Entity vehicle, Entity entity) {
        after(entity);
    }

    @Asks("net/minecraft/client/multiplayer/ClientLevel.tickPassenger"
            + "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V")
    public static Object ticksRidingClient(Object level, Entity vehicle, Entity entity) {
        return entity.isRemoved() || entity.getVehicle() != vehicle ? null : before(entity);
    }

    @Asks(value = "net/minecraft/client/multiplayer/ClientLevel.tickPassenger"
            + "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V", after = true)
    public static void tickedRidingClient(Object level, Entity vehicle, Entity entity) {
        after(entity);
    }

    private static Object before(Entity entity) {
        return Events.wanted("tick.EntityTickEvent$Pre")
                ? Events.stopped(Events.post("tick.EntityTickEvent$Pre", entity)) : null;
    }

    private static void after(Entity entity) {
        if (Events.wanted("tick.EntityTickEvent$Post")) {
            Events.post("tick.EntityTickEvent$Post", entity);
        }
    }

    // ---- what happens to them

    @Asks("net/minecraft/world/entity/Entity.startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z")
    public static Boolean mounts(Entity entity, Entity vehicle, boolean force, boolean told) {
        return vehicle == entity.getVehicle() ? null
                : Events.refused(Events.post("entity.EntityMountEvent", entity, vehicle, entity.level(), true));
    }

    @Asks("net/minecraft/world/entity/Entity.removeVehicle()V")
    public static Object dismounts(Entity entity) {
        return entity.getVehicle() == null ? null : Events.stopped(Events.post("entity.EntityMountEvent", entity,
                entity.getVehicle(), entity.level(), false));
    }

    @Asks("net/minecraft/world/entity/projectile/Projectile.hitTargetOrDeflectSelf"
            + "(Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/entity/projectile/ProjectileDeflection;")
    public static ProjectileDeflection lands(Projectile projectile, HitResult hit) {
        return Events.post("entity.ProjectileImpactEvent", projectile, hit).canceled() ? ProjectileDeflection.NONE
                : null;
    }

    @Asks("net/minecraft/world/entity/Entity.thunderHit"
            + "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LightningBolt;)V")
    public static Object struck(Entity entity, ServerLevel level, LightningBolt bolt) {
        return Events.stopped(Events.post("entity.EntityStruckByLightningEvent", entity, bolt));
    }

    // ---- between dimensions

    /** What a method answering nothing at all is given to answer: it may be told no more than that it was asked. */
    @Asks("net/minecraft/world/entity/Entity.teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)"
            + "Lnet/minecraft/world/entity/Entity;")
    public static Entity travels(Entity entity, TeleportTransition to) {
        return stays(entity, to) ? entity : null;
    }

    @Asks("net/minecraft/server/level/ServerPlayer.teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)"
            + "Lnet/minecraft/server/level/ServerPlayer;")
    public static ServerPlayer travelsPlayer(ServerPlayer player, TeleportTransition to) {
        return stays(player, to) ? player : null;
    }

    private static boolean stays(Entity entity, TeleportTransition to) {
        return !entity.isRemoved() && to.newLevel() != entity.level()
                && Events.post("entity.EntityTravelToDimensionEvent", entity, to.newLevel().dimension()).canceled();
    }

    // ---- who sees them

    @Asks(value = "net/minecraft/server/level/ServerEntity.addPairing(Lnet/minecraft/server/level/ServerPlayer;)V",
            after = true)
    public static void seen(Object tracker, ServerPlayer by) {
        if (Events.wanted("entity.player.PlayerEvent$StartTracking")) {
            Events.post("entity.player.PlayerEvent$StartTracking", by, tracked(tracker));
        }
    }

    @Asks(value = "net/minecraft/server/level/ServerEntity.removePairing(Lnet/minecraft/server/level/ServerPlayer;)V",
            after = true)
    public static void unseen(Object tracker, ServerPlayer by) {
        if (Events.wanted("entity.player.PlayerEvent$StopTracking")) {
            Events.post("entity.player.PlayerEvent$StopTracking", by, tracked(tracker));
        }
    }

    private static Entity tracked(Object tracker) {
        return Hidden.read(net.minecraft.server.level.ServerEntity.class, "entity", tracker);
    }
}
