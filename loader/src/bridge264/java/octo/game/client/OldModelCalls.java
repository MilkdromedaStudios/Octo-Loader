package octo.game.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.blaze3d.vertex.PoseStack;
import studios.milkdromeda.octo.bridge.client.LegacyQuads;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A baked model as it was asked until 26.x: its quads side by side and render
 * type by render type, with what the block at a place has to say about it.
 *
 * <p>A model of a mod's answers for itself, whatever it is asked through. The
 * game's own is a list of parts whose quads each say what they are drawn with.
 */
public final class OldModelCalls {
    private static final OctoLog LOG = OctoLog.of(OldModelCalls.class);
    private static final String MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel.";

    /** What the game's own sides are, and the quads on none of them. */
    static final Direction[] SIDES = { Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST,
            Direction.EAST, null };

    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private OldModelCalls() {
    }

    // ------------------------------------------------------- a mod's own

    /** What a model's class answers itself, {@code null} for what it does not. */
    record Own(Method quads, Method longQuads, Method data, Method types, Method itemTypes, Method passes,
            Method icon, Method iconFor, Method occlusion, Method gui3d, Method blockLight, Method custom,
            Method transforms, Method transform) {
        /** Whether it is a model as mods made them. */
        boolean isModel() {
            return quads != null || longQuads != null;
        }
    }

    private static final Map<Class<?>, Own> OWN = new ConcurrentHashMap<>();

    static Own own(Object model) {
        return OWN.computeIfAbsent(model.getClass(), type -> new Own(find(type, "getQuads", 3),
                find(type, "getQuads", 5), find(type, "getModelData", 4), find(type, "getRenderTypes", 3),
                find(type, "getRenderTypes", 2), find(type, "getRenderPasses", 2), find(type, "getParticleIcon", 0),
                find(type, "getParticleIcon", 1), find(type, "useAmbientOcclusion", 0), find(type, "isGui3d", 0),
                find(type, "usesBlockLight", 0), find(type, "isCustomRenderer", 0), find(type, "getTransforms", 0),
                find(type, "applyTransform", 3)));
    }

