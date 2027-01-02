package net.minecraft.world.level.storage.loot.predicates;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import octo.game.level.CodecType;

/** A kind of loot condition, as mods registered it until the game kept the codec alone. */
public class LootItemConditionType extends CodecType<LootItemCondition> {
    public LootItemConditionType(MapCodec<? extends LootItemCondition> codec) {
        super(codec);
    }

    public LootItemConditionType(Codec<? extends LootItemCondition> codec) {
        super(codec);
    }
}
