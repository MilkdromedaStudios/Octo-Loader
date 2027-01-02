package octo.game.registry;

import java.util.Locale;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * A tag the game has no constant for any more, by the name the constant had.
 * A mod's own data, or Octo's, may still fill it; with nothing in it, nothing
 * is of the tag, which a mod asks about the same way.
 */
public final class TagNames {
    private TagNames() {
    }

    private static <T> TagKey<T> tag(ResourceKey<? extends Registry<T>> registry, String constant) {
        return TagKey.create(registry, Identifier.withDefaultNamespace(constant.toLowerCase(Locale.ROOT)));
    }

    @Instead(value = "net/minecraft/tags/ItemTags.*", kind = Instead.Kind.READ)
    public static TagKey<Item> item(String constant) {
        return tag(Registries.ITEM, constant);
    }

    @Instead(value = "net/minecraft/tags/BlockTags.*", kind = Instead.Kind.READ)
    public static TagKey<Block> block(String constant) {
        return tag(Registries.BLOCK, constant);
    }

    @Instead(value = "net/minecraft/tags/FluidTags.*", kind = Instead.Kind.READ)
    public static TagKey<Fluid> fluid(String constant) {
        return tag(Registries.FLUID, constant);
    }

    @Instead(value = "net/minecraft/tags/EntityTypeTags.*", kind = Instead.Kind.READ)
    public static TagKey<EntityType<?>> entity(String constant) {
        return tag(Registries.ENTITY_TYPE, constant);
    }
}
