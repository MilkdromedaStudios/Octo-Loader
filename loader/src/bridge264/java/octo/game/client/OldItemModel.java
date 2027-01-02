package octo.game.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import octo.game.Hidden;

import java.util.ArrayList;
import java.util.List;

/**
 * An item's model as mods asked for it until 26.x: one thing with quads and
 * places to show them at. The game puts together what is shown of an item
 * each time it shows it, and that is what is read here.
 */
public final class OldItemModel implements BlockStateModel {
    final ItemStack stack;
    final Level level;
    final LivingEntity holder;
    final int seed;

    private List<BakedQuad> quads;
    private Material.Baked particle;
    private boolean solid;

    OldItemModel(ItemStack stack, Level level, LivingEntity holder, int seed) {
        this.stack = stack;
        this.level = level;
        this.holder = holder;
        this.seed = seed;
    }

    /** Whose hand it is in, or {@code null}. */
    public LivingEntity octo$holder() {
        return holder;
    }

    /** What the game itself would show, whatever a mod draws in its place. */
    private ItemStackRenderState shown(ItemDisplayContext context) {
        ItemStackRenderState state = new ItemStackRenderState();
        OldItems.plainly(() -> Minecraft.getInstance().getItemModelResolver()
                .updateForTopItem(state, stack, context, level, holder, seed));
        return state;
    }

    private void read() {
        if (quads != null) {
            return;
        }

        ItemStackRenderState state = shown(ItemDisplayContext.NONE);
        ItemStackRenderState.LayerRenderState[] layers = Hidden.read(ItemStackRenderState.class, "layers", state);
        int count = Hidden.<Integer>read(ItemStackRenderState.class, "activeLayerCount", state);
        List<BakedQuad> all = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            ItemQuads of = Hidden.read(ItemStackRenderState.LayerRenderState.class, "quads", layers[i]);
            all.addAll(of.all());
        }

        solid = count > 0 && state.usesBlockLight();
        particle = count == 0 ? null
                : Hidden.read(ItemStackRenderState.LayerRenderState.class, "particleMaterial", layers[0]);
        quads = all;
    }

    /** Whether it is shown as a block is rather than flat. */
    boolean solid() {
        read();
        return solid;
    }

    private ItemTransform transform(ItemDisplayContext context) {
        ItemStackRenderState state = shown(context);

        if (state.isEmpty()) {
            return ItemTransform.NO_TRANSFORM;
        }

        ItemStackRenderState.LayerRenderState[] layers = Hidden.read(ItemStackRenderState.class, "layers", state);
        return Hidden.read(ItemStackRenderState.LayerRenderState.class, "itemTransform", layers[0]);
    }

    ItemTransforms transforms() {
        return new ItemTransforms(transform(ItemDisplayContext.THIRD_PERSON_LEFT_HAND),
                transform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND),
                transform(ItemDisplayContext.FIRST_PERSON_LEFT_HAND),
                transform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND), transform(ItemDisplayContext.HEAD),
                transform(ItemDisplayContext.GUI), transform(ItemDisplayContext.GROUND),
                transform(ItemDisplayContext.FIXED), transform(ItemDisplayContext.ON_SHELF));
    }

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
        read();
        QuadCollection.Builder all = new QuadCollection.Builder();
        quads.forEach(all::addUnculledFace);
        out.add(new SimpleModelWrapper(all.build(), true, particleMaterial()));
    }

    @Override
    public Material.Baked particleMaterial() {
        read();
        return particle != null ? particle
                : Minecraft.getInstance().getModelManager().getBlockStateModelSet().missingModel().particleMaterial();
    }

    @Override
    public int materialFlags() {
        read();
        int flags = 0;

        for (BakedQuad quad : quads) {
            flags |= quad.materialInfo().flags();
        }

        return flags;
    }
}
