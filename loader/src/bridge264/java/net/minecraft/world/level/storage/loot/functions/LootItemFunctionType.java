package net.minecraft.world.level.storage.loot.functions;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import octo.game.level.CodecType;

/** A kind of loot function, as mods registered it until the game kept the codec alone. */
public class LootItemFunctionType<T extends LootItemFunction> extends CodecType<T> {
    public LootItemFunctionType(MapCodec<? extends T> codec) {
        super(codec);
    }

    public LootItemFunctionType(Codec<? extends T> codec) {
        super(codec);
    }
}
