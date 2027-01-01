package octo.game.sound;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Opens;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Between the sounds blocks were given as objects and the data registry the
 * game keeps them in since 26.4.
 *
 * <p>A mod's own {@code SoundType} is no data pack's: it gets a key, and the
 * block state that asks for the key's sounds is answered with them before the
 * registry is asked ({@link #sounds}).
 */
@Opens("net/minecraft/world/level/block/state/BlockBehaviour.blockSoundSet")
public final class BlockSounds {
    private static final Map<SoundType, ResourceKey<BlockSoundSet>> KEYS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<BlockSoundSet>, SoundType> TYPES = new ConcurrentHashMap<>();
    /** The sounds of the keys that are mods' own. */
    private static final Map<ResourceKey<BlockSoundSet>, Holder<BlockSoundSet>> ADDED = new ConcurrentHashMap<>();

    private static final SoundEvent SILENCE =
            SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("intentionally_empty"));

    private BlockSounds() {
    }

    public static SoundEvent orSilence(SoundEvent sound) {
        return sound == null ? SILENCE : sound;
    }

    /** One of the game's own, as the data it ships says. */
    public static SoundType ofGame(String name) {
        ResourceKey<BlockSoundSet> key = ResourceKey.create(Registries.BLOCK_SOUND_SET,
                Identifier.withDefaultNamespace(name));
        JsonObject data = new JsonObject();

        try (InputStream in = BlockSoundSet.class.getResourceAsStream("/data/minecraft/block_sound_set/" + name
                + ".json")) {
            if (in != null) {
                data = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } catch (IOException | RuntimeException e) {
            // Without its data it is a silent one, as the game itself would have it.
        }

        SoundType type = new SoundType(data.has("volume") ? data.get("volume").getAsFloat() : 1,
                data.has("pitch") ? data.get("pitch").getAsFloat() : 1, sound(data, "break_sound"),
                sound(data, "step_sound"), sound(data, "place_sound"), sound(data, "hit_sound"),
                sound(data, "fall_sound"));
        KEYS.put(type, key);
        TYPES.putIfAbsent(key, type);
        return type;
    }

    private static SoundEvent sound(JsonObject data, String name) {
        return data.has(name) && data.get(name).isJsonPrimitive()
                ? BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(data.get(name).getAsString())) : null;
    }

    @Converts
    public static ResourceKey<BlockSoundSet> key(SoundType type) {
        if (type == null) {
            return BlockSoundSets.STONE;
        }

        return KEYS.computeIfAbsent(type, added -> {
            ResourceKey<BlockSoundSet> key = ResourceKey.create(Registries.BLOCK_SOUND_SET,
                    Identifier.fromNamespaceAndPath("octo", "carried/" + KEYS.size()));
            TYPES.put(key, added);
            return key;
        });
    }

    /** The sounds a key stands for, for code that reads them as it did. */
    public static SoundType type(ResourceKey<BlockSoundSet> key) {
        // The game's constants are made with the class; afterwards they are all here.
        SoundType known = key == null ? SoundType.EMPTY : TYPES.get(key);

        if (known == null && key.identifier().getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
            SoundType unnamed = ofGame(key.identifier().getPath());
            return TYPES.getOrDefault(key, unnamed);
        }

        return known == null ? SoundType.STONE : known;
    }

    @Asks("net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase.getSoundsAsHolder"
            + "(Lnet/minecraft/world/level/LevelReader;)Ljava/util/Optional;")
    public static Optional<Holder<BlockSoundSet>> sounds(BlockBehaviour.BlockStateBase state, LevelReader level) {
        ResourceKey<BlockSoundSet> key = state.getSounds().orElse(null);

        if (key == null || !key.identifier().getNamespace().equals("octo")) {
            return null;
        }

        SoundType type = TYPES.get(key);
        return type == null ? null : Optional.of(ADDED.computeIfAbsent(key, added -> Holder.direct(
                new BlockSoundSet(type.getVolume(), type.getPitch(), held(type.getBreakSound()),
                        held(type.getStepSound()), held(type.getPlaceSound()), held(type.getHitSound()),
                        held(type.getFallSound())))));
    }

    private static Holder<SoundEvent> held(SoundEvent sound) {
        return sound == null || sound == SILENCE ? null : BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound);
    }

    @Instead("net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase.getSoundType")
    public static SoundType of(BlockBehaviour.BlockStateBase state) {
        return type(state.getSounds().orElse(null));
    }

    @Instead(value = "net/minecraft/world/level/block/state/BlockBehaviour.getSoundType", kind = Instead.Kind.SUPER)
    public static SoundType of(BlockBehaviour block, BlockState state) {
        return of(block);
    }

    @SuppressWarnings("unchecked")
    @Instead(value = "net/minecraft/world/level/block/state/BlockBehaviour.soundType", kind = Instead.Kind.READ)
    public static SoundType of(BlockBehaviour block) {
        return type(octo.game.Hidden.<Optional<ResourceKey<BlockSoundSet>>>read(BlockBehaviour.class, "blockSoundSet",
                block).orElse(null));
    }

    /** A block that says for itself what it sounds like. */
    @Overridden("net/minecraft/world/level/block/state/BlockBehaviour")
    public interface Sounding {
        SoundType getSoundType(BlockState state);

        static Optional<ResourceKey<BlockSoundSet>> getSounds(Sounding block, BlockState state) {
            return Optional.of(key(block.getSoundType(state)));
        }
    }
}