    private static Method find(Class<?> type, String name, int parameters) {
        Method found = null;

        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameters
                    && !Modifier.isAbstract(method.getModifiers()) && !Modifier.isStatic(method.getModifiers())
                    && (found == null || found.isBridge())) {
                found = method;
            }
        }

        if (found != null) {
            found.setAccessible(true);
        }

        return found;
    }

    @SuppressWarnings("unchecked")
    private static <T> T ask(Method method, Object model, T otherwise, Object... arguments) {
        try {
            T answer = (T) method.invoke(model, arguments);
            return answer == null ? otherwise : answer;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Throwable cause = Failures.unwrap(e);
            Failures.rethrowIfFatal(cause);

            if (FAILED.add(model.getClass().getName() + "." + method.getName())) {
                LOG.warn("{} could not answer {}: {}", model.getClass().getName(), method.getName(),
                        Failures.describe(cause));
                OctoLog.detail(cause);
            }

            return otherwise;
        }
    }

    /** What a mod is given for a model of the game's: its own, when one of its own is in there. */
    static BlockStateModel theirs(BlockStateModel model) {
        return model instanceof OldBlockModel old ? old.model() : model;
    }

    // ------------------------------------------------------------ quads

    @Instead(MODEL + "getQuads")
    public static List<BakedQuad> getQuads(BlockStateModel model, BlockState state, Direction side,
            RandomSource random) {
        return getQuads(model, state, side, random, null, null);
    }

    @Instead(MODEL + "getQuads")
    public static List<BakedQuad> getQuads(BlockStateModel model, BlockState state, Direction side,
            RandomSource random, Object data, RenderType type) {
        if (model == null) {
            return new ArrayList<>();
        }

        BlockStateModel asked = theirs(model);
        Own own = own(asked);

        if (own.longQuads() != null) {
            return ask(own.longQuads(), asked, List.of(), state, side, random,
                    data == null ? emptyFor(own.longQuads(), 3) : data, type);
        }

        if (own.quads() != null) {
            return ask(own.quads(), asked, List.of(), state, side, random);
        }

        List<BlockStateModelPart> parts = new ArrayList<>();
        asked.collectParts(random == null ? RandomSource.create(42L) : random, parts);
        ChunkSectionLayer layer = layerOf(type);
        List<BakedQuad> out = new ArrayList<>();

        for (BlockStateModelPart part : parts) {
            for (BakedQuad quad : part.getQuads(side)) {
                if (layer == null || quad.materialInfo().layer() == layer) {
                    out.add(quad);
                }
            }
        }

        return out;
    }

    /** The layer one of the three render types mods know blocks by is, and {@code null} for any other. */
    static ChunkSectionLayer layerOf(RenderType type) {
        return type == null ? null : type == RenderTypes.solidMovingBlock() ? ChunkSectionLayer.SOLID
                : type == RenderTypes.cutoutMovingBlock() ? ChunkSectionLayer.CUTOUT
                : type == RenderTypes.translucentMovingBlock() ? ChunkSectionLayer.TRANSLUCENT : null;
    }

    static RenderType typeOf(ChunkSectionLayer layer) {
        return switch (layer) {
            case SOLID -> RenderTypes.solidMovingBlock();
            case CUTOUT -> RenderTypes.cutoutMovingBlock();
            case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
        };
    }

    /** The quads as they are now: what a mod wrote into a quad's numbers after it was made is in them. */
    static BakedQuad settled(BakedQuad quad) {
        return (BakedQuad) LegacyQuads.settled(quad);
    }

    // ------------------------------------------------------------- data

    private static final Map<Class<?>, Object> EMPTY = new ConcurrentHashMap<>();
    private static final Object NONE = new Object();

    /** The empty model data of the loader a method was written against. */
    static Object emptyFor(Method method, int parameter) {
        Object empty = EMPTY.computeIfAbsent(method.getParameterTypes()[parameter], type -> {
            try {
                return type.getField("EMPTY").get(null);
            } catch (ReflectiveOperationException | LinkageError e) {
                return NONE;
            }
        });
        return empty == NONE ? null : empty;
    }

    @Instead(MODEL + "getModelData")
    public static Object getModelData(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state,
            Object data) {
        if (model == null) {
            return data;
        }

        BlockStateModel asked = theirs(model);
        Own own = own(asked);
        return own.data() == null ? data : ask(own.data(), asked, data, level, pos, state,
                data == null ? emptyFor(own.data(), 3) : data);
    }

    @Instead(MODEL + "getRenderTypes")
    public static Iterable<RenderType> getRenderTypes(BlockStateModel model, BlockState state, RandomSource random,
            Object data) {
        BlockStateModel asked = model == null ? null : theirs(model);
        Own own = asked == null ? null : own(asked);

        if (own != null && own.types() != null) {
            return ask(own.types(), asked, null, state, random, data == null ? emptyFor(own.types(), 2) : data);
        }

        Set<RenderType> types = new LinkedHashSet<>();

        if (own != null && own.isModel()) {
            types.add(RenderTypes.cutoutMovingBlock());
        } else if (own != null) {
            List<BlockStateModelPart> parts = new ArrayList<>();
            asked.collectParts(random == null ? RandomSource.create(42L) : random, parts);

            for (BlockStateModelPart part : parts) {
                for (Direction side : SIDES) {
                    part.getQuads(side).forEach(quad -> types.add(typeOf(quad.materialInfo().layer())));
                }
            }
        }

        return asSet(types, data != null && data.getClass().getName().startsWith("net.minecraftforge."));
    }

    /** As the set of render types the loader the mod was written for had. */
    private static Iterable<RenderType> asSet(Set<RenderType> types, boolean forge) {
        try {
            Class<?> set = Class.forName(forge ? "net.minecraftforge.client.ChunkRenderTypeSet"
                    : "net.neoforged.neoforge.client.ChunkRenderTypeSet");

            for (Method method : set.getMethods()) {
                if (method.getName().equals("of") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isArray()) {
                    Object array = java.lang.reflect.Array.newInstance(
                            method.getParameterTypes()[0].getComponentType(), types.size());
                    int at = 0;

                    for (RenderType type : types) {
                        java.lang.reflect.Array.set(array, at++, type);
                    }

                    @SuppressWarnings("unchecked")
                    Iterable<RenderType> made = (Iterable<RenderType>) method.invoke(null, array);
                    return made;
                }
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            if (FAILED.add("types")) {
                LOG.warn("the render types of a model could not be told: {}", Failures.describe(Failures.unwrap(e)));
            }
        }

        return null;
    }

    // --------------------------------------------------------- the rest

    @Instead(MODEL + "getRenderTypes")
    public static List<RenderType> getRenderTypes(BlockStateModel model, ItemStack stack, boolean fabulous) {
        Own own = own(model);
        return own.itemTypes() != null ? ask(own.itemTypes(), model, List.of(), stack, fabulous)
                : List.of(OldSheets.translucentCullBlockSheet());
    }

    @Instead(MODEL + "getRenderPasses")
    public static List<BlockStateModel> getRenderPasses(BlockStateModel model, ItemStack stack, boolean fabulous) {
        Own own = own(model);
        return own.passes() != null ? ask(own.passes(), model, List.of(model), stack, fabulous) : List.of(model);
    }

    @Instead(MODEL + "getParticleIcon")
    public static TextureAtlasSprite getParticleIcon(BlockStateModel model) {
        BlockStateModel asked = theirs(model);
        Own own = own(asked);
        return own.icon() != null ? ask(own.icon(), asked, null) : asked.particleMaterial().sprite();
    }

    @Instead(MODEL + "getParticleIcon")
    public static TextureAtlasSprite getParticleIcon(BlockStateModel model, Object data) {
        BlockStateModel asked = theirs(model);
        Own own = own(asked);
        return own.iconFor() != null ? ask(own.iconFor(), asked, null, data == null ? emptyFor(own.iconFor(), 0) : data)
                : getParticleIcon(asked);
    }

    @Instead(MODEL + "useAmbientOcclusion")
    public static boolean useAmbientOcclusion(BlockStateModel model) {
        BlockStateModel asked = theirs(model);
        Own own = own(asked);

        if (own.occlusion() != null) {
            return ask(own.occlusion(), asked, true);
        }

        List<BlockStateModelPart> parts = new ArrayList<>();
        asked.collectParts(RandomSource.create(42L), parts);
        return parts.isEmpty() || parts.getFirst().useAmbientOcclusion();
    }

    @Instead(MODEL + "isGui3d")
    public static boolean isGui3d(BlockStateModel model) {
        BlockStateModel asked = theirs(model);
        Own own = own(asked);
        return own.gui3d() != null ? ask(own.gui3d(), asked, true)
                : !(asked instanceof OldItemModel item) || item.solid();
    }

    @Instead(MODEL + "usesBlockLight")
    public static boolean usesBlockLight(BlockStateModel model) {
        BlockStateModel asked = theirs(model);
        Own own = own(asked);
        return own.blockLight() != null ? ask(own.blockLight(), asked, true)
                : !(asked instanceof OldItemModel item) || item.solid();
    }

    @Instead(MODEL + "isCustomRenderer")
    public static boolean isCustomRenderer(BlockStateModel model) {
        Own own = own(model);
        return own.custom() != null && ask(own.custom(), model, false);
    }

    @Instead(MODEL + "getTransforms")
    public static ItemTransforms getTransforms(BlockStateModel model) {
        Own own = own(model);
        return own.transforms() != null ? ask(own.transforms(), model, ItemTransforms.NO_TRANSFORMS)
                : model instanceof OldItemModel item ? item.transforms() : ItemTransforms.NO_TRANSFORMS;
    }

    /** Moves to where the model is shown, and answers the model to show there. */
    @Instead(MODEL + "applyTransform")
    public static BlockStateModel applyTransform(BlockStateModel model, ItemDisplayContext context, PoseStack pose,
            boolean left) {
        Own own = own(model);

        if (own.transform() != null) {
            return ask(own.transform(), model, model, context, pose, left);
        }

        getTransforms(model).getTransform(context).apply(left, pose.last());
        // The game's own also steps back half a block, which was the caller's to do.
        pose.translate(0.5F, 0.5F, 0.5F);
        return model;
    }
}
