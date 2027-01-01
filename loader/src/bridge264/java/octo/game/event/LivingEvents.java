package octo.game.event;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/** What the loaders' patched living things tell mods of: harm, death, breath and the rest. */
public final class LivingEvents {
    private static final String DAMAGE = "common.damagesource.DamageContainer";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity.";
    private static final String HURT = "(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/damagesource/DamageSource;F)";

    /** What is being done to whom on this thread, innermost first: a hit can cause another. */
    private static final ThreadLocal<Deque<Hit>> HITS = ThreadLocal.withInitial(ArrayDeque::new);

    /** A call this class makes of the game with other numbers, which is not to be asked about again. */
    private static final ThreadLocal<Boolean> AGAIN = ThreadLocal.withInitial(() -> false);

    private static final class Hit {
        private final LivingEntity entity;
        private final Object container;
        private float healthBefore;

        private Hit(LivingEntity entity, Object container) {
            this.entity = entity;
            this.container = container;
        }
    }

    private LivingEvents() {
    }

    // ---- harm

    @Asks(LIVING + "hurtServer" + HURT + "Z")
    public static Boolean attacked(LivingEntity entity, ServerLevel level, DamageSource source, float damage) {
        if (!Events.wanted("entity.living.LivingIncomingDamageEvent")
                && !Events.wanted("entity.living.LivingDamageEvent$Pre")
                && !Events.wanted("entity.living.LivingDamageEvent$Post")
                || entity.isInvulnerableTo(level, source) || entity.isDeadOrDying()) {
            return null;
        }

        Object container = Events.make(DAMAGE, source, damage);

        if (container == null) {
            return null;
        }

        if (Events.post("entity.living.LivingIncomingDamageEvent", entity, container).canceled()) {
            return false;
        }

        HITS.get().push(new Hit(entity, container));
        return null;
    }

    @Asks(value = LIVING + "hurtServer" + HURT + "Z", changes = 3)
    public static float harm(LivingEntity entity, ServerLevel level, DamageSource source, float damage) {
        Hit hit = hit(entity);
        return hit == null ? damage : (Float) Hidden.call(hit.container.getClass(), "getNewDamage", hit.container);
    }

    @Asks(value = LIVING + "hurtServer" + HURT + "Z", after = true)
    public static boolean attackedOver(LivingEntity entity, ServerLevel level, DamageSource source, float damage,
            boolean hurt) {
        if (hit(entity) != null) {
            HITS.get().pop();
        }

        return hurt;
    }

    private static Hit hit(LivingEntity entity) {
        Hit hit = HITS.get().peek();
        return hit != null && hit.entity == entity ? hit : null;
    }

    /** What is left once the armour and the magic have had their share. */
    @Asks(value = LIVING + "getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F",
            after = true)
    public static float harmed(LivingEntity entity, DamageSource source, float asked, float damage) {
        Hit hit = hit(entity);

        if (hit == null) {
            return damage;
        }

        hit.healthBefore = entity.getHealth();
        Hidden.call(hit.container.getClass(), "setNewDamage", hit.container, damage);
        Events.post("entity.living.LivingDamageEvent$Pre", entity, hit.container);
        return Math.max(0, (Float) Hidden.call(hit.container.getClass(), "getNewDamage", hit.container));
    }

    @Asks(value = LIVING + "actuallyHurt" + HURT + "V", after = true)
    public static void hurt(LivingEntity entity, ServerLevel level, DamageSource source, float damage) {
        done(entity);
    }

    @Asks(value = "net/minecraft/world/entity/player/Player.actuallyHurt" + HURT + "V", after = true)
    public static void hurtPlayer(Player player, ServerLevel level, DamageSource source, float damage) {
        done(player);
    }

    private static void done(LivingEntity entity) {
        Hit hit = hit(entity);

        if (hit != null && entity.getHealth() < hit.healthBefore) {
            Events.post("entity.living.LivingDamageEvent$Post", entity, hit.container);
        }
    }

    @Asks(value = LIVING + "applyItemBlocking" + HURT + "Ljava/util/Optional;", after = true)
    public static Optional<Float> blocks(LivingEntity entity, ServerLevel level, DamageSource source, float damage,
            Optional<Float> blocked) {
        Hit hit = blocked.isPresent() ? hit(entity) : null;

        if (hit == null || !Events.wanted("entity.living.LivingShieldBlockEvent")) {
            return blocked;
        }

        Fired fired = Events.post("entity.living.LivingShieldBlockEvent", entity, hit.container, blocked.get(), true);
        return fired.get("getBlocked", true) ? Optional.of(fired.get("getBlockedDamage", blocked.get()))
                : Optional.empty();
    }

