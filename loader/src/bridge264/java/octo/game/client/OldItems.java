package octo.game.client;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import octo.game.Hidden;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import com.mojang.blaze3d.vertex.PoseStack;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Items as mods from before 26.x show them: drawn by a renderer of the mod's,
 * with a model it put in place of the one it read, or tinted by a function.
 *
 * <p>The game has each item say what it is drawn of in a file, and draws one
 * that needs code through a renderer named there. A mod's renderer is found
 * through its loader, and put in where the game has put its own together.
 */
public final class OldItems {
    private static final OctoLog LOG = OctoLog.of(OldItems.class);
    private static final Supplier<Vector3fc[]> WHOLE = () -> new Vector3fc[] { new Vector3f(0, 0, 0),
            new Vector3f(1, 1, 1) };

    /** Set while the game's own way of showing an item is asked for. */
    private static final ThreadLocal<Boolean> PLAIN = ThreadLocal.withInitial(() -> false);
    /** The models mods put in place of their items'. */
    private static final Map<Item, BlockStateModel> REPLACED = new ConcurrentHashMap<>();
    private static final Map<Item, Optional<BlockEntityWithoutLevelRenderer>> RENDERERS = new ConcurrentHashMap<>();
    private static final Set<Object> FAILED = ConcurrentHashMap.newKeySet();

    private OldItems() {
    }

    /** Runs something that shows items as the game does, whatever mods do in its place. */
    public static void octo$plainly(Runnable what) {
        plainly(what);
    }

    static void plainly(Runnable what) {
        boolean before = PLAIN.get();
        PLAIN.set(true);

        try {
            what.run();
        } finally {
            PLAIN.set(before);
        }
    }

    // ----------------------------------------------------------- models

    static void forget() {
        REPLACED.clear();
        RENDERERS.clear();
    }

    static void replace(Item item, BlockStateModel model) {
        REPLACED.put(item, model);
    }

    /** An item's model as a mod asks for it: what the mod made of it, or how the game shows it. */
    public static BlockStateModel model(ItemStack stack, Level level, LivingEntity holder, int seed) {
        BlockStateModel replaced = REPLACED.get(stack.getItem());
        return replaced != null ? replaced : new OldItemModel(stack, level, holder, seed);
    }

    static BlockStateModel model(Item item) {
        BlockStateModel replaced = REPLACED.get(item);
        return replaced != null ? replaced : new OldItemModel(new ItemStack(item), null, null, 0);
    }

    // -------------------------------------------------- a mod's renderer

    private static Class<?>[] extensions;

    private static Class<?>[] extensions() {
        if (extensions == null) {
            extensions = java.util.stream.Stream.of("net.neoforged.neoforge.", "net.minecraftforge.")
                    .map(loader -> {
                        try {
                            Class<?> type = Class.forName(loader + "client.extensions.common.IClientItemExtensions");
                            type.getMethod("getCustomRenderer");
                            return type;
                        } catch (ReflectiveOperationException | LinkageError e) {
                            return null;
                        }
                    }).filter(java.util.Objects::nonNull).toArray(Class<?>[]::new);
        }

        return extensions;
    }

