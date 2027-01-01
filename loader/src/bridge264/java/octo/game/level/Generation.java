package octo.game.level;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Opens;

import java.util.Optional;

/** The making of worlds. */
@Opens("net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate.<init>")
public final class Generation {
    private Generation() {
    }

    /** The game leaves its stone to be filled in later; a mod looking for the ground is shown it. */
    @Converts
    public static NoiseColumn column(net.minecraft.world.level.levelgen.NoiseColumn column) {
        BlockState[] states = new BlockState[column.sizeY()];

        for (int i = 0; i < states.length; i++) {
            BlockState state = column.getBlockForIndex(i);
            states[i] = state == null ? Blocks.STONE.defaultBlockState() : state;
        }

        return new NoiseColumn(column.minBlockY(), states);
    }

    @Converts
    public static net.minecraft.world.level.levelgen.NoiseColumn column(NoiseColumn column) {
        var out = new net.minecraft.world.level.levelgen.NoiseColumn(column.minY(), column.height());

        for (int y = column.minY(); y < column.minY() + column.height(); y++) {
            BlockState state = column.getBlock(y);

            if (!state.getFluidState().isEmpty()) {
                out.setFluid(y, state);
            } else if (!state.isAir()) {
                out.setSolid(y);
            }
        }

        return out;
    }

    @Instead("net/minecraft/world/level/chunk/ChunkGenerator.getBaseHeight")
    public static int baseHeight(ChunkGenerator generator, int x, int z, Heightmap.Types type,
            LevelHeightAccessor height, RandomState random) {
        return generator.getFirstFreeHeight(x, z, type, height, random);
    }

    @Converts
    public static VerticalAnchor.Context anchors(WorldGenerationContext context) {
        return new VerticalAnchor.Context(context.getMinGenY(), context.getGenDepth(), context.seaLevel());
    }

    @Converts
    public static WorldGenerationContext anchors(VerticalAnchor.Context context) {
        return new WorldGenerationContext(context);
    }

    @Instead(value = "net/minecraft/world/level/levelgen/structure/StructureStart.INVALID_START",
            kind = Instead.Kind.READ)
    public static StructureStart noStart() {
        return null;
    }

    /** There being none is {@code null} now, where it was one that is not valid. */
    @Instead("net/minecraft/world/level/levelgen/structure/StructureStart.isValid")
    public static boolean isValid(StructureStart start) {
        return start != null && !start.getPieces().isEmpty();
    }

    @Instead("net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate.load")
    public static void load(StructureTemplate template, HolderGetter<Block> blocks, CompoundTag tag) {
        Hidden.call(StructureTemplate.class, "loadFrom", template, blocks, tag);
    }

    @Instead("net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager.getOrCreate")
    public static StructureTemplate template(StructureTemplateManager templates, Identifier id) {
        Optional<StructureTemplate> known = templates.get(id);

        if (known.isPresent()) {
            return known.get();
        }

        // One made is kept, so that what fills it in fills in the one everyone gets.
        StructureTemplate made = StructureTemplate.load(BuiltInRegistries.BLOCK, new CompoundTag());
        templates.store(id, made);
        return made;
    }

    @Instead("net/minecraft/world/level/levelgen/heightproviders/HeightProvider.sample")
    public static int sample(net.minecraft.world.level.levelgen.heightproviders.HeightProvider provider,
            RandomSource random, WorldGenerationContext context) {
        return provider.sample(random, context == null ? null : anchors(context));
    }
}
