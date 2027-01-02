package net.minecraft.world.level.storage.loot.entries;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import octo.game.level.CodecType;

/** A kind of entry in a loot pool, as mods registered it until the game kept the codec alone. */
public class LootPoolEntryType extends CodecType<LootPoolEntryContainer> {
    public LootPoolEntryType(MapCodec<? extends LootPoolEntryContainer> codec) {
        super(codec);
    }

    public LootPoolEntryType(Codec<? extends LootPoolEntryContainer> codec) {
        super(codec);
    }
}
