package octo.game.level;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's placement, which answered its type where the game asks for its codec. */
@Overridden("net/minecraft/world/level/levelgen/placement/PlacementModifier")
public interface PlacementOfType {
    PlacementModifierType<?> type();

    static MapCodec<?> codec(PlacementOfType placement) {
        return TypeCodec.of(placement.type());
    }
}
