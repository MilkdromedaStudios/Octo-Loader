package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/** A level and the blocks in it. */
public final class Levels {
    private static final Map<String, BlockSetType> SETS = new ConcurrentHashMap<>();
    private static final Map<String, WoodType> WOODS = new ConcurrentHashMap<>();

    private Levels() {
    }

    /** A kind of block a mod names; it was wood's in all but the name, unless told otherwise. */
    @Instead("net/minecraft/world/level/block/state/properties/BlockSetType.<init>")
    public static BlockSetType blockSet(String name) {
        BlockSetType wood = BlockSetType.DEFAULT_WOOD;
        BlockSetType made = new BlockSetType(true, true, true, BlockSetType.PressurePlateSensitivity.EVERYTHING,
                BlockSoundSets.WOOD, wood.doorClose(), wood.doorOpen(), wood.trapdoorClose(), wood.trapdoorOpen(),
                wood.pressurePlateClickOff(), wood.pressurePlateClickOn(), wood.buttonClickOff(),
                wood.buttonClickOn());
        SETS.put(name, made);
        return made;
    }

    @Instead("net/minecraft/world/level/block/state/properties/BlockSetType.<init>")
    public static BlockSetType blockSet(String name, boolean byHand, boolean byWindCharge, boolean byArrows,
            BlockSetType.PressurePlateSensitivity sensitivity, net.minecraft.world.level.block.SoundType sounds,
            SoundEvent doorClose, SoundEvent doorOpen, SoundEvent trapdoorClose, SoundEvent trapdoorOpen,
            SoundEvent plateOff, SoundEvent plateOn, SoundEvent buttonOff, SoundEvent buttonOn) {
        BlockSetType made = new BlockSetType(byHand, byWindCharge, byArrows, sensitivity,
                octo.game.sound.BlockSounds.key(sounds), doorClose, doorOpen, trapdoorClose, trapdoorOpen, plateOff,
                plateOn, buttonOff, buttonOn);
        SETS.put(name, made);
        return made;
    }

    @Instead("net/minecraft/world/level/block/state/properties/BlockSetType.register")
    public static BlockSetType register(BlockSetType type) {
        return type;
    }

    @Instead("net/minecraft/world/level/block/state/properties/BlockSetType.values")
    public static Stream<BlockSetType> blockSets() {
        return Stream.concat(Stream.of(BlockSetType.DEFAULT_WOOD, BlockSetType.IRON, BlockSetType.COPPER),
                SETS.values().stream());
    }

    @Instead("net/minecraft/world/level/block/state/properties/BlockSetType.name")
    public static String name(BlockSetType type) {
        return SETS.entrySet().stream().filter(entry -> entry.getValue() == type).map(Map.Entry::getKey).findFirst()
                .orElse(type == BlockSetType.IRON ? "iron" : type == BlockSetType.COPPER ? "copper" : "oak");
    }

    @Instead("net/minecraft/world/level/block/state/properties/WoodType.register")
    public static WoodType register(WoodType type) {
        WOODS.put(type.name(), type);
        return type;
    }

    @Instead("net/minecraft/world/level/Level.isDebug")
    public static boolean isDebug(Level level) {
        return false;
    }

    @Instead("net/minecraft/world/level/Level.gatherChunkSourceStats")
    public static String chunkStats(Level level) {
        return level.getChunkSource().gatherStats();
    }

    @Instead("net/minecraft/world/level/LevelReader.getBiomeManager")
    public static BiomeManager biomes(LevelReader level) {
        return new Biomes(level);
    }

    @Instead("net/minecraft/world/level/LevelReader.getNoiseBiome")
    public static Holder<Biome> noiseBiome(LevelReader level, int x, int y, int z) {
        return level.getBiome((x << 2) + 2, (y << 2) + 2, (z << 2) + 2);
    }

    @Instead("net/minecraft/world/level/biome/BiomeManager.getNoiseBiomeAtPosition")
    public static Holder<Biome> noiseBiome(BiomeManager biomes, BlockPos pos) {
        return biomes.getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
    }

    /** A level's biomes as the level has them, which is finer than what the game's own finder starts from. */
    private static final class Biomes extends BiomeManager {
        private final LevelReader level;

        Biomes(LevelReader level) {
            super((x, y, z) -> noiseBiome(level, x, y, z), 0);
            this.level = level;
        }

        @Override
        public Holder<Biome> getBiome(int x, int y, int z) {
            return level.getBiome(x, y, z);
        }
    }

    @Instead("net/minecraft/world/level/block/Block.getDrops")
    public static List<ItemStack> drops(BlockState state, ServerLevel level, BlockPos pos, BlockEntity entity) {
        return Block.getDrops(state, level, pos, entity, null, ItemStack.EMPTY);
    }

    @Instead("net/minecraft/world/level/block/Block.getDrops")
    public static List<ItemStack> drops(BlockState state, ServerLevel level, BlockPos pos, BlockEntity entity,
            Entity breaker, ItemStack tool) {
        return Block.getDrops(state, level, pos, entity, breaker, (ItemInstance) tool);
    }

    @Instead(value = "net/minecraft/core/particles/ParticleTypes.ITEM_SNOWBALL", kind = Instead.Kind.READ,
            descriptor = "Lnet/minecraft/core/particles/SimpleParticleType;")
    public static net.minecraft.core.particles.SimpleParticleType snowball() {
        return net.minecraft.core.particles.ParticleTypes.POOF;
    }

    @Instead(value = "net/minecraft/core/particles/ParticleTypes.BUBBLE_COLUMN_UP", kind = Instead.Kind.READ,
            descriptor = "Lnet/minecraft/core/particles/SimpleParticleType;")
    public static net.minecraft.core.particles.SimpleParticleType bubbles() {
        return net.minecraft.core.particles.ParticleTypes.BUBBLE;
    }

    @Instead(value = "net/minecraft/world/level/ClipContext$Block.FALLDAMAGE_RESETTING", kind = Instead.Kind.READ)
    public static net.minecraft.world.level.ClipContext.Block fallDamageResetting() {
        return net.minecraft.world.level.ClipContext.Block.COLLIDER;
    }
}
