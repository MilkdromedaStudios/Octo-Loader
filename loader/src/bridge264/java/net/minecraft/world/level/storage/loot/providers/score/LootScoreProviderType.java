package net.minecraft.world.level.storage.loot.providers.score;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import octo.game.level.CodecType;

/** A kind of source of a name on the scoreboard, as mods registered it until the game kept the codec alone. */
public class LootScoreProviderType extends CodecType<ScoreboardNameProvider> {
    public LootScoreProviderType(MapCodec<? extends ScoreboardNameProvider> codec) {
        super(codec);
    }

    public LootScoreProviderType(Codec<? extends ScoreboardNameProvider> codec) {
        super(codec);
    }
}
