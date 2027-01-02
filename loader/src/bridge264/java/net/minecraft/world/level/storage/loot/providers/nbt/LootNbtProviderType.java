package net.minecraft.world.level.storage.loot.providers.nbt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import octo.game.level.CodecType;

/** A kind of source of saved data, as mods registered it until the game kept the codec alone. */
public class LootNbtProviderType extends CodecType<NbtProvider> {
    public LootNbtProviderType(MapCodec<? extends NbtProvider> codec) {
        super(codec);
    }

    public LootNbtProviderType(Codec<? extends NbtProvider> codec) {
        super(codec);
    }
}