    @Asks(LIVING + "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V")
    public static Object pushed(LivingEntity entity, double power, double x, double z, DamageSource source,
            float damage, boolean fromEffect) {
        if (AGAIN.get() || !Events.wanted("entity.living.LivingKnockBackEvent")) {
            return null;
        }

        Fired fired = Events.post("entity.living.LivingKnockBackEvent", entity, (float) power, x, z);

        if (fired.canceled()) {
            return fired;
        }

        float strength = fired.get("getStrength", (float) power);
        double toX = fired.get("getRatioX", x);
        double toZ = fired.get("getRatioZ", z);

        if (strength == (float) power && toX == x && toZ == z) {
            return null;
        }

        again(() -> entity.knockback(strength, toX, toZ, source, damage, fromEffect));
        return fired;
    }

    @Asks(LIVING + "causeFallDamage(DFLnet/minecraft/world/damagesource/DamageSource;)Z")
    public static Boolean falls(LivingEntity entity, double distance, float multiplier, DamageSource source) {
        if (AGAIN.get() || !Events.wanted("entity.living.LivingFallEvent")) {
            return null;
        }

        Fired fired = Events.post("entity.living.LivingFallEvent", entity, distance, multiplier);

        if (fired.canceled()) {
            return false;
        }

        double far = ((Number) fired.get("getDistance", (Object) distance)).doubleValue();
        float times = fired.get("getDamageMultiplier", multiplier);

        if (far == distance && times == multiplier) {
            return null;
        }

        boolean[] hurt = new boolean[1];
        again(() -> hurt[0] = entity.causeFallDamage(far, times, source));
        return hurt[0];
    }

    private static void again(Runnable call) {
        AGAIN.set(true);

        try {
            call.run();
        } finally {
            AGAIN.set(false);
        }
    }

    // ---- death, and what is left

    @Asks(LIVING + "die(Lnet/minecraft/world/damagesource/DamageSource;)V")
    public static Object dies(LivingEntity entity, DamageSource source) {
        return entity.isRemoved() ? null : Events.stopped(Events.post("entity.living.LivingDeathEvent", entity, source));
    }

    @Asks("net/minecraft/server/level/ServerPlayer.die(Lnet/minecraft/world/damagesource/DamageSource;)V")
    public static Object diesPlayer(LivingEntity player, DamageSource source) {
        return Events.stopped(Events.post("entity.living.LivingDeathEvent", player, source));
    }

    @Asks(LIVING + "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/damagesource/DamageSource;)V")
    public static Object drops(LivingEntity entity, ServerLevel level, DamageSource source) {
        if (Events.wanted("entity.living.LivingDropsEvent")) {
            Drops.collect(entity);
        }

        return null;
    }

    @Asks(value = LIVING + "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/damagesource/DamageSource;)V", after = true)
    public static void dropped(LivingEntity entity, ServerLevel level, DamageSource source) {
        java.util.List<ItemEntity> drops = Drops.collected(entity);

        if (drops != null && !Events.post("entity.living.LivingDropsEvent", entity, source, drops,
                Hidden.<Integer>read(LivingEntity.class, "lastHurtByPlayerMemoryTime", entity) > 0).canceled()) {
            drops.forEach(level::addFreshEntity);
        }
    }

    @Asks(value = LIVING + "getExperienceReward(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/entity/Entity;)I", after = true)
    public static int experience(LivingEntity entity, ServerLevel level, Entity killer, int reward) {
        Fired fired = Events.post("entity.living.LivingExperienceDropEvent", entity,
                killer instanceof Player player ? player : null, reward);
        return fired.canceled() ? 0 : fired.get("getDroppedExperience", reward);
    }

    // ---- breath

    /** Who a mod said can or cannot breathe where it is this tick, when that is not what the game says. */
    private static final Map<LivingEntity, Boolean> BREATHES = Collections.synchronizedMap(new WeakHashMap<>());

