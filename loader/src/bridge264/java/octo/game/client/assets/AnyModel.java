package octo.game.client.assets;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Every block and model a mod has, with a look: its own, or the nearest to it there is. */
public final class AnyModel {
    static final Identifier EGG = Identifier.withDefaultNamespace("item/template_spawn_egg");
    private static final Identifier FLAT = Identifier.withDefaultNamespace("item/generated");
    private static final Identifier CUBE = Identifier.withDefaultNamespace("block/cube_all");

    private AnyModel() {
    }

    // ---------------------------------------------------------------- models

    @Asks(value = "net/minecraft/client/resources/model/ModelManager.loadBlockModels("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/concurrent/Executor;)"
            + "Ljava/util/concurrent/CompletableFuture;", after = true)
    public static CompletableFuture<Map<Identifier, UnbakedModel>> models(ResourceManager manager, Executor executor,
            CompletableFuture<Map<Identifier, UnbakedModel>> loading) {
        return loading.thenApplyAsync(models -> {
            try {
                return whole(ModAssets.of(manager), models);
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                ModAssets.LOG.warn("mods' models are left as they are: {}", Failures.describe(e));
                return models;
            }
        }, executor);
    }

    static Map<Identifier, UnbakedModel> whole(ModAssets assets, Map<Identifier, UnbakedModel> models) {
        Map<Identifier, UnbakedModel> out = new HashMap<>(models);

        // What every spawn egg was made of.
        out.computeIfAbsent(EGG, id -> flat(AnyTexture.EGG, AnyTexture.SPOTS));
        assets.cubes.forEach((id, texture) -> out.put(id, new CuboidModel(null, null, null, null,
                new TextureSlots.Data.Builder().addTexture("all", new Material(texture)).build(), CUBE)));
        AnyItem.pictures(assets).forEach((id, texture) -> out.put(id, flat(texture)));
        assets.models.forEach((id, file) -> file.perspectives().forEach((way, json) -> {
            try {
                out.put(ModAssets.held(id, way), CuboidModel.fromStream(new java.io.StringReader(json.toString())));
            } catch (RuntimeException e) {
                ModAssets.LOG.warn("{} cannot be read as it is held {}: {}", id, way, Failures.describe(e));
            }
        }));

        models.forEach((id, model) -> {
            if (!(model instanceof CuboidModel read) || !ModAssets.isMods(id)) {
                return;
            }

            Identifier parent = read.parent();

            if (parent != null && !out.containsKey(parent) && !parent.getPath().startsWith("builtin/")) {
                parent = ModAssets.nearest(parent, out.keySet());
                ModAssets.LOG.info("{} is made of {}, which is not there; {} is taken", id, read.parent(),
                        parent == null ? "nothing" : parent);
            } else if (parent != null && parent.getPath().equals("builtin/entity")) {
                // Drawn by the mod's own code, which needs only where it is held.
                parent = null;
            }

            TextureSlots.Data slots = id.getPath().startsWith("item/") ? read.textureSlots()
                    : amongBlocks(assets, id, read.textureSlots());

            if (parent != read.parent() || slots != read.textureSlots()) {
                out.put(id, new CuboidModel(read.geometry(), read.guiLight(), read.ambientOcclusion(),
                        read.transforms(), slots, parent));
            }
        });

        return out;
    }

    static CuboidModel flat(Identifier... layers) {
        TextureSlots.Data.Builder slots = new TextureSlots.Data.Builder();

        for (int layer = 0; layer < layers.length; layer++) {
            slots.addTexture("layer" + layer, new Material(layers[layer]));
        }

        return new CuboidModel(null, null, null, null, slots.build(), FLAT);
    }

    /** A block's textures, with an item's among them taken from where it lies among the blocks'. */
    private static TextureSlots.Data amongBlocks(ModAssets assets, Identifier id, TextureSlots.Data slots) {
        ModAssets.File file = assets.models.get(id);

        if (file == null) {
            return slots;
        }

        Map<String, TextureSlots.SlotContents> now = null;

        for (Map.Entry<String, Identifier> texture : file.textures().entrySet()) {
            Identifier among = ModAssets.amongBlocks(texture.getValue());

            if (slots.values().containsKey(texture.getKey()) && assets.amongBlocks.containsKey(among)) {
                now = now == null ? new HashMap<>(slots.values()) : now;
                now.putAll(new TextureSlots.Data.Builder().addTexture(texture.getKey(), new Material(among)).build()
                        .values());
            }
        }

        return now == null ? slots : new TextureSlots.Data(Map.copyOf(now));
    }

    // ---------------------------------------------------------------- blocks

    @Asks(value = "net/minecraft/client/resources/model/BlockStateModelLoader.loadBlockStates("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/concurrent/Executor;)"
            + "Ljava/util/concurrent/CompletableFuture;", after = true)
    public static CompletableFuture<BlockStateModelLoader.LoadedModels> blocks(ResourceManager manager,
            Executor executor, CompletableFuture<BlockStateModelLoader.LoadedModels> loading) {
        return loading.thenApplyAsync(loaded -> {
            try {
                return new BlockStateModelLoader.LoadedModels(filled(ModAssets.of(manager), loaded.models()));
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                ModAssets.LOG.warn("mods' blocks are left as they are: {}", Failures.describe(e));
                return loaded;
            }
        }, executor);
    }

    /** Each state of a mod's block with no model drawn as another of its states is, or as its texture says. */
    private static Map<BlockState, BlockStateModel.UnbakedRoot> filled(ModAssets assets,
            Map<BlockState, BlockStateModel.UnbakedRoot> models) {
        Map<BlockState, BlockStateModel.UnbakedRoot> out = new IdentityHashMap<>(models);
        Map<String, Integer> counts = new TreeMap<>();

        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);

            if (!ModAssets.isMods(id) || block.defaultBlockState().getRenderShape() != RenderShape.MODEL) {
                continue;
            }

            BlockStateModel.UnbakedRoot instead = null;

            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                if (out.containsKey(state)) {
                    continue;
                }

                instead = instead == null ? instead(assets, block, id, models) : instead;

                if (instead == null) {
                    break;
                }

                out.put(state, instead);
                counts.merge(id.getNamespace(), 1, Integer::sum);
            }
        }

        if (!counts.isEmpty()) {
            ModAssets.LOG.info("block states with no model of their own, drawn as the nearest there is: {}", counts);
        }

        return out;
    }

    private static BlockStateModel.UnbakedRoot instead(ModAssets assets, Block block, Identifier id,
            Map<BlockState, BlockStateModel.UnbakedRoot> models) {
        BlockStateModel.UnbakedRoot usual = models.get(block.defaultBlockState());

        if (usual != null) {
            return usual;
        }

        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (models.containsKey(state)) {
                return models.get(state);
            }
        }

        Identifier model = model(assets, id);
        return model == null ? null : new BlockStateModel.SimpleCachedUnbakedRoot(
                new SingleVariant.Unbaked(new Variant(model)));
    }

    /** The model a block most likely means: the one called what it is, or one of its texture alone. */
    static Identifier model(ModAssets assets, Identifier block) {
        Identifier own = block.withPrefix("block/");

        if (assets.models.containsKey(own)) {
            return own;
        }

        Identifier cube = ModAssets.cube(block);
        return assets.cubes.containsKey(cube) ? cube : null;
    }
}
