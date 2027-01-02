package octo.game.entity;

import java.lang.invoke.MethodType;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import octo.game.util.Above;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/**
 * What entities were asked without the level, while they still knew it
 * themselves: to be hurt, to hurt, to drop something.
 *
 * <p>{@code hurt} goes by {@code hurtClient} in the names mods come here in.
 * The game kept that name for the half a client does, and calls what does the
 * damage {@code hurtServer}.
 */
public final class Living {
    private static final String ENTITY = "net/minecraft/world/entity/Entity.";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity.";
    private static final String MOB = "net/minecraft/world/entity/Mob.";
    private static final String TAMED = "net/minecraft/world/entity/TamableAnimal.";
    private static final String PLAYER = "net/minecraft/world/entity/player/Player.";

    private Living() {
    }

    /**
     * An attribute the game has given its own animals since, which a mod's
     * were made without, at what it is for anything: an animal that could not
     * be asked how far it is tempted from stopped thinking altogether.
     */
    @Asks("net/minecraft/world/entity/ai/attributes/AttributeSupplier.getValue(Lnet/minecraft/core/Holder;)D")
    public static Double unset(net.minecraft.world.entity.ai.attributes.AttributeSupplier attributes,
            Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
        return attributes.hasAttribute(attribute) ? null : attribute.value().getDefaultValue();
    }

    @Asks("net/minecraft/world/entity/ai/attributes/AttributeSupplier.getBaseValue(Lnet/minecraft/core/Holder;)D")
    public static Double unsetBase(net.minecraft.world.entity.ai.attributes.AttributeSupplier attributes,
            Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
        return unset(attributes, attribute);
    }

    // ------------------------------------------------------------- being hurt

    @Instead(ENTITY + "hurtClient")
    public static boolean hurt(Entity entity, DamageSource source, float amount) {
        return entity.level() instanceof ServerLevel level ? entity.hurtServer(level, source, amount)
                : entity.hurtClient(source);
    }

    @Instead(value = ENTITY + "hurtClient", kind = Instead.Kind.SUPER)
    public static boolean hurtAbove(Entity entity, DamageSource source, float amount) {
        if (entity.level() instanceof ServerLevel level) {
            return Above.<Boolean>call(entity, "hurtServer", MethodType.methodType(boolean.class, ServerLevel.class,
                    DamageSource.class, float.class), level, source, amount);
        }

        return Above.<Boolean>call(entity, "hurtClient", MethodType.methodType(boolean.class, DamageSource.class),
                source);
    }

    @Overridden("net/minecraft/world/entity/Entity")
    public interface Hurt {
        boolean hurtClient(DamageSource source, float amount);

        static boolean hurtServer(Hurt entity, ServerLevel level, DamageSource source, float amount) {
            return entity.hurtClient(source, amount);
        }
    }

    @Instead(ENTITY + "isInvulnerableTo")
    public static boolean isInvulnerableTo(Entity entity, DamageSource source) {
        if (entity instanceof LivingEntity living && entity.level() instanceof ServerLevel level) {
            return living.isInvulnerableTo(level, source);
        }

        return Hidden.<Boolean>call(Entity.class, "isInvulnerableToBase", entity, source);
    }

    @Instead(value = ENTITY + "isInvulnerableTo", kind = Instead.Kind.SUPER)
    public static boolean isInvulnerableAbove(Entity entity, DamageSource source) {
        if (entity instanceof LivingEntity && entity.level() instanceof ServerLevel level) {
            return Above.<Boolean>call(entity, "isInvulnerableTo", MethodType.methodType(boolean.class,
                    ServerLevel.class, DamageSource.class), level, source);
        }

        return Hidden.<Boolean>call(Entity.class, "isInvulnerableToBase", entity, source);
    }

    @Overridden("net/minecraft/world/entity/LivingEntity")
    public interface Invulnerable {
        boolean isInvulnerableTo(DamageSource source);

        static boolean isInvulnerableTo(Invulnerable entity, ServerLevel level, DamageSource source) {
            return entity.isInvulnerableTo(source);
        }
    }

    @Instead(ENTITY + "setInvulnerable")
    public static void setInvulnerable(Entity entity, boolean invulnerable) {
        entity.setPermanentlyInvulnerable(invulnerable);
    }

