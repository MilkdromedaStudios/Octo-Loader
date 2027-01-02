package octo.game.entity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartFurnace;
import net.minecraft.world.entity.vehicle.minecart.OldMinecartBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** Entities written to and made from tags, and the odd thing each kind of them was asked. */
public final class Kept {
    private static final String ENTITY = "net/minecraft/world/entity/Entity.";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity.";
    private static final String TYPE = "net/minecraft/world/entity/EntityType.";
    private static final String CART = "net/minecraft/world/entity/vehicle/minecart/AbstractMinecart.";

    private Kept() {
    }

    private interface Writes {
        boolean to(net.minecraft.world.level.storage.ValueOutput output);
    }

    private static boolean write(Entity entity, CompoundTag tag, Writes writes) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());

        if (!writes.to(output)) {
            return false;
        }

        tag.merge(output.buildResult());
        return true;
    }

    @Instead(ENTITY + "save")
    public static boolean save(Entity entity, CompoundTag tag) {
        return write(entity, tag, entity::save);
    }

    @Instead(ENTITY + "saveAsPassenger")
    public static boolean saveAsPassenger(Entity entity, CompoundTag tag) {
        return write(entity, tag, entity::saveAsPassenger);
    }

    @Instead(TYPE + "by")
    public static Optional<EntityType<?>> type(CompoundTag tag) {
        return tag.getString("id").flatMap(Living::type);
    }

    @Instead(TYPE + "loadEntityRecursive")
    public static Entity load(CompoundTag tag, Level level, Function<Entity, Entity> made) {
        return EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(),
                tag), level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false), made::apply);
    }

    /** Set where its motion is to be told to those who see it. */
    @Instead(value = ENTITY + "hurtMarked", kind = Instead.Kind.WRITE)
    public static void pushed(Entity entity, boolean pushed) {
        entity.syncVelocity = pushed;
    }

    @Instead(value = ENTITY + "hurtMarked", kind = Instead.Kind.READ)
    public static boolean pushed(Entity entity) {
        return entity.syncVelocity;
    }

    @Instead(ENTITY + "kill")
    public static void kill(Entity entity) {
        if (entity.level() instanceof net.minecraft.server.level.ServerLevel level) {
            entity.kill(level);
        }
    }

    @Instead({ ENTITY + "lerpTo" })
    public static void lerpTo(Entity entity, double x, double y, double z, float yaw, float pitch, int steps) {
        entity.moveOrInterpolateTo(new Vec3(x, y, z), yaw, pitch);
    }

    /** NeoForge's count of ticks a dropped item stays; the game's own is fixed. */
    @Instead(value = "net/minecraft/world/entity/item/ItemEntity.lifespan", kind = Instead.Kind.READ)
    public static int lifespan(ItemEntity item) {
        return 6000;
    }

    /** Kept for good where a mod asked for longer than any item stays. */
    @Instead(value = "net/minecraft/world/entity/item/ItemEntity.lifespan", kind = Instead.Kind.WRITE)
    public static void lifespan(ItemEntity item, int ticks) {
        if (ticks >= Short.MAX_VALUE) {
            item.setUnlimitedLifetime();
        }
    }

    @Instead(LIVING + "randomTeleport")
    public static boolean randomTeleport(LivingEntity entity, double x, double y, double z, boolean particles) {
        return entity.randomTeleport(x, y, z, particles, state -> false);
    }

    @Instead(LIVING + "canTakeItem")
    public static boolean canTake(LivingEntity entity, ItemStack stack) {
        EquipmentSlot slot = entity.getEquipmentSlotForItem(stack);
        return entity.getItemBySlot(slot).isEmpty();
    }

    @Instead({ LIVING + "getAllSlots" })
    public static Iterable<ItemStack> worn(LivingEntity entity) {
        return java.util.Arrays.stream(EquipmentSlot.values()).map(entity::getItemBySlot).toList();
    }

    @Instead(LIVING + "getArmorSlots")
    public static Iterable<ItemStack> armour(LivingEntity entity) {
        return java.util.stream.Stream.of(EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD).map(entity::getItemBySlot).toList();
    }

    @Instead(LIVING + "getHandSlots")
    public static Iterable<ItemStack> held(LivingEntity entity) {
        return List.of(entity.getMainHandItem(), entity.getOffhandItem());
    }

    @Instead("net/minecraft/world/entity/NeutralMob.getPersistentAngerTarget")
    public static UUID angryAt(NeutralMob mob) {
        EntityReference<LivingEntity> target = mob.getPersistentAngerTarget();
        return target == null ? null : target.getUUID();
    }

    @Instead("net/minecraft/world/entity/animal/sheep/Sheep.shear")
    public static void shear(Sheep sheep, SoundSource source) {
        if (sheep.level() instanceof net.minecraft.server.level.ServerLevel level) {
            sheep.shear(level, source, new ItemStack(Items.SHEARS));
        }
    }

    @Instead("net/minecraft/world/entity/ai/memory/ExpirableValue.getValue")
    public static Object value(ExpirableValue<?> memory) {
        return memory.value();
    }

    @Instead("net/minecraft/world/entity/ai/memory/ExpirableValue.canExpire")
    public static boolean expires(ExpirableValue<?> memory) {
        return memory.timeToLive().isPresent();
    }

    @Instead("net/minecraft/world/entity/ai/memory/ExpirableValue.getTimeToLive")
    public static long lasts(ExpirableValue<?> memory) {
        return memory.timeToLive().orElse(Long.MAX_VALUE);
    }

    private static OldMinecartBehavior rails(AbstractMinecart cart) {
        return cart.getBehavior() instanceof OldMinecartBehavior rails ? rails : new OldMinecartBehavior(cart);
    }

    @Instead(CART + "getPos")
    public static Vec3 onRail(AbstractMinecart cart, double x, double y, double z) {
        return rails(cart).getPos(x, y, z);
    }

    @Instead(CART + "getPosOffs")
    public static Vec3 onRail(AbstractMinecart cart, double x, double y, double z, double ahead) {
        return rails(cart).getPosOffs(x, y, z, ahead);
    }

    @Instead(CART + "canUseRail")
    public static boolean usesRails(AbstractMinecart cart) {
        return true;
    }

    @Instead(CART + "canBeRidden")
    public static boolean rides(AbstractMinecart cart) {
        return cart.isRideable();
    }

    @Instead(CART + "getCurrentRailPosition")
    public static BlockPos rail(AbstractMinecart cart) {
        return cart.getCurrentBlockPosOrRailBelow();
    }

    /** NeoForge's: as fast as the rail lets it go, which is the game's own limit. */
    @Instead(CART + "getMaxSpeedWithRail")
    public static double maxSpeed(AbstractMinecart cart) {
        return cart.level() instanceof net.minecraft.server.level.ServerLevel level
                ? rails(cart).getMaxSpeed(level) : 0.4;
    }

    @Instead(value = "net/minecraft/world/entity/vehicle/minecart/MinecartFurnace.xPush", kind = Instead.Kind.READ)
    public static double pushX(MinecartFurnace cart) {
        return cart.push.x;
    }

    @Instead(value = "net/minecraft/world/entity/vehicle/minecart/MinecartFurnace.zPush", kind = Instead.Kind.READ)
    public static double pushZ(MinecartFurnace cart) {
        return cart.push.z;
    }

    @Instead(value = "net/minecraft/world/entity/vehicle/minecart/MinecartFurnace.xPush", kind = Instead.Kind.WRITE)
    public static void pushX(MinecartFurnace cart, double x) {
        cart.push = new Vec3(x, 0, cart.push.z);
    }

    @Instead(value = "net/minecraft/world/entity/vehicle/minecart/MinecartFurnace.zPush", kind = Instead.Kind.WRITE)
    public static void pushZ(MinecartFurnace cart, double z) {
        cart.push = new Vec3(cart.push.x, 0, z);
    }
}
