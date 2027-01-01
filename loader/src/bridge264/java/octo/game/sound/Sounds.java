package octo.game.sound;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * {@code SoundEvents}' constants the game registers in groups now, without a
 * field for each. Every one is named after its sound: {@code
 * block.wood.break} was {@code WOOD_BREAK}.
 */
public final class Sounds {
    private static final Map<String, String> UNLIKE = Map.of(
            "BUBBLE_POP", "ui.hud.bubble_pop",
            "FROGSPAWNSTEP", "block.frogspawn.step",
            "EMPTY", "intentionally_empty");

    private static volatile Map<String, Identifier> byField = Map.of();

    private Sounds() {
    }

    @Instead(value = "net/minecraft/sounds/SoundEvents.*", kind = Instead.Kind.READ)
    public static Object named(String field, String descriptor) {
        Identifier id = id(field);
        boolean held = descriptor.startsWith("Lnet/minecraft/core/Holder");
        Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.get(id).map(holder -> (Holder<SoundEvent>) holder)
                .orElse(null);

        if (sound == null) {
            SoundEvent made = SoundEvent.createVariableRangeEvent(id);
            return held ? Holder.direct(made) : made;
        }

        return held ? sound : sound.value();
    }

    private static Identifier id(String field) {
        Identifier found = byField().get(field);

        if (found != null) {
            return found;
        }

        String name = field.toLowerCase(Locale.ROOT);

        if (UNLIKE.containsKey(field)) {
            name = UNLIKE.get(field);
        } else if (name.startsWith("sculk_block_")) {
            name = "block.sculk." + name.substring("sculk_block_".length());
        } else if (name.endsWith("_baby")) {
            // CAT_HURT_BABY: entity.baby_cat.hurt
            int split = name.indexOf('_');
            name = "entity.baby_" + name.substring(0, split) + "."
                    + name.substring(split + 1, name.length() - "_baby".length());
        } else if (name.indexOf('_') > 0) {
            int split = name.lastIndexOf('_');
            name = "block." + name.substring(0, split) + "." + name.substring(split + 1);
        }

        return Identifier.withDefaultNamespace(name);
    }

    private static Map<String, Identifier> byField() {
        Map<String, Identifier> known = byField;

        if (known.isEmpty()) {
            known = new HashMap<>();

            for (Identifier id : BuiltInRegistries.SOUND_EVENT.keySet()) {
                String path = id.getPath();
                int first = path.indexOf('.');

                if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && first > 0) {
                    String field = path.substring(first + 1).replace('.', '_').toUpperCase(Locale.ROOT);

                    // A block's wherever two are named alike.
                    if (path.startsWith("block.")) {
                        known.put(field, id);
                    } else {
                        known.putIfAbsent(field, id);
                    }
                }
            }

            byField = known;
        }

        return known;
    }

    @Converts
    public static Holder.Reference<SoundEvent> registered(SoundEvent sound) {
        return sound != null && BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound) instanceof Holder.Reference<SoundEvent> held
                ? held : null;
    }

    /** What plays for a sound no longer asked for by the sound itself. */
    public static final class Interface {
        private Interface() {
        }

        @Instead("net/minecraft/client/resources/sounds/SimpleSoundInstance.forUI")
        public static SimpleSoundInstance forUI(Holder<SoundEvent> sound, float pitch) {
            return SimpleSoundInstance.forUI(sound, pitch, 0.25F);
        }

        @Instead("net/minecraft/client/resources/sounds/SimpleSoundInstance.forUI")
        public static SimpleSoundInstance forUI(SoundEvent sound, float pitch) {
            return SimpleSoundInstance.forUI(Holder.direct(sound), pitch, 0.25F);
        }

        @Instead("net/minecraft/client/resources/sounds/SimpleSoundInstance.forUI")
        public static SimpleSoundInstance forUI(SoundEvent sound, float pitch, float volume) {
            return SimpleSoundInstance.forUI(Holder.direct(sound), pitch, volume);
        }
    }
}
