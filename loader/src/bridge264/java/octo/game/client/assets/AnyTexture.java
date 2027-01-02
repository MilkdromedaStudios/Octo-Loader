package octo.game.client.assets;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import net.minecraft.client.renderer.texture.atlas.sources.SingleFile;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Every texture a mod's models are drawn with, wherever it lies.
 *
 * <p>The game puts what is in {@code textures/block} on one sheet and what is
 * in {@code textures/item} on another, and a model has the textures of its
 * sheet or none. Mods' lay where they liked, and a block was drawn with an
 * item's.
 */
public final class AnyTexture {
    static final Identifier EGG = Identifier.withDefaultNamespace("item/octo_egg");
    static final Identifier SPOTS = Identifier.withDefaultNamespace("item/octo_egg_spots");

    private AnyTexture() {
    }

    @Asks(value = "net/minecraft/client/renderer/texture/atlas/SpriteSourceList.load("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/Identifier;)"
            + "Lnet/minecraft/client/renderer/texture/atlas/SpriteSourceList;", after = true)
    public static SpriteSourceList sheets(ResourceManager manager, Identifier sheet, SpriteSourceList list) {
        try {
            List<SpriteSource> sources = Hidden.read(SpriteSourceList.class, "sources", list);

            if (sheet.equals(Identifier.withDefaultNamespace("blocks"))) {
                ModAssets.of(manager).amongBlocks.forEach((as, texture) -> sources.add(0,
                        new SingleFile(texture, Optional.of(as))));
            } else if (sheet.equals(Identifier.withDefaultNamespace("items"))) {
                sources.add(0, new Eggs());
            }
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            ModAssets.LOG.warn("mods' own textures could not be added to {}: {}", sheet, Failures.describe(e));
        }

        return list;
    }

    /** A texture that is on neither sheet: the one likest to it. */
    @Asks(value = "net/minecraft/client/resources/model/sprite/MaterialBaker.bake("
            + "Lnet/minecraft/client/resources/model/sprite/Material;)"
            + "Lnet/minecraft/client/resources/model/sprite/Material$Baked;", after = true)
    public static Material.Baked near(MaterialBaker baker, Material material, Material.Baked found) {
        if (found != null) {
            return found;
        }

        SpriteLoader.Preparations blocks = Hidden.read(MaterialBaker.class, "blockAtlas", baker);
        SpriteLoader.Preparations items = Hidden.read(MaterialBaker.class, "itemAtlas", baker);
        boolean item = material.sprite().getPath().startsWith("item");

        for (SpriteLoader.Preparations sheet : item ? List.of(items, blocks) : List.of(blocks, items)) {
            Identifier near = ModAssets.nearest(material.sprite(), sheet.regions().keySet());
            TextureAtlasSprite sprite = near == null ? null : sheet.getSprite(near);

            if (sprite != null) {
                ModAssets.LOG.info("no texture {}; {} is drawn in its place", material.sprite(), near);
                return new Material.Baked(sprite, material.forceTranslucent());
            }
        }

        return null;
    }

    /** A face whose texture is called otherwise than any the model names: the likest of those it does. */
    @Asks(value = "net/minecraft/client/resources/model/sprite/MaterialBaker.resolveSlot("
            + "Lnet/minecraft/client/resources/model/sprite/TextureSlots;Ljava/lang/String;"
            + "Lnet/minecraft/client/resources/model/ModelDebugName;)"
            + "Lnet/minecraft/client/resources/model/sprite/Material$Baked;")
    public static Material.Baked slot(MaterialBaker baker, TextureSlots slots, String slot, ModelDebugName model) {
        if (slots.getMaterial(slot) != null) {
            return null;
        }

        Map<String, Material> own = Hidden.read(TextureSlots.class, "resolvedValues", slots);

        if (own.isEmpty() || model.debugName().startsWith("minecraft:")) {
            return null;
        }

        String asked = slot.startsWith("#") ? slot.substring(1) : slot;
        String near = Stream.of("all", "side", "texture", "layer0", "0", "particle").filter(own::containsKey)
                .findFirst().orElseGet(() -> own.keySet().stream().sorted().findFirst().orElseThrow());

        for (String name : own.keySet()) {
            if (name.contains(asked) || asked.contains(name)) {
                near = name;
            }
        }

        return baker.get(own.get(near), model);
    }

    /** An item may be drawn from both sheets: each face of it is drawn with its own. */
    @Asks("net/minecraft/client/renderer/item/CuboidItemModelWrapper.validateAtlasUsage(Ljava/util/List;)V")
    public static Object mixed(List<?> quads) {
        return Boolean.TRUE;
    }

    /**
     * An egg, and the spots on it. Every spawn egg was the one pair in two
     * colours of the mod's choosing, and the game has a picture for each of
     * its own instead.
     */
    private record Eggs() implements SpriteSource {
        private static final int[] WIDTHS = { 0, 4, 6, 8, 8, 10, 10, 12, 12, 12, 12, 10, 8, 6, 0, 0 };
        private static final int[][] DOTS = { { 7, 2 }, { 5, 4 }, { 10, 5 }, { 7, 7 }, { 3, 8 }, { 11, 9 }, { 5, 11 },
                { 8, 11 } };

        @Override
        public void run(ResourceManager manager, Output output) {
            output.add(EGG, loader -> contents(EGG, egg()));
            output.add(SPOTS, loader -> contents(SPOTS, spots()));
        }

        private static SpriteContents contents(Identifier id, NativeImage image) {
            return new SpriteContents(id, new FrameSize(16, 16), image);
        }

        private static NativeImage egg() {
            NativeImage image = new NativeImage(16, 16, true);

            for (int y = 0; y < 16; y++) {
                int left = 8 - WIDTHS[y] / 2;

                for (int x = left; x < left + WIDTHS[y]; x++) {
                    boolean edge = x == left || x == left + WIDTHS[y] - 1 || y == 1 || y == 13;
                    int shade = edge ? 0x8C : 0xFF - Math.max(0, x + y - 12) * 7;
                    image.setPixel(x, y, 0xFF000000 | shade * 0x010101);
                }
            }

            return image;
        }

        private static NativeImage spots() {
            NativeImage image = new NativeImage(16, 16, true);

            for (int[] dot : DOTS) {
                for (int i = 0; i < 4; i++) {
                    int x = dot[0] + i % 2;
                    int y = dot[1] + i / 2;
                    image.setPixel(x, y, i == 3 ? 0xFFC8C8C8 : 0xFFFFFFFF);
                }
            }

            return image;
        }

        @Override
        public MapCodec<? extends SpriteSource> codec() {
            return MapCodec.unit(this);
        }
    }
}
