package octo.game.client.assets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.color.item.Constant;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ClientItemInfoLoader;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import octo.game.item.Items;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Every item a mod has, with a look. What an item looked like while it was
 * used, worn out or named was in its model's {@code overrides}, which the
 * game reads no more; it is asked of the same {@link ItemProperties} here.
 */
public final class AnyItem {
    private static final Map<ModAssets, Map<Identifier, Identifier>> PICTURES = new java.util.WeakHashMap<>();

    private AnyItem() {
    }

    @Asks(value = "net/minecraft/client/resources/model/ClientItemInfoLoader.scheduleLoad("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/concurrent/Executor;)"
            + "Ljava/util/concurrent/CompletableFuture;", after = true)
    public static CompletableFuture<ClientItemInfoLoader.LoadedClientInfos> items(ResourceManager manager,
            Executor executor, CompletableFuture<ClientItemInfoLoader.LoadedClientInfos> loading) {
        return loading.thenApplyAsync(loaded -> {
            try {
                return new ClientItemInfoLoader.LoadedClientInfos(whole(manager, loaded.contents()));
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                ModAssets.LOG.warn("mods' items are left as they are: {}", Failures.describe(e));
                return loaded;
            }
        }, executor);
    }

    private static Map<Identifier, ClientItem> whole(ResourceManager manager, Map<Identifier, ClientItem> items) {
        ModAssets assets = ModAssets.of(manager);
        Map<Identifier, ClientItem> out = new HashMap<>(items);
        Map<String, Integer> made = new TreeMap<>();

        for (Item item : BuiltInRegistries.ITEM) {
            Identifier id = BuiltInRegistries.ITEM.getKey(item);

            if (!ModAssets.isMods(id)) {
                continue;
            }

            ClientItem known = items.get(id);

            if (known == null) {
                Identifier model = model(manager, assets, item, id);

                if (model != null) {
                    out.put(id, new ClientItem(plain(model, List.of()), ClientItem.Properties.DEFAULT));
                    made.merge(id.getNamespace(), 1, Integer::sum);
                }
            } else if (known.model() instanceof CuboidItemModelWrapper.Unbaked usual) {
                ItemModel.Unbaked now = asThen(manager, assets, item, usual);

                if (now != usual) {
                    out.put(id, new ClientItem(now, known.properties(), known.registrySwapper()));
                }
            }
        }

        if (!made.isEmpty()) {
            ModAssets.LOG.info("items with no model of their own, drawn as the nearest there is: {}", made);
        }

        return out;
    }

    private static CuboidItemModelWrapper.Unbaked plain(Identifier model, List<ItemTintSource> tints) {
        return new CuboidItemModelWrapper.Unbaked(model, Optional.empty(), tints);
    }

    /** What an item without a word on its look is drawn as: its block, or its picture. */
    private static Identifier model(ResourceManager manager, ModAssets assets, Item item, Identifier id) {
        Identifier picture = id.withPrefix("octo/flat/");

        if (pictures(assets).containsKey(picture)) {
            return picture;
        }

        if (!(item instanceof BlockItem block)) {
            return null;
        }

        Identifier of = BuiltInRegistries.BLOCK.getKey(block.getBlock());
        Identifier model = AnyModel.model(assets, of);
        return model != null ? model : manager.getResource(of.withPath(path -> "blockstates/" + path + ".json"))
                .map(ModAssets::json).map(AnyItem::firstModel).orElse(null);
    }

    private static Identifier firstModel(JsonElement json) {
        if (json instanceof JsonObject object) {
            if (object.get("model") instanceof JsonElement model && model.isJsonPrimitive()) {
                return Identifier.tryParse(model.getAsString());
            }

            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                Identifier model = firstModel(entry.getValue());

                if (model != null) {
                    return model;
                }
            }
        } else if (json instanceof JsonArray array) {
            for (JsonElement value : array) {
                Identifier model = firstModel(value);

                if (model != null) {
                    return model;
                }
            }
        }

        return null;
    }

    /** Items with a picture called what they are, and no model: the model to make, and the picture. */
    static Map<Identifier, Identifier> pictures(ModAssets assets) {
        synchronized (PICTURES) {
            return PICTURES.computeIfAbsent(assets, key -> {
                Map<Identifier, Identifier> out = new HashMap<>();
                ResourceManager manager = key.manager();

                for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
                    if (manager != null && ModAssets.isMods(id) && !key.models.containsKey(id.withPrefix("item/"))
                            && !ModAssets.has(manager, "items/", id, ".json")
                            && ModAssets.has(manager, "textures/item/", id, ".png")) {
                        out.put(id.withPrefix("octo/flat/"), id.withPrefix("item/"));
                    }
                }

                return out;
            });
        }
    }

    // ------------------------------------------------------------- overrides

    private static ItemModel.Unbaked asThen(ResourceManager manager, ModAssets assets, Item item,
            CuboidItemModelWrapper.Unbaked usual) {
        ModAssets.File file = assets.models.get(usual.model());

        if (file == null) {
            return usual;
        }

        CuboidItemModelWrapper.Unbaked now = usual;

        if (usual.tints().isEmpty() && item instanceof SpawnEggItem && AnyModel.EGG.equals(file.parent())) {
            int[] colors = Items.eggColors(item);
            now = new CuboidItemModelWrapper.Unbaked(usual.model(), usual.transformation(),
                    List.of(new Constant(colors[0]), new Constant(colors[1])));
        }

        if (!file.perspectives().isEmpty()) {
            Map<ItemDisplayContext, CuboidItemModelWrapper.Unbaked> ways = new java.util.EnumMap<>(
                    ItemDisplayContext.class);

            for (ItemDisplayContext context : ItemDisplayContext.values()) {
                if (file.perspectives().containsKey(context.getSerializedName())) {
                    ways.put(context, plain(ModAssets.held(usual.model(), context.getSerializedName()), now.tints()));
                }
            }

            return new Held(ways, now);
        }

        if (!file.overrides()) {
            return now;
        }

        JsonObject json = manager.getResource(usual.model().withPath(path -> "models/" + path + ".json"))
                .map(ModAssets::json).orElse(null);

        if (json == null || !(json.get("overrides") instanceof JsonArray overrides)) {
            return now;
        }

        List<Choice> choices = new ArrayList<>();

        for (JsonElement element : overrides) {
            if (element instanceof JsonObject override && override.get("predicate") instanceof JsonObject predicate
                    && override.get("model") instanceof JsonElement model && model.isJsonPrimitive()) {
                Identifier id = Identifier.tryParse(model.getAsString());
                Map<Identifier, Float> least = new LinkedHashMap<>();
                predicate.entrySet().forEach(entry -> least.put(Identifier.parse(entry.getKey()),
                        entry.getValue().getAsFloat()));

                if (id != null) {
                    // The last that holds was the one.
                    choices.addFirst(new Choice(least, plain(id, now.tints())));
                }
            }
        }

        ModAssets.LOG.debug("{} is drawn by {} override(s)", usual.model(), choices.size());
        return choices.isEmpty() ? now : new Overridden(item, choices, now);
    }

    /** One with a model for some of the ways it is held. */
    private record Held(Map<ItemDisplayContext, CuboidItemModelWrapper.Unbaked> ways,
            CuboidItemModelWrapper.Unbaked otherwise) implements ItemModel.Unbaked {
        @Override
        public MapCodec<? extends ItemModel.Unbaked> type() {
            return CuboidItemModelWrapper.Unbaked.MAP_CODEC;
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            otherwise.resolveDependencies(resolver);
            ways.values().forEach(way -> way.resolveDependencies(resolver));
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
            Map<ItemDisplayContext, ItemModel> baked = new java.util.EnumMap<>(ItemDisplayContext.class);
            ways.forEach((way, model) -> baked.put(way, model.bake(context, transformation)));
            ItemModel usual = otherwise.bake(context, transformation);
            return (output, stack, resolver, way, level, owner, seed) -> baked.getOrDefault(way, usual)
                    .update(output, stack, resolver, way, level, owner, seed);
        }
    }

    private record Choice(Map<Identifier, Float> least, CuboidItemModelWrapper.Unbaked model) {
    }

    private record Chosen(Map<Identifier, Float> least, ItemModel model) {
    }

    private record Overridden(Item item, List<Choice> choices, CuboidItemModelWrapper.Unbaked otherwise)
            implements ItemModel.Unbaked {
        @Override
        public MapCodec<? extends ItemModel.Unbaked> type() {
            return CuboidItemModelWrapper.Unbaked.MAP_CODEC;
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            otherwise.resolveDependencies(resolver);
            choices.forEach(choice -> choice.model().resolveDependencies(resolver));
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
            List<Chosen> baked = new ArrayList<>();

            for (Choice choice : choices) {
                try {
                    baked.add(new Chosen(choice.least(), choice.model().bake(context, transformation)));
                } catch (RuntimeException e) {
                    ModAssets.LOG.warn("{} cannot be drawn: {}", choice.model().model(), Failures.describe(e));
                }
            }

            return new Then(item, List.copyOf(baked), otherwise.bake(context, transformation));
        }
    }

    /** Drawn as the first of its overrides that holds says, or else as it is. */
    private record Then(Item item, List<Chosen> choices, ItemModel otherwise) implements ItemModel {
        @Override
        public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
                ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            LivingEntity holder = owner == null ? null : owner.asLivingEntity();
            Map<Identifier, Float> known = new HashMap<>();
            ItemModel model = otherwise;

            for (Chosen choice : choices) {
                if (choice.least().entrySet().stream().allMatch(asked -> known.computeIfAbsent(asked.getKey(),
                        id -> ItemProperties.octo$value(item, id, stack, level, holder, seed)) >= asked.getValue())) {
                    model = choice.model();
                    break;
                }
            }

            model.update(output, stack, resolver, context, level, owner, seed);
        }
    }
}
