package octo.game.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import studios.milkdromeda.octo.bridge.client.Drawing;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A block's model made by a mod from before 26.x, as the game draws one now.
 *
 * <p>Such a model answers quads for a state, a side and a render type, and is
 * told beforehand where the block is: a copycat shows the block it copies, a
 * casing connects its texture to the next. The game collects a model's parts
 * and says nothing of the place, so the place is kept from what it does just
 * before.
 */
public final class OldBlockModel implements BlockStateModel, Drawing.Wrapped {
    private static final OctoLog LOG = OctoLog.of(OldBlockModel.class);
    private static final String BLOCKS = "net/minecraft/client/renderer/block/ModelBlockRenderer.tesselateBlock("
            + "Lnet/minecraft/client/renderer/block/BlockQuadOutput;FFFLnet/minecraft/client/renderer/block/"
            + "BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J)V";

    private static final class Place {
        BlockAndTintGetter level;
        BlockPos pos;
        long seed;
    }

    private static final ThreadLocal<Place> PLACE = ThreadLocal.withInitial(Place::new);
    private static final Set<Object> FAILED = ConcurrentHashMap.newKeySet();

    private final BlockStateModel model;
    private final BlockState state;
    private final BlockStateModel game;

    OldBlockModel(BlockStateModel model, BlockState state, BlockStateModel game) {
        this.model = model;
        this.state = state;
        this.game = game;
    }

    /** The mod's. */
    BlockStateModel model() {
        return model;
    }

    /** The game's, which it took the place of. */
    BlockStateModel game() {
        return game;
    }

    @Override
    public Object theirs() {
        return model;
    }

    @Asks(BLOCKS)
    public static Object drawing(ModelBlockRenderer renderer,
            net.minecraft.client.renderer.block.BlockQuadOutput output, float x, float y, float z,
            BlockAndTintGetter level, BlockPos pos, BlockState state, BlockStateModel model, long seed) {
        if (model instanceof OldBlockModel) {
            Place place = PLACE.get();
            place.level = level;
            place.pos = pos;
            place.seed = seed;
        }

        return null;
    }

    @Asks(value = BLOCKS, after = true)
    public static void drawn(ModelBlockRenderer renderer, net.minecraft.client.renderer.block.BlockQuadOutput output,
            float x, float y, float z, BlockAndTintGetter level, BlockPos pos, BlockState state, BlockStateModel model,
            long seed) {
        if (model instanceof OldBlockModel) {
            Place place = PLACE.get();
            place.level = null;
            place.pos = null;
        }
    }

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
        Place place = PLACE.get();

        try {
            out.add(part(random, place));
        } catch (RuntimeException | LinkageError e) {
            Failures.rethrowIfFatal(e);

            if (FAILED.add(model.getClass())) {
                LOG.warn("the model {} of {} could not be drawn, so the game's is: {}", model.getClass().getName(),
                        state, Failures.describe(e));
                OctoLog.detail(e);
            }

            game.collectParts(random, out);
        }
    }

    private BlockStateModelPart part(RandomSource random, Place place) {
        BlockAndTintGetter level = place.level;
        BlockPos pos = place.pos;
        long seed = level == null ? 42L : place.seed;
        OldModelCalls.Own own = OldModelCalls.own(model);
        Object data = null;

        if (own.data() != null) {
            data = OldModelCalls.emptyFor(own.data(), 3);

            if (level != null) {
                data = OldModelCalls.getModelData(model, level, pos, state, dataAt(level, pos, data));
            }
        }

        QuadCollection.Builder quads = new QuadCollection.Builder();
        Iterable<RenderType> types = own.types() == null && own.longQuads() == null ? null
                : OldModelCalls.getRenderTypes(model, state, random, data);
        List<RenderType> all = new ArrayList<>();

        if (types != null) {
            types.forEach(all::add);
        }

        if (own.longQuads() == null || types == null) {
            all.clear();
            all.add(null);
        }

        for (RenderType type : all) {
            for (Direction side : OldModelCalls.SIDES) {
                random.setSeed(seed);

                for (BakedQuad quad : OldModelCalls.getQuads(model, state, side, random, data, type)) {
                    BakedQuad settled = OldModelCalls.settled(quad);

                    if (side == null) {
                        quads.addUnculledFace(settled);
                    } else {
                        quads.addCulledFace(side, settled);
                    }
                }
            }
        }

        return new SimpleModelWrapper(quads.build(), OldModelCalls.useAmbientOcclusion(model), particleMaterial());
    }

    private static final Map<Class<?>, Optional<Method>> DATA = new ConcurrentHashMap<>();

    /** What the block entity there has to say to the model. */
    private static Object dataAt(BlockAndTintGetter level, BlockPos pos, Object empty) {
        BlockEntity entity = level.getBlockEntity(pos);

        if (entity == null || empty == null) {
            return empty;
        }

        Optional<Method> method = DATA.computeIfAbsent(entity.getClass(), type -> {
            for (Method candidate : type.getMethods()) {
                if (candidate.getName().equals("getModelData") && candidate.getParameterCount() == 0
                        && candidate.getReturnType().isInstance(empty)) {
                    candidate.setAccessible(true);
                    return Optional.of(candidate);
                }
            }

            return Optional.empty();
        });

        if (method.isEmpty()) {
            return empty;
        }

        try {
            Object data = method.get().invoke(entity);
            return data == null ? empty : data;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Failures.rethrowIfFatal(Failures.unwrap(e));

            if (FAILED.add(entity.getClass())) {
                LOG.warn("{} could not say how it looks: {}", entity.getClass().getName(),
                        Failures.describe(Failures.unwrap(e)));
            }

            return empty;
        }
    }

    @Override
    public Material.Baked particleMaterial() {
        return game.particleMaterial();
    }

    @Override
    public int materialFlags() {
        return game.materialFlags();
    }
}
