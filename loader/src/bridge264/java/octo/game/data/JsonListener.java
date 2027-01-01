package octo.game.data;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;

/**
 * The listener older mods read their own JSON with, which was told a folder
 * and handed over the JSON as it stands. One built for 26.x wants a codec
 * besides; without, it read nothing and failed the whole data load.
 */
@InPlaceOf("net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener")
public abstract class JsonListener<T> extends SimpleJsonResourceReloadListener<T> {
    @SuppressWarnings("unchecked")
    protected JsonListener(Gson gson, String folder) {
        super((Codec<T>) (Codec<?>) ExtraCodecs.JSON, FileToIdConverter.json(folder));
    }

    protected JsonListener(Codec<T> codec, FileToIdConverter files) {
        super(codec, files);
    }
}