    @Instead(LIVING + "knockback")
    public static void knockback(LivingEntity entity, double power, double x, double z) {
        entity.knockback(power, x, z, entity.damageSources().generic(), 0);
    }

    @Instead(value = LIVING + "knockback", kind = Instead.Kind.SUPER)
    public static void knockbackAbove(LivingEntity entity, double power, double x, double z) {
        Above.call(entity, "knockback", MethodType.methodType(void.class, double.class, double.class, double.class,
                DamageSource.class, float.class, boolean.class), power, x, z, entity.damageSources().generic(), 0F,
                false);
    }

    @Overridden("net/minecraft/world/entity/LivingEntity")
    public interface KnockedBack {
        void knockback(double power, double x, double z);

        static void knockback(KnockedBack entity, double power, double x, double z, DamageSource source, float damage,
                boolean fromEffect) {
            entity.knockback(power, x, z);
        }
    }

    // ---------------------------------------------------------------- hurting

    @Instead(LIVING + "doHurtTarget")
    public static boolean doHurtTarget(LivingEntity entity, Entity target) {
        return entity.level() instanceof ServerLevel level && entity.doHurtTarget(level, target);
    }

    @Instead(value = LIVING + "doHurtTarget", kind = Instead.Kind.SUPER)
    public static boolean doHurtTargetAbove(LivingEntity entity, Entity target) {
        return entity.level() instanceof ServerLevel level && Above.<Boolean>call(entity, "doHurtTarget",
                MethodType.methodType(boolean.class, ServerLevel.class, Entity.class), level, target);
    }

    @Overridden("net/minecraft/world/entity/LivingEntity")
    public interface Hurting {
        boolean doHurtTarget(Entity target);

        static boolean doHurtTarget(Hurting entity, ServerLevel level, Entity target) {
            return entity.doHurtTarget(target);
        }
    }

    @Instead(value = MOB + "customServerAiStep", kind = Instead.Kind.SUPER)
    public static void customServerAiStep(Mob mob) {
        if (mob.level() instanceof ServerLevel level) {
            Above.call(mob, "customServerAiStep", MethodType.methodType(void.class, ServerLevel.class), level);
        }
    }

    /** What thorns and bane did by hand until enchantments were data, and do for themselves since. */
    @Instead(LIVING + "doEnchantDamageEffects")
    public static void doEnchantDamageEffects(LivingEntity entity, LivingEntity attacker, Entity target) {
    }

    // --------------------------------------------------------------- dropping

    @Instead(ENTITY + "spawnAtLocation")
    public static ItemEntity drop(Entity entity, ItemStack stack) {
        return entity.level() instanceof ServerLevel level ? entity.spawnAtLocation(level, stack) : null;
    }

    @Instead(ENTITY + "spawnAtLocation")
    public static ItemEntity drop(Entity entity, ItemStack stack, float above) {
        return entity.level() instanceof ServerLevel level ? entity.spawnAtLocation(level, stack, above) : null;
    }

    @Instead(ENTITY + "spawnAtLocation")
    public static ItemEntity drop(Entity entity, ItemLike item) {
        return entity.level() instanceof ServerLevel level ? entity.spawnAtLocation(level, item) : null;
    }

    @Instead(ENTITY + "spawnAtLocation")
    public static ItemEntity drop(Entity entity, ItemLike item, int above) {
        return drop(entity, new ItemStack(item), above);
    }

    @Instead(MOB + "getBaseExperienceReward")
    public static int experience(Mob mob) {
        return mob.level() instanceof ServerLevel level
                ? Hidden.<Integer>call(LivingEntity.class, "getBaseExperienceReward", mob, level) : 0;
    }

    @Instead(MOB + "getEquipmentDropChance")
    public static float dropChance(Mob mob, EquipmentSlot slot) {
        return mob.getDropChances().byEquipment(slot);
    }

    // ------------------------------------------------------- where and who it is

    @Instead(ENTITY + "getCommandSenderWorld")
    public static Level level(Entity entity) {
        return entity.level();
    }

    @Instead(ENTITY + "isAddedToWorld")
    public static boolean isAdded(Entity entity) {
        return !entity.isRemoved() && entity.level().getEntity(entity.getId()) == entity;
    }

    @Instead(ENTITY + "getTags")
    public static Set<String> tags(Entity entity) {
        return entity.entityTags();
    }