    @Asks(LIVING + "baseTick()V")
    public static Object breathes(LivingEntity entity) {
        if (!Events.wanted("entity.living.LivingBreatheEvent")) {
            return null;
        }

        boolean inWater = entity.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
        BREATHES.remove(entity);
        boolean can = !inWater || entity.canBreatheUnderwater()
                || net.minecraft.world.effect.MobEffectUtil.hasWaterBreathing(entity)
                || entity instanceof Player player && player.getAbilities().invulnerable;
        boolean may = Events.post("entity.living.LivingBreatheEvent", entity, can, can ? 0 : 1, can ? 4 : 0)
                .get("canBreathe", can);

        if (may != can) {
            BREATHES.put(entity, may);
        }

        return null;
    }

    @Asks(value = LIVING + "canBreatheUnderwater()Z", after = true)
    public static boolean breathing(LivingEntity entity, boolean can) {
        Boolean may = BREATHES.isEmpty() ? null : BREATHES.get(entity);
        return may == null ? can : may;
    }

    // ---- what they wear, see, want and are under

    @Asks(value = LIVING + "collectEquipmentChanges(Ljava/util/Map;)Ljava/util/Map;", after = true)
    public static Map<EquipmentSlot, ItemStack> changes(LivingEntity entity, Map<EquipmentSlot, ItemStack> before,
            Map<EquipmentSlot, ItemStack> changed) {
        if (changed != null && Events.wanted("entity.living.LivingEquipmentChangeEvent")) {
            changed.forEach((slot, now) -> Events.post("entity.living.LivingEquipmentChangeEvent", entity, slot,
                    before.getOrDefault(slot, ItemStack.EMPTY), now));
        }

        return changed;
    }

    @Asks(value = LIVING + "getVisibilityPercent(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/entity/Entity;)D", after = true)
    public static double visible(LivingEntity entity, ServerLevel level, Entity looking, double visible) {
        return Events.wanted("entity.living.LivingEvent$LivingVisibilityEvent")
                ? Events.post("entity.living.LivingEvent$LivingVisibilityEvent", entity, looking, visible)
                        .get("getVisibilityModifier", visible) : visible;
    }

    @Asks(value = "net/minecraft/world/entity/Mob.setTarget(Lnet/minecraft/world/entity/LivingEntity;)V", changes = 1)
    public static LivingEntity targets(Mob mob, LivingEntity target) {
        if (!Events.wanted("entity.living.LivingChangeTargetEvent")) {
            return target;
        }

        Fired fired = Events.post("entity.living.LivingChangeTargetEvent", mob, target,
                Events.constant("event.entity.living.LivingChangeTargetEvent$LivingTargetType", "MOB_TARGET"));
        return fired.canceled() ? mob.getTarget() : fired.get("getNewAboutToBeSetTarget", target);
    }

    @Asks(value = LIVING + "jumpFromGround()V", after = true)
    public static void jumped(LivingEntity entity) {
        Events.post("entity.living.LivingEvent$LivingJumpEvent", entity);
    }

    @Asks(value = LIVING + "canBeAffected(Lnet/minecraft/world/effect/MobEffectInstance;)Z", after = true)
    public static boolean affected(LivingEntity entity, MobEffectInstance effect, boolean can) {
        if (!Events.wanted("entity.living.MobEffectEvent$Applicable")) {
            return can;
        }

        Object result = Events.post("entity.living.MobEffectEvent$Applicable", entity, effect, null)
                .get("getResult", null);
        return result == null || result.toString().equals("DEFAULT") ? can : result.toString().equals("APPLY");
    }

    @Asks(LIVING + "onEffectAdded(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)V")
    public static Object affectedBy(LivingEntity entity, MobEffectInstance effect, Entity source) {
        Events.post("entity.living.MobEffectEvent$Added", entity, null, effect, source);
        return null;
    }

    @Asks(LIVING + "removeEffect(Lnet/minecraft/core/Holder;)Z")
    public static Boolean cured(LivingEntity entity, Holder<MobEffect> effect) {
        MobEffectInstance of = entity.getEffect(effect);
        return of == null ? null : Events.refused(Events.post("entity.living.MobEffectEvent$Remove", entity, of));
    }

    @Asks(LIVING + "startUsingItem(Lnet/minecraft/world/InteractionHand;)V")
    public static Object uses(LivingEntity entity, InteractionHand hand) {
        ItemStack item = entity.getItemInHand(hand);
        return item.isEmpty() || entity.isUsingItem() ? null
                : Events.stopped(Events.post("entity.living.LivingEntityUseItemEvent$Start", entity, item, hand,
                        item.getUseDuration(entity)));
    }
}