    /** What a mod draws this item with itself, or {@code null}. */
    public static BlockEntityWithoutLevelRenderer renderer(Item item) {
        return RENDERERS.computeIfAbsent(item, key -> {
            for (Class<?> type : extensions()) {
                try {
                    Method of = type.getMethod("of", Item.class);
                    Object theirs = of.invoke(null, key);

                    if (theirs != null && theirs != type.getField("DEFAULT").get(null)
                            && type.getMethod("getCustomRenderer").invoke(theirs)
                                    instanceof BlockEntityWithoutLevelRenderer renderer
                            && renderer != ItemRenderer.octo$instance().getBlockEntityRenderer()) {
                        return Optional.of(renderer);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    Throwable cause = Failures.unwrap(e);
                    Failures.rethrowIfFatal(cause);
                    LOG.warn("what draws {} could not be asked for: {}", BuiltInRegistries.ITEM.getKey(key),
                            Failures.describe(cause));
                    OctoLog.detail(cause);
                }
            }

            return Optional.empty();
        }).orElse(null);
    }

    /** Draws an item with a mod's renderer, as part of what is drawn now. */
    private record ByItem(BlockEntityWithoutLevelRenderer renderer, ItemDisplayContext context)
            implements SpecialModelRenderer<ItemStack> {
        @Override
        public void submit(ItemStack stack, PoseStack pose, SubmitNodeCollector nodes, int light, int overlay,
                boolean foil, int outline) {
            if (stack == null || FAILED.contains(stack.getItem())) {
                return;
            }

            Recorded.drawing(null, nodes, buffers -> {
                int depth = studios.milkdromeda.octo.bridge.client.LegacyRenderers.depth(pose);

                try {
                    renderer.renderByItem(stack, context, pose, buffers, light, overlay);
                } catch (RuntimeException | LinkageError e) {
                    Failures.rethrowIfFatal(e);

                    if (FAILED.add(stack.getItem())) {
                        LOG.warn("{} could not draw {}: {}", renderer.getClass().getName(), stack, Failures.describe(e));
                        OctoLog.detail(e);
                    }
                } finally {
                    studios.milkdromeda.octo.bridge.client.LegacyRenderers.balance(pose, depth);
                }

                return null;
            });
        }

        @Override
        public void getExtents(Consumer<Vector3fc> output) {
            for (Vector3fc corner : WHOLE.get()) {
                output.accept(corner);
            }
        }

        @Override
        public ItemStack extractArgument(ItemStack stack) {
            return stack.copy();
        }
    }

    /** Once the game has put together what it shows of an item. */
    @Asks(value = "net/minecraft/client/renderer/item/ItemModelResolver.appendItemLayers("
            + "Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/entity/ItemOwner;I)V", after = true)
    public static void shown(ItemModelResolver resolver, ItemStackRenderState state, ItemStack stack,
            ItemDisplayContext context, Level level, ItemOwner owner, int seed) {
        if (PLAIN.get()) {
            return;
        }

        Item item = stack.getItem();
        BlockEntityWithoutLevelRenderer renderer = renderer(item);
        int count = Hidden.<Integer>read(ItemStackRenderState.class, "activeLayerCount", state);
        BlockStateModel replaced = REPLACED.get(item);

        if (renderer != null && (replaced == null || OldModelCalls.isCustomRenderer(replaced))) {
            ItemStackRenderState.LayerRenderState[] layers = Hidden.read(ItemStackRenderState.class, "layers", state);
            ItemTransform transform = count == 0 ? ItemTransform.NO_TRANSFORM
                    : Hidden.read(ItemStackRenderState.LayerRenderState.class, "itemTransform", layers[0]);
            boolean lit = count > 0 && state.usesBlockLight();

            for (int i = 0; i < count; i++) {
                layers[i].clear();
            }

            Hidden.write(ItemStackRenderState.class, "activeLayerCount", state, 0);
            ItemStackRenderState.LayerRenderState layer = state.newLayer();
            ByItem by = new ByItem(renderer, context);
            layer.setItemTransform(transform);
            layer.setUsesBlockLight(lit);
            layer.setExtents(WHOLE);
            layer.setupSpecialModel(by, by.extractArgument(stack));
            layer.setFoilType(stack.hasFoil() ? ItemStackRenderState.FoilType.STANDARD
                    : ItemStackRenderState.FoilType.NONE);
            // What it looks like is the mod's to say, and may be something else the next moment.
            state.setAnimated();
            state.appendModelIdentityElement(by);
            return;
        }

        if (replaced != null && count > 0) {
            ItemStackRenderState.LayerRenderState[] layers = Hidden.read(ItemStackRenderState.class, "layers", state);
            java.util.List<net.minecraft.client.resources.model.geometry.BakedQuad> quads = new java.util.ArrayList<>();

            for (BlockStateModel pass : OldModelCalls.getRenderPasses(replaced, stack, false)) {
                for (net.minecraft.core.Direction side : OldModelCalls.SIDES) {
                    OldModelCalls.getQuads(pass, null, side, net.minecraft.util.RandomSource.create(42L)).stream()
                            .map(OldModelCalls::settled).forEach(quads::add);
                }
            }

            layers[0].setQuads(ItemQuads.split(quads));

            for (int i = 1; i < count; i++) {
                layers[i].clear();
            }

            Hidden.write(ItemStackRenderState.class, "activeLayerCount", state, 1);
            state.appendModelIdentityElement(replaced);
        }

        if (OldColors.tints(stack)) {
            ItemStackRenderState.LayerRenderState[] layers = Hidden.read(ItemStackRenderState.class, "layers", state);
            count = Hidden.<Integer>read(ItemStackRenderState.class, "activeLayerCount", state);

            for (int i = 0; i < count; i++) {
                IntList tints = layers[i].tintLayers();

                for (int tint = 0; tint < OldColors.TINTS; tint++) {
                    int color = OldColors.of(stack, tint);

                    if (tint < tints.size()) {
                        tints.set(tint, color);
                    } else {
                        tints.add(color);
                    }

                    state.appendModelIdentityElement(color);
                }
            }
        }
    }

    // ------------------------------------------------- the one in a hand

    @Instead("net/minecraft/client/renderer/entity/EntityRenderDispatcher.getItemInHandRenderer")
    public static net.minecraft.client.renderer.ItemInHandRenderer inHand(
            net.minecraft.client.renderer.entity.EntityRenderDispatcher dispatcher) {
        return net.minecraft.client.renderer.ItemInHandRenderer.octo$instance();
    }

    @Instead("net/minecraft/client/renderer/entity/EntityRendererProvider$Context.getItemInHandRenderer")
    public static net.minecraft.client.renderer.ItemInHandRenderer inHand(
            net.minecraft.client.renderer.entity.EntityRendererProvider.Context context) {
        return net.minecraft.client.renderer.ItemInHandRenderer.octo$instance();
    }

    @Instead("net/minecraft/client/renderer/GameRenderer.itemInHandRenderer")
    public static net.minecraft.client.renderer.ItemInHandRenderer inHand(
            net.minecraft.client.renderer.GameRenderer renderer) {
        return net.minecraft.client.renderer.ItemInHandRenderer.octo$instance();
    }
}