    @Instead(ENTITY + "isInWaterOrBubble")
    public static boolean isInWater(Entity entity) {
        return entity.isInWater();
    }

    @Instead(ENTITY + "canUsePortal")
    public static boolean canUsePortal(Entity entity) {
        return entity.canUsePortal(false);
    }

    @Instead(ENTITY + "ignoreExplosion")
    public static boolean ignoresExplosions(Entity entity) {
        return false;
    }

    @Overridden("net/minecraft/world/entity/Entity")
    public interface Exploded {
        boolean ignoreExplosion();

        static boolean ignoreExplosion(Exploded entity, Explosion explosion) {
            return entity.ignoreExplosion();
        }
    }

    @Instead(value = ENTITY + "walkDist", kind = Instead.Kind.READ)
    public static float walked(Entity entity) {
        return entity.moveDist;
    }

    @Instead(value = ENTITY + "walkDistO", kind = Instead.Kind.READ)
    public static float walkedBefore(Entity entity) {
        return entity.moveDist;
    }

    @Instead(ENTITY + "lerpMotion")
    public static void move(Entity entity, double x, double y, double z) {
        entity.lerpMotion(new Vec3(x, y, z));
    }

    @Instead(value = LIVING + "getMobType", descriptor = "(Lnet/minecraft/world/entity/LivingEntity;)"
            + "Lnet/minecraft/world/entity/MobType;")
    public static Object mobType(LivingEntity entity) {
        EntityType<?> type = entity.getType();
        String name = is(type, EntityTypeTags.UNDEAD) ? "UNDEAD" : is(type, EntityTypeTags.ARTHROPOD) ? "ARTHROPOD"
                : is(type, EntityTypeTags.ILLAGER) ? "ILLAGER" : is(type, EntityTypeTags.AQUATIC) ? "WATER"
                : "UNDEFINED";

        try {
            return Class.forName("net.minecraft.world.entity.MobType", true, entity.getClass().getClassLoader())
                    .getField(name).get(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    // ------------------------------------------------------ kept and read back

    @Instead(ENTITY + "saveWithoutId")
    public static CompoundTag save(Entity entity, CompoundTag tag) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return tag.merge(output.buildResult());
    }

    @Instead(ENTITY + "serializeNBT")
    public static CompoundTag save(Entity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveAsPassenger(output);
        return output.buildResult();
    }

    @Instead(ENTITY + "load")
    public static void load(Entity entity, CompoundTag tag) {
        entity.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), tag));
    }

    private static final String TYPE = "net/minecraft/world/entity/EntityType.";

    @Instead(TYPE + "byString")
    public static Optional<EntityType<?>> type(String name) {
        return Optional.ofNullable(Identifier.tryParse(name)).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional);
    }

    @Instead(TYPE + "create")
    public static Optional<Entity> create(CompoundTag tag, Level level) {
        return EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag), level,
                new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.LOAD, false));
    }

    @Instead(TYPE + "is")
    public static boolean is(EntityType<?> type, TagKey<EntityType<?>> tag) {
        return BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).is(tag);
    }

    // ------------------------------------------------------------------ tamed

    @Instead(TAMED + "getOwnerUUID")
    public static UUID owner(TamableAnimal animal) {
        EntityReference<LivingEntity> owner = animal.getOwnerReference();
        return owner == null ? null : owner.getUUID();
    }

    @Instead({ TAMED + "setOwner", TAMED + "setOwnerUUID" })
    public static void owner(TamableAnimal animal, UUID owner) {
        animal.setOwnerReference(owner == null ? null : EntityReference.of(owner));
    }

    @Instead(TAMED + "setTame")
    public static void tame(TamableAnimal animal, boolean tame) {
        animal.setTame(tame, true);
    }

    // ------------------------------------------------------------------- mind

    @Instead("net/minecraft/world/entity/ai/goal/GoalSelector.getRunningGoals")
    public static Stream<WrappedGoal> running(GoalSelector goals) {
        return goals.getAvailableGoals().stream().filter(WrappedGoal::isRunning);
    }

    @Instead("net/minecraft/world/entity/ai/targeting/TargetingConditions.test")
    public static boolean test(TargetingConditions conditions, LivingEntity targeter, LivingEntity target) {
        return target.level() instanceof ServerLevel level && conditions.test(level, targeter, target);
    }

    // ------------------------------------------------------------- attributes

    private static final String MODIFIER = "net/minecraft/world/entity/ai/attributes/AttributeModifier";
    private static final String INSTANCE = "net/minecraft/world/entity/ai/attributes/AttributeInstance.";

    /** A modifier's name, for one that was told apart by a UUID. */
    private static Identifier name(UUID id) {
        return Identifier.fromNamespaceAndPath("octo", "modifier/" + id);
    }

    @Instead(MODIFIER + ".<init>")
    public static AttributeModifier modifier(UUID id, String name, double amount,
            AttributeModifier.Operation operation) {
        return new AttributeModifier(name(id), amount, operation);
    }

    @Instead(MODIFIER + ".<init>")
    public static AttributeModifier modifier(String name, double amount, AttributeModifier.Operation operation) {
        return new AttributeModifier(name(UUID.randomUUID()), amount, operation);
    }

    @Instead(MODIFIER + ".getId")
    public static UUID id(AttributeModifier modifier) {
        String path = modifier.id().getPath();

        if (modifier.id().getNamespace().equals("octo") && path.startsWith("modifier/")) {
            return UUID.fromString(path.substring("modifier/".length()));
        }

        return UUID.nameUUIDFromBytes(modifier.id().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static final String SNAPSHOT =
            "net/minecraft/network/protocol/game/ClientboundUpdateAttributesPacket$AttributeSnapshot";

    @Instead(SNAPSHOT + ".getAttribute")
    public static net.minecraft.world.entity.ai.attributes.Attribute attribute(
            net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket.AttributeSnapshot snapshot) {
        return snapshot.attribute().value();
    }

    @Instead(SNAPSHOT + ".<init>")
    public static net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket.AttributeSnapshot snapshot(
            net.minecraft.world.entity.ai.attributes.Attribute attribute, double base,
            java.util.Collection<AttributeModifier> modifiers) {
        return new net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket.AttributeSnapshot(
                BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute), base, modifiers);
    }

    private static AttributeModifier find(AttributeInstance attribute, UUID id) {
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (id(modifier).equals(id)) {
                return modifier;
            }
        }

        return null;
    }

    @Instead(INSTANCE + "getModifier")
    public static AttributeModifier modifier(AttributeInstance attribute, UUID id) {
        return find(attribute, id);
    }

    @Instead(INSTANCE + "hasModifier")
    public static boolean hasModifier(AttributeInstance attribute, AttributeModifier modifier) {
        return attribute.hasModifier(modifier.id());
    }

    @Instead({ INSTANCE + "removePermanentModifier" })
    public static boolean removePermanent(AttributeInstance attribute, UUID id) {
        AttributeModifier found = find(attribute, id);
        return found != null && attribute.removeModifier(found.id());
    }

    @Instead(INSTANCE + "removeModifier")
    public static void remove(AttributeInstance attribute, UUID id) {
        removePermanent(attribute, id);
    }

    @Instead(MODIFIER + "$Operation.fromValue")
    public static AttributeModifier.Operation operation(int id) {
        return AttributeModifier.Operation.values()[id];
    }

    @Instead(MODIFIER + "$Operation.toValue")
    public static int id(AttributeModifier.Operation operation) {
        return operation.id();
    }

    // ---------------------------------------------------------------- players

    @Instead(PLAYER + "playNotifySound")
    public static void notify(Player player, SoundEvent sound, SoundSource source, float volume, float pitch) {
        if (player instanceof ServerPlayer there) {
            there.connection.send(new ClientboundSoundPacket(Holder.direct(sound), source, player.getX(),
                    player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
        } else {
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), sound, source, volume, pitch,
                    false);
        }
    }

    @Instead({ PLAYER + "hasPermissions", ENTITY + "hasPermissions" })
    public static boolean mayUse(Player player, int level) {
        return octo.game.command.Sources.allows(player.permissions(), level);
    }

    /** Where a player who asks sleeps or stood last; the game answers it with the whole place now. */
    @Instead("net/minecraft/world/level/Level.getSharedSpawnPos")
    public static BlockPos spawn(Level level) {
        return level.getRespawnData().pos();
    }
}
