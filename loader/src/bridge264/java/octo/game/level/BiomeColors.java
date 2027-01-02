package octo.game.level;

import com.google.common.collect.MapMaker;
import net.minecraft.core.Holder;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.attribute.BackgroundMusic;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Map;
import java.util.Optional;

/** A biome's sky, fog, water and music, which were its own and are attributes of its surroundings now. */
public final class BiomeColors {
    private static final String BIOME = "net/minecraft/world/level/biome/Biome.";
    private static final String EFFECTS = "net/minecraft/world/level/biome/BiomeSpecialEffects.";

    /** Whose effects these are: the colours are kept with the biome. */
    private static final Map<BiomeSpecialEffects, Biome> OF = new MapMaker().weakKeys().weakValues().makeMap();

    private BiomeColors() {
    }

    @Instead(value = { BIOME + "getSpecialEffects", BIOME + "getModifiedSpecialEffects" }, always = true)
    public static BiomeSpecialEffects effects(Biome biome) {
        BiomeSpecialEffects effects = biome.getSpecialEffects();
        OF.put(effects, biome);
        return effects;
    }

    private static int color(Biome biome, EnvironmentAttribute<Vector3fc> attribute) {
        Vector3fc color = biome == null ? attribute.defaultValue()
                : biome.getAttributes().applyModifier(attribute, attribute.defaultValue());
        return channel(color.x()) << 16 | channel(color.y()) << 8 | channel(color.z());
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }

    @Instead(BIOME + "getFogColor")
    public static int fog(Biome biome) {
        return color(biome, EnvironmentAttributes.FOG_COLOR);
    }

    @Instead(BIOME + "getSkyColor")
    public static int sky(Biome biome) {
        return color(biome, EnvironmentAttributes.SKY_COLOR);
    }

    @Instead(BIOME + "getWaterFogColor")
    public static int waterFog(Biome biome) {
        return color(biome, EnvironmentAttributes.WATER_FOG_COLOR);
    }

    @Instead(EFFECTS + "getFogColor")
    public static int fog(BiomeSpecialEffects effects) {
        return fog(OF.get(effects));
    }

    @Instead(EFFECTS + "getSkyColor")
    public static int sky(BiomeSpecialEffects effects) {
        return sky(OF.get(effects));
    }

    @Instead(EFFECTS + "getWaterFogColor")
    public static int waterFog(BiomeSpecialEffects effects) {
        return waterFog(OF.get(effects));
    }

    @Instead(BIOME + "getBackgroundMusic")
    public static Optional<Music> music(Biome biome) {
        return biome.getAttributes().applyModifier(EnvironmentAttributes.BACKGROUND_MUSIC, BackgroundMusic.EMPTY)
                .defaultMusic();
    }

    @Instead(EFFECTS + "getBackgroundMusic")
    public static Optional<Music> music(BiomeSpecialEffects effects) {
        Biome biome = OF.get(effects);
        return biome == null ? Optional.empty() : music(biome);
    }

    @Instead("net/minecraft/sounds/Music.getEvent")
    public static Holder<SoundEvent> event(Music music) {
        return music.sound();
    }

    @Instead("net/minecraft/world/phys/Vec3.fromRGB24")
    public static Vec3 rgb(int color) {
        return new Vec3((color >> 16 & 255) / 255.0, (color >> 8 & 255) / 255.0, (color & 255) / 255.0);
    }
}
