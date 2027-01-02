package octo.game.level;

import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What a level answered on both sides, and only a server's does now. */
public final class Worlds {
    private static final String LEVEL = "net/minecraft/world/level/Level.";
    private static final String EXPLOSION = "net/minecraft/world/level/Explosion.";
    private static final String CHUNKS = "net/minecraft/server/level/ServerChunkCache.";

    private Worlds() {
    }

    // ------------------------------------------------------------------- rules

    @Instead(LEVEL + "getGameRules")
    public static GameRules rules(Level level) {
        return level instanceof ServerLevel server ? server.getGameRules() : new GameRules(level.enabledFeatures());
    }

    /** A level's data had them, and a server has its one set now. */
    @Instead("net/minecraft/world/level/storage/LevelData.getGameRules")
    public static GameRules rules(net.minecraft.world.level.storage.LevelData data) {
        net.minecraft.server.MinecraftServer server = octo.game.data.Running.server();
        return server != null ? server.getGameRules()
                : new GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
    }

    @Instead("net/minecraft/world/level/storage/WorldData.getGameRules")
    public static GameRules rules(net.minecraft.world.level.storage.WorldData data) {
        net.minecraft.server.MinecraftServer server = octo.game.data.Running.server();
        return server != null ? server.getGameRules()
                : new GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
    }

    @Instead("net/minecraft/world/level/gamerules/GameRules.getBoolean")
    public static boolean isOn(GameRules rules, GameRule<?> rule) {
        return rule != null && rules.get(rule) instanceof Boolean on && on;
    }

    @Instead("net/minecraft/world/level/gamerules/GameRules.getInt")
    public static int number(GameRules rules, GameRule<?> rule) {
        return rule != null && rules.get(rule) instanceof Integer number ? number : 0;
    }

