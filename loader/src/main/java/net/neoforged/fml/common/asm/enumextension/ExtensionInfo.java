package net.neoforged.fml.common.asm.enumextension;

/**
 * Whether an enum of the game's was extended by mods, and by how many
 * constants: what FML's launcher adds to every enum NeoForge lets mods extend.
 *
 * <p>NeoForge asks {@code RecipeBookType} right after registration; without
 * the answer, the whole of its work after registration — entity attributes,
 * spawn placements, the blocks of block entity types, creative tab order — was
 * skipped.
 */
public record ExtensionInfo(boolean extended, int vanillaCount, int totalCount) {
    public static <T extends Enum<T>> ExtensionInfo nonExtended(Class<T> type) {
        return of(type, 0);
    }

    /** One that {@code added} constants were added to. */
    public static ExtensionInfo of(Class<?> type, int added) {
        int count = type.getEnumConstants() == null ? 0 : type.getEnumConstants().length;
        return new ExtensionInfo(added > 0, count - added, count);
    }
}
