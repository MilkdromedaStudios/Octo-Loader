package octo.game.client;

import net.minecraft.server.packs.resources.Resource;
import net.minecraft.client.resources.palette.Palette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** The textures mods keep themselves, among those the game makes from its packs. */
public final class Textures {
    private static final Map<Identifier, AbstractTexture> ADDED = new ConcurrentHashMap<>();

    private Textures() {
    }

    @Instead("net/minecraft/client/renderer/texture/TextureManager.register")
    public static void register(TextureManager textures, Identifier id, AbstractTexture texture) {
        if (texture instanceof ReloadableTexture reloadable) {
            registerAndLoad(textures, id, reloadable);
            return;
        }

        // One named again takes the place of the other, which nothing draws with any more.
        textures.registerProvider(id, new ExternalTextureProvider(texture, (name, directory) -> {
        }));
        AbstractTexture before = ADDED.put(id, texture);

        if (before != null && before != texture) {
            before.close();
        }
    }

    @Instead("net/minecraft/client/renderer/texture/TextureManager.registerAndLoad")
    public static void registerAndLoad(TextureManager textures, Identifier id, ReloadableTexture texture) {
        textures.registerProvider(id, new Read(texture));
    }

    @Asks("net/minecraft/client/renderer/texture/TextureManager.release(Lnet/minecraft/resources/Identifier;)V")
    public static Object released(TextureManager textures, Identifier id) {
        AbstractTexture texture = ADDED.remove(id);

        if (texture != null) {
            texture.close();
        }

        return null;
    }

    /** An atlas, which mods name by its texture as well as by what it is called. */
    @Instead("net/minecraft/client/resources/model/ModelManager.getAtlas")
    public static TextureAtlas atlas(ModelManager models, Identifier id) {
        TextureAtlas[] found = new TextureAtlas[2];
        Minecraft.getInstance().getAtlasManager().forEach((name, atlas) -> {
            if (name.equals(id) || atlas.location().equals(id)) {
                found[0] = atlas;
            }

            if (atlas.location().equals(TextureAtlas.LOCATION_BLOCKS)) {
                found[1] = atlas;
            }
        });
        return found[0] == null ? found[1] : found[0];
    }

    @Instead(value = "net/minecraft/world/inventory/InventoryMenu.BLOCK_ATLAS", kind = Instead.Kind.READ)
    public static Identifier blocks() {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Instead("net/minecraft/client/Minecraft.getTextureAtlas")
    public static Function<Identifier, TextureAtlasSprite> atlas(Minecraft minecraft, Identifier id) {
        return sprite -> atlas(minecraft.getModelManager(), id).getSprite(sprite);
    }

    /** What a texture is registered as; one that is not is, from here on. */
    static Identifier id(AbstractTexture texture) {
        for (Map.Entry<Identifier, AbstractTexture> added : ADDED.entrySet()) {
            if (added.getValue() == texture) {
                return added.getKey();
            }
        }

        if (texture instanceof Shown shown && shown.id != null) {
            return shown.id;
        }

        Identifier id = Identifier.fromNamespaceAndPath("octo", "texture/" + System.identityHashCode(texture));
        register(Minecraft.getInstance().getTextureManager(), id, texture);
        return id;
    }

    @Instead("net/minecraft/client/renderer/texture/TextureManager.getTexture")
    public static AbstractTexture texture(TextureManager textures, Identifier id) {
        AbstractTexture texture = texture(textures.getTexture(id));

        if (texture instanceof Shown shown) {
            shown.id = id;
        }

        return texture;
    }

    @Converts
    public static AbstractTexture texture(TextureHandle handle) {
        return handle instanceof AbstractTexture texture ? texture : handle == null ? null : new Shown(handle);
    }

    /** One of the game's own, for a mod that asks for it. */
    private static final class Shown extends AbstractTexture {
        private Identifier id;

        Shown(TextureHandle handle) {
            this.textureView = handle.textureView();
            this.texture = handle instanceof TextureResources resources ? resources.texture()
                    : textureView.texture();
            this.sampler = handle.sampler();
        }

        @Override
        public void close() {
            // The game closes it.
        }
    }

    private record Read(ReloadableTexture texture) implements TextureProvider<TextureContents, TextureHandle> {
        @Override
        public TextureContents prepareState(ResourceManager resources, Identifier id) throws IOException {
            return texture.loadContents(resources);
        }

        @Override
        public TextureContents missingState() {
            return TextureContents.createMissing();
        }

        @Override
        public TextureHandle createTexture(TextureContents contents, Identifier id) {
            texture.apply(contents);
            return texture;
        }

        @Override
        public void dumpContents(Identifier id, Path directory, TextureHandle handle) {
        }

        @Override
        public void releaseTexture(TextureHandle handle) {
            texture.close();
        }
    }

    // ------------------------------------------------------------ trim palettes

    private static final String OLD_PALETTES = "trims/color_palettes/";

    /**
     * Where the colours an atlas paints textures over in are kept: any texture
     * until 26.3, which a mod's atlas names by its path, and a folder of their
     * own since, the game's having moved there from {@code color_palettes}.
     */
    @Asks("net/minecraft/client/renderer/texture/atlas/sources/PalettedPermutations.loadPaletteEntryFromImage("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/Identifier;)"
            + "Lnet/minecraft/client/resources/palette/Palette;")
    public static Palette palette(ResourceManager resources, Identifier id) {
        if (resources.getResource(Palette.ID_CONVERTER.idToFile(id)).isPresent()) {
            return null;
        }

        Resource old = resources.getResource(id.withPath(path -> "textures/" + path + ".png")).orElse(null);

        if (old == null && id.getPath().startsWith(OLD_PALETTES)) {
            String name = id.getPath().substring(OLD_PALETTES.length());
            Identifier now = id.withPath(name.equals("trim_palette") ? "trim_base" : "trim/" + name);
            old = resources.getResource(Palette.ID_CONVERTER.idToFile(now)).orElse(null);
        }

        try {
            return old == null ? null : Palette.load(old);
        } catch (java.io.IOException e) {
            return null;
        }
    }
}