    @Instead(LEVEL + "getCurrentDifficultyAt")
    public static DifficultyInstance difficulty(Level level, BlockPos pos) {
        return level instanceof ServerLevel server ? server.getCurrentDifficultyAt(pos)
                : new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0);
    }

    @Instead(LEVEL + "getProfiler")
    public static ProfilerFiller profiler(Level level) {
        return Profiler.get();
    }

    @Instead(LEVEL + "getProfilerSupplier")
    public static Supplier<ProfilerFiller> profilerSupplier(Level level) {
        return Profiler::get;
    }

    // --------------------------------------------------------------- who is near

    @Instead({ LEVEL + "getNearbyEntities", "net/minecraft/world/level/EntityGetter.getNearbyEntities" })
    public static List<? extends LivingEntity> near(Level level, Class<? extends LivingEntity> type,
            TargetingConditions conditions, LivingEntity source, AABB box) {
        return level instanceof ServerLevel server ? server.getNearbyEntities(type, conditions, source, box) : List.of();
    }

    @Instead(LEVEL + "getNearbyPlayers")
    public static List<Player> playersNear(Level level, TargetingConditions conditions, LivingEntity source,
            AABB box) {
        return level instanceof ServerLevel server ? server.getNearbyPlayers(conditions, source, box) : List.of();
    }

    @Instead(LEVEL + "getNearestEntity")
    public static LivingEntity nearest(Level level, Class<? extends LivingEntity> type,
            TargetingConditions conditions, LivingEntity source, double x, double y, double z, AABB box) {
        return level instanceof ServerLevel server ? server.getNearestEntity(type, conditions, source, x, y, z, box)
                : null;
    }

    @Instead(LEVEL + "getNearestEntity")
    public static LivingEntity nearest(Level level, List<? extends LivingEntity> among,
            TargetingConditions conditions, LivingEntity source, double x, double y, double z) {
        return level instanceof ServerLevel server ? server.getNearestEntity(among, conditions, source, x, y, z) : null;
    }

    @Instead(LEVEL + "getNearestPlayer")
    public static Player nearestPlayer(Level level, TargetingConditions conditions, LivingEntity source) {
        return level instanceof ServerLevel server ? server.getNearestPlayer(conditions, source) : null;
    }

    @Instead(LEVEL + "getNearestPlayer")
    public static Player nearestPlayer(Level level, TargetingConditions conditions, LivingEntity source, double x,
            double y, double z) {
        return level instanceof ServerLevel server ? server.getNearestPlayer(conditions, source, x, y, z) : null;
    }

    @Instead(LEVEL + "getNearestPlayer")
    public static Player nearestPlayer(Level level, TargetingConditions conditions, double x, double y, double z) {
        return level instanceof ServerLevel server ? server.getNearestPlayer(conditions, x, y, z) : null;
    }

    @Instead(LEVEL + "addParticle")
    public static void particle(Level level, ParticleOptions particle, boolean far, double x, double y, double z,
            double dx, double dy, double dz) {
        level.addParticle(particle, far, false, x, y, z, dx, dy, dz);
    }

    // -------------------------------------------------------------- explosions

    /** The one that was made, for what asks who did it and where; it has gone off already. */
    private static Explosion explode(Level level, Entity source, DamageSource damage,
            ExplosionDamageCalculator calculator, Vec3 at, float radius, boolean fire,
            Level.ExplosionInteraction interaction, boolean shown) {
        level.explode(source, damage, calculator, at.x, at.y, at.z, radius, fire, interaction);
        return level instanceof ServerLevel server ? new ServerExplosion(server, source, damage, calculator, at, radius,
                fire, Explosion.BlockInteraction.KEEP) : null;
    }

    @Instead(LEVEL + "explode")
    public static Explosion explode(Level level, Entity source, double x, double y, double z, float radius,
            Level.ExplosionInteraction interaction) {
        return explode(level, source, null, null, new Vec3(x, y, z), radius, false, interaction, true);
    }

    @Instead(LEVEL + "explode")
    public static Explosion explode(Level level, Entity source, double x, double y, double z, float radius,
            boolean fire, Level.ExplosionInteraction interaction) {
        return explode(level, source, null, null, new Vec3(x, y, z), radius, fire, interaction, true);
    }

    @Instead(LEVEL + "explode")
    public static Explosion explode(Level level, Entity source, DamageSource damage,
            ExplosionDamageCalculator calculator, Vec3 at, float radius, boolean fire,
            Level.ExplosionInteraction interaction) {
        return explode(level, source, damage, calculator, at, radius, fire, interaction, true);
    }

    @Instead(LEVEL + "explode")
    public static Explosion explode(Level level, Entity source, DamageSource damage,
            ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire,
            Level.ExplosionInteraction interaction) {
        return explode(level, source, damage, calculator, new Vec3(x, y, z), radius, fire, interaction, true);
    }

    /** An explosion that has not gone off; only a server makes one now. */
    @Instead(EXPLOSION + "<init>")
    public static Explosion explosion(Level level, Entity source, DamageSource damage,
            ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire,
            Explosion.BlockInteraction interaction) {
        return level instanceof ServerLevel server ? new ServerExplosion(server, source, damage, calculator,
                new Vec3(x, y, z), radius, fire, interaction) : null;
    }

    @Instead(EXPLOSION + "<init>")
    public static Explosion explosion(Level level, Entity source, double x, double y, double z, float radius,
            boolean fire, Explosion.BlockInteraction interaction) {
        return explosion(level, source, null, null, x, y, z, radius, fire, interaction);
    }

    @Instead(EXPLOSION + "explode")
    public static void explode(Explosion explosion) {
        if (explosion instanceof ServerExplosion made) {
            made.explode();
        }
    }

    /** Breaking the blocks came second; it is all one now. */
    @Instead(EXPLOSION + "finalizeExplosion")
    public static void finish(Explosion explosion, boolean particles) {
    }

    @Instead(EXPLOSION + "getToBlow")
    public static List<BlockPos> blown(Explosion explosion) {
        return explosion instanceof ServerExplosion made
                ? Hidden.<List<BlockPos>>call(ServerExplosion.class, "calculateExplodedPositions", made) : List.of();
    }

    @Instead(EXPLOSION + "getExploder")
    public static Entity exploder(Explosion explosion) {
        return explosion == null ? null : explosion.getDirectSourceEntity();
    }

    @Instead(EXPLOSION + "getPosition")
    public static Vec3 position(Explosion explosion) {
        return explosion == null ? Vec3.ZERO : explosion.center();
    }

    @Instead(EXPLOSION + "getSeenPercent")
    public static float seen(Vec3 from, Entity entity) {
        return ServerExplosion.getSeenPercent(from, entity);
    }

    /** A look from nobody, which was let through everything nothing in particular is. */
    @studios.milkdromeda.octo.transform.bridge.Asks("net/minecraft/world/phys/shapes/CollisionContext.of("
            + "Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/shapes/CollisionContext;")
    public static net.minecraft.world.phys.shapes.CollisionContext of(Entity entity) {
        return entity == null ? net.minecraft.world.phys.shapes.CollisionContext.empty() : null;
    }

    // ------------------------------------------------------------------ chunks

    @Instead("net/minecraft/world/level/ChunkPos.asLong")
    public static long packed(BlockPos pos) {
        return ChunkPos.pack(pos);
    }

    @Instead("net/minecraft/world/level/ChunkPos.asLong")
    public static long packed(int x, int z) {
        return ChunkPos.pack(x, z);
    }

    @Instead("net/minecraft/world/level/ChunkPos.toLong")
    public static long packed(ChunkPos pos) {
        return pos.pack();
    }

    private static final int WHOLE = TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION
            | TicketType.FLAG_KEEP_DIMENSION_ACTIVE;

    @Instead("net/minecraft/server/level/TicketType.create")
    public static TicketType ticket(String name, Comparator<?> order) {
        return new TicketType(TicketType.NO_TIMEOUT, WHOLE);
    }

    @Instead("net/minecraft/server/level/TicketType.create")
    public static TicketType ticket(String name, Comparator<?> order, int timeout) {
        return new TicketType(timeout, WHOLE);
    }

    @Instead({ CHUNKS + "addRegionTicket" })
    public static void hold(ServerChunkCache chunks, TicketType type, ChunkPos pos, int radius, Object value) {
        chunks.addTicketWithRadius(type, pos, radius);
    }

    @Instead({ CHUNKS + "addRegionTicket" })
    public static void hold(ServerChunkCache chunks, TicketType type, ChunkPos pos, int radius, Object value,
            boolean ticking) {
        chunks.addTicketWithRadius(type, pos, radius);
    }

    @Instead({ CHUNKS + "removeRegionTicket" })
    public static void release(ServerChunkCache chunks, TicketType type, ChunkPos pos, int radius, Object value) {
        chunks.removeTicketWithRadius(type, pos, radius);
    }

    @Instead({ CHUNKS + "removeRegionTicket" })
    public static void release(ServerChunkCache chunks, TicketType type, ChunkPos pos, int radius, Object value,
            boolean ticking) {
        chunks.removeTicketWithRadius(type, pos, radius);
    }
}
