package net.minecraft.world.level.block;

import net.minecraft.sounds.SoundEvent;
import octo.game.sound.BlockSounds;

/**
 * The sounds of a block, as blocks named them before the game kept them in a
 * data registry. The game's own are read from there; a mod's are made into an
 * entry of it as a block is given them ({@link BlockSounds}).
 */
public class SoundType {
    public static final SoundType EMPTY = new SoundType(1, 1, null, null, null, null, null);
    public static final SoundType WOOD = BlockSounds.ofGame("wood");
    public static final SoundType GRAVEL = BlockSounds.ofGame("gravel");
    public static final SoundType GRASS = BlockSounds.ofGame("grass");
    public static final SoundType LILY_PAD = BlockSounds.ofGame("lily_pad");
    public static final SoundType STONE = BlockSounds.ofGame("stone");
    public static final SoundType METAL = BlockSounds.ofGame("metal");
    public static final SoundType GLASS = BlockSounds.ofGame("glass");
    public static final SoundType WOOL = BlockSounds.ofGame("wool");
    public static final SoundType SAND = BlockSounds.ofGame("sand");
    public static final SoundType SNOW = BlockSounds.ofGame("snow");
    public static final SoundType POWDER_SNOW = BlockSounds.ofGame("powder_snow");
    public static final SoundType LADDER = BlockSounds.ofGame("ladder");
    public static final SoundType ANVIL = BlockSounds.ofGame("anvil");
    public static final SoundType SLIME_BLOCK = BlockSounds.ofGame("slime_block");
    public static final SoundType HONEY_BLOCK = BlockSounds.ofGame("honey_block");
    public static final SoundType WET_GRASS = BlockSounds.ofGame("wet_grass");
    public static final SoundType CORAL_BLOCK = BlockSounds.ofGame("coral_block");
    public static final SoundType BAMBOO = BlockSounds.ofGame("bamboo");
    public static final SoundType BAMBOO_SAPLING = BlockSounds.ofGame("bamboo_sapling");
    public static final SoundType SCAFFOLDING = BlockSounds.ofGame("scaffolding");
    public static final SoundType SWEET_BERRY_BUSH = BlockSounds.ofGame("sweet_berry_bush");
    public static final SoundType CROP = BlockSounds.ofGame("crop");
    public static final SoundType HARD_CROP = BlockSounds.ofGame("hard_crop");
    public static final SoundType VINE = BlockSounds.ofGame("vine");
    public static final SoundType NETHER_WART = BlockSounds.ofGame("nether_wart");
    public static final SoundType LANTERN = BlockSounds.ofGame("lantern");
    public static final SoundType STEM = BlockSounds.ofGame("stem");
    public static final SoundType NYLIUM = BlockSounds.ofGame("nylium");
    public static final SoundType FUNGUS = BlockSounds.ofGame("fungus");
    public static final SoundType ROOTS = BlockSounds.ofGame("roots");
    public static final SoundType SHROOMLIGHT = BlockSounds.ofGame("shroomlight");
    public static final SoundType WEEPING_VINES = BlockSounds.ofGame("weeping_vines");
    public static final SoundType TWISTING_VINES = BlockSounds.ofGame("vine");
    public static final SoundType SOUL_SAND = BlockSounds.ofGame("soul_sand");
    public static final SoundType SOUL_SOIL = BlockSounds.ofGame("soul_soil");
    public static final SoundType BASALT = BlockSounds.ofGame("basalt");
    public static final SoundType WART_BLOCK = BlockSounds.ofGame("wart_block");
    public static final SoundType NETHERRACK = BlockSounds.ofGame("netherrack");
    public static final SoundType NETHER_BRICKS = BlockSounds.ofGame("nether_bricks");
    public static final SoundType NETHER_SPROUTS = BlockSounds.ofGame("nether_sprouts");
    public static final SoundType NETHER_ORE = BlockSounds.ofGame("nether_ore");
    public static final SoundType BONE_BLOCK = BlockSounds.ofGame("bone_block");
    public static final SoundType NETHERITE_BLOCK = BlockSounds.ofGame("netherite_block");
    public static final SoundType ANCIENT_DEBRIS = BlockSounds.ofGame("ancient_debris");
    public static final SoundType LODESTONE = BlockSounds.ofGame("lodestone");
    public static final SoundType CHAIN = BlockSounds.ofGame("chain");
    public static final SoundType NETHER_GOLD_ORE = BlockSounds.ofGame("nether_gold_ore");
    public static final SoundType GILDED_BLACKSTONE = BlockSounds.ofGame("gilded_blackstone");
    public static final SoundType CANDLE = BlockSounds.ofGame("candle");
    public static final SoundType AMETHYST = BlockSounds.ofGame("amethyst_block");
    public static final SoundType AMETHYST_CLUSTER = BlockSounds.ofGame("amethyst_cluster");
    public static final SoundType SMALL_AMETHYST_BUD = BlockSounds.ofGame("small_amethyst_bud");
    public static final SoundType MEDIUM_AMETHYST_BUD = BlockSounds.ofGame("medium_amethyst_bud");
    public static final SoundType LARGE_AMETHYST_BUD = BlockSounds.ofGame("large_amethyst_bud");
    public static final SoundType TUFF = BlockSounds.ofGame("tuff");
    public static final SoundType TUFF_BRICKS = BlockSounds.ofGame("tuff_bricks");
    public static final SoundType POLISHED_TUFF = BlockSounds.ofGame("polished_tuff");
    public static final SoundType CALCITE = BlockSounds.ofGame("calcite");
    public static final SoundType DRIPSTONE_BLOCK = BlockSounds.ofGame("dripstone_block");
    public static final SoundType POINTED_DRIPSTONE = BlockSounds.ofGame("pointed_dripstone");
    public static final SoundType COPPER = BlockSounds.ofGame("copper");
    public static final SoundType COPPER_BULB = BlockSounds.ofGame("copper_bulb");
    public static final SoundType COPPER_GRATE = BlockSounds.ofGame("copper_grate");
    public static final SoundType COPPER_GOLEM_STATUE = BlockSounds.ofGame("copper_golem_statue");
    public static final SoundType CAVE_VINES = BlockSounds.ofGame("cave_vines");
    public static final SoundType SPORE_BLOSSOM = BlockSounds.ofGame("spore_blossom");
    public static final SoundType CACTUS_FLOWER = BlockSounds.ofGame("cactus_flower");
    public static final SoundType AZALEA = BlockSounds.ofGame("azalea");
    public static final SoundType FLOWERING_AZALEA = BlockSounds.ofGame("flowering_azalea");
    public static final SoundType MOSS_CARPET = BlockSounds.ofGame("moss_carpet");
    public static final SoundType PINK_PETALS = BlockSounds.ofGame("pink_petals");
    public static final SoundType LEAF_LITTER = BlockSounds.ofGame("leaf_litter");
    public static final SoundType MOSS = BlockSounds.ofGame("moss");
    public static final SoundType BIG_DRIPLEAF = BlockSounds.ofGame("big_dripleaf");
    public static final SoundType SMALL_DRIPLEAF = BlockSounds.ofGame("small_dripleaf");
    public static final SoundType ROOTED_DIRT = BlockSounds.ofGame("rooted_dirt");
    public static final SoundType HANGING_ROOTS = BlockSounds.ofGame("hanging_roots");
    public static final SoundType AZALEA_LEAVES = BlockSounds.ofGame("azalea_leaves");
    public static final SoundType SCULK_SENSOR = BlockSounds.ofGame("sculk_sensor");
    public static final SoundType SCULK_CATALYST = BlockSounds.ofGame("sculk_catalyst");
    public static final SoundType SCULK = BlockSounds.ofGame("sculk");
    public static final SoundType SCULK_VEIN = BlockSounds.ofGame("sculk_vein");
    public static final SoundType SCULK_SHRIEKER = BlockSounds.ofGame("sculk_shrieker");
    public static final SoundType GLOW_LICHEN = BlockSounds.ofGame("glow_lichen");
    public static final SoundType DEEPSLATE = BlockSounds.ofGame("deepslate");
    public static final SoundType DEEPSLATE_BRICKS = BlockSounds.ofGame("deepslate_bricks");
    public static final SoundType DEEPSLATE_TILES = BlockSounds.ofGame("deepslate_tiles");
    public static final SoundType POLISHED_DEEPSLATE = BlockSounds.ofGame("polished_deepslate");
    public static final SoundType FROGLIGHT = BlockSounds.ofGame("froglight");
    public static final SoundType FROGSPAWN = BlockSounds.ofGame("frogspawn");
    public static final SoundType MANGROVE_ROOTS = BlockSounds.ofGame("mangrove_roots");
    public static final SoundType MUDDY_MANGROVE_ROOTS = BlockSounds.ofGame("muddy_mangrove_roots");
    public static final SoundType MUD = BlockSounds.ofGame("mud");
    public static final SoundType MUD_BRICKS = BlockSounds.ofGame("mud_bricks");
    public static final SoundType PACKED_MUD = BlockSounds.ofGame("packed_mud");
    public static final SoundType HANGING_SIGN = BlockSounds.ofGame("hanging_sign");
    public static final SoundType NETHER_WOOD_HANGING_SIGN = BlockSounds.ofGame("nether_wood_hanging_sign");
    public static final SoundType BAMBOO_WOOD_HANGING_SIGN = BlockSounds.ofGame("bamboo_wood_hanging_sign");
    public static final SoundType BAMBOO_WOOD = BlockSounds.ofGame("bamboo_wood");
    public static final SoundType NETHER_WOOD = BlockSounds.ofGame("nether_wood");
    public static final SoundType CHERRY_WOOD = BlockSounds.ofGame("cherry_wood");
    public static final SoundType CHERRY_SAPLING = BlockSounds.ofGame("cherry_sapling");
    public static final SoundType CHERRY_LEAVES = BlockSounds.ofGame("cherry_leaves");
    public static final SoundType CHERRY_WOOD_HANGING_SIGN = BlockSounds.ofGame("cherry_wood_hanging_sign");
    public static final SoundType CHISELED_BOOKSHELF = BlockSounds.ofGame("chiseled_bookshelf");
    public static final SoundType SHELF = BlockSounds.ofGame("shelf");
    public static final SoundType SUSPICIOUS_SAND = BlockSounds.ofGame("suspicious_sand");
    public static final SoundType SUSPICIOUS_GRAVEL = BlockSounds.ofGame("suspicious_gravel");
    public static final SoundType DECORATED_POT = BlockSounds.ofGame("decorated_pot");
    public static final SoundType DECORATED_POT_CRACKED = BlockSounds.ofGame("decorated_pot_cracked");
    public static final SoundType TRIAL_SPAWNER = BlockSounds.ofGame("trial_spawner");
    public static final SoundType SPONGE = BlockSounds.ofGame("sponge");
    public static final SoundType WET_SPONGE = BlockSounds.ofGame("wet_sponge");
    public static final SoundType VAULT = BlockSounds.ofGame("vault");
    public static final SoundType CREAKING_HEART = BlockSounds.ofGame("creaking_heart");
    public static final SoundType HEAVY_CORE = BlockSounds.ofGame("heavy_core");
    public static final SoundType COBWEB = BlockSounds.ofGame("cobweb");
    public static final SoundType SPAWNER = BlockSounds.ofGame("spawner");
    public static final SoundType RESIN = BlockSounds.ofGame("resin");
    public static final SoundType RESIN_BRICKS = BlockSounds.ofGame("resin_bricks");
    public static final SoundType IRON = BlockSounds.ofGame("iron");
    public static final SoundType DRIED_GHAST = BlockSounds.ofGame("dried_ghast");
    public static final SoundType SULFUR = BlockSounds.ofGame("sulfur");
    public static final SoundType POTENT_SULFUR = BlockSounds.ofGame("potent_sulfur");
    public static final SoundType SULFUR_SPIKE = BlockSounds.ofGame("sulfur_spike");
    public static final SoundType CINNABAR = BlockSounds.ofGame("cinnabar");
    public static final SoundType SHELF_MUSHROOM = BlockSounds.ofGame("shelf_mushroom");
    public static final SoundType POPLAR_LEAVES = BlockSounds.ofGame("poplar_leaves");
    public static final SoundType STRAW_BED = BlockSounds.ofGame("straw_bed");
    public static final SoundType RED_SHRUB = BlockSounds.ofGame("red_shrub");

    public final float volume;
    public final float pitch;
    private final SoundEvent breakSound;
    private final SoundEvent stepSound;
    private final SoundEvent placeSound;
    private final SoundEvent hitSound;
    private final SoundEvent fallSound;

    public SoundType(float volume, float pitch, SoundEvent breakSound, SoundEvent stepSound, SoundEvent placeSound,
            SoundEvent hitSound, SoundEvent fallSound) {
        this.volume = volume;
        this.pitch = pitch;
        this.breakSound = breakSound;
        this.stepSound = stepSound;
        this.placeSound = placeSound;
        this.hitSound = hitSound;
        this.fallSound = fallSound;
    }

    public float getVolume() {
        return volume;
    }

    public float getPitch() {
        return pitch;
    }

    public SoundEvent getBreakSound() {
        return BlockSounds.orSilence(breakSound);
    }

    public SoundEvent getStepSound() {
        return BlockSounds.orSilence(stepSound);
    }

    public SoundEvent getPlaceSound() {
        return BlockSounds.orSilence(placeSound);
    }

    public SoundEvent getHitSound() {
        return BlockSounds.orSilence(hitSound);
    }

    public SoundEvent getFallSound() {
        return BlockSounds.orSilence(fallSound);
    }
}
