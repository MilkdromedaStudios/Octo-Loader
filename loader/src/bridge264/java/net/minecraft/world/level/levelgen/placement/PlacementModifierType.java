package net.minecraft.world.level.levelgen.placement;

/**
 * What a placement modifier's codec was registered as: mods make theirs of a
 * lambda that answers the codec. Here it is only a name for that; the codec
 * is asked of it where it is registered ({@link octo.game.level.TypeCodec}).
 */
public interface PlacementModifierType<P extends PlacementModifier> {
}
