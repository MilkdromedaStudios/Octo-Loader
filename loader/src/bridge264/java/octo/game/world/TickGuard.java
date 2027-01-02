package octo.game.world;

import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;
import studios.milkdromeda.octo.world.WorldNames;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Lets one machine or mob fail without taking the world with it.
 *
 * <p>The game stops for it, and stops again each time the world is opened,
 * since it is still there. Here what fails is left alone for a moment and
 * tried again, and after failing {@value #TRIES} times it stands still until
 * it is next loaded.
 */
public final class TickGuard {
    private static final OctoLog LOG = OctoLog.of(TickGuard.class);
    private static final int TRIES = 10;
    private static final Map<Object, Integer> FAILED = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();
    private static volatile boolean anyFailed;
    private static final MethodHandle TICKER;
    private static final MethodHandle REBIND;

    static {
        try {
            Field ticker = Class.forName("net.minecraft.world.level.chunk.LevelChunk$"
                    + "RebindableTickingBlockEntityWrapper", false, TickGuard.class.getClassLoader())
                    .getDeclaredField("ticker");
            ticker.setAccessible(true);
            TICKER = MethodHandles.lookup().unreflectGetter(ticker)
                    .asType(java.lang.invoke.MethodType.methodType(TickingBlockEntity.class, TickingBlockEntity.class));
            REBIND = MethodHandles.lookup().unreflectSetter(ticker).asType(java.lang.invoke.MethodType
                    .methodType(void.class, TickingBlockEntity.class, TickingBlockEntity.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private TickGuard() {
    }

    @Asks("net/minecraft/world/level/Level.guardEntityTick(Ljava/util/function/Consumer;"
            + "Lnet/minecraft/world/entity/Entity;)V")
    public static Object entity(Level level, Consumer<Entity> tick, Entity entity) {
        if (anyFailed && FAILED.getOrDefault(entity, 0) >= TRIES && !(entity instanceof Player)) {
            if (entity instanceof LivingEntity living && living.isDeadOrDying()) {
                entity.discard();
            }

            return true;
        }

        try {
            tick.accept(entity);
        } catch (Throwable e) {
            failed(entity, entity.typeHolder().getRegisteredName(), entity.blockPosition(), e);
        }

        return true;
    }

    @Asks("net/minecraft/world/level/chunk/LevelChunk$RebindableTickingBlockEntityWrapper.tick()V")
    public static Object blockEntity(TickingBlockEntity wrapper) throws Throwable {
        TickingBlockEntity ticker = (TickingBlockEntity) TICKER.invokeExact(wrapper);

        try {
            ticker.tick();
        } catch (Throwable e) {
            if (failed(wrapper, ticker.getType(), ticker.getPos(), e)) {
                REBIND.invokeExact(wrapper, (TickingBlockEntity) new Still(ticker));
            }
        }

        return true;
    }

    /** @return whether that was the last time */
    private static boolean failed(Object what, String name, BlockPos pos, Throwable e) {
        Throwable cause = Failures.unwrap(e);

        while (cause instanceof ReportedException && cause.getCause() != null) {
            cause = Failures.unwrap(cause.getCause());
        }

        // Too deep is a mod going round in circles; that ends with the tick.
        if (Failures.isFatal(cause) && !(cause instanceof StackOverflowError)) {
            throw e instanceof RuntimeException runtime ? runtime : new IllegalStateException(e);
        }

        anyFailed = true;
        int times = FAILED.merge(what, 1, Integer::sum);

        if (TOLD.add(name + cause.getClass().getName())) {
            LOG.error("{} at {} failed and is left out of this tick", name, pos.toShortString(), cause);
            WorldNames names = WorldNames.current();

            if (names != null) {
                names.tell(name + " does not work here: " + Failures.describe(cause) + "; it stands still where it"
                        + " keeps failing");
            }
        }

        return times >= TRIES;
    }

    /** A block entity that does nothing any more. */
    private record Still(TickingBlockEntity ticker) implements TickingBlockEntity {
        @Override
        public void tick() {
        }

        @Override
        public boolean isRemoved() {
            return ticker.isRemoved();
        }

        @Override
        public BlockPos getPos() {
            return ticker.getPos();
        }

        @Override
        public String getType() {
            return ticker.getType();
        }
    }
}
