package octo.game.client;

import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import octo.game.Hidden;
import studios.milkdromeda.octo.bridge.client.ExtraModels;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The models of block states and items, for mods to put their own in the place
 * of: under {@code id#property=value,…} and {@code id#inventory}, as until 26.x.
 */
public final class OldVariants implements ExtraModels.Variants {
    private static final String INVENTORY = "inventory";

    private final ModelManager models;
    /** Each block's states by the variant that names them, made as a block is asked for. */
    private final Map<String, Map<String, BlockState>> states = new HashMap<>();
    private Map<BlockState, BlockStateModel> byState;
    private int replaced;

    public OldVariants(Object models) {
        this.models = (ModelManager) models;
        OldItems.forget();
    }

    private static Item item(String id) {
        Identifier name = Identifier.tryParse(id);
        Item item = name == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(name);
        return item == Items.AIR ? null : item;
    }

    private BlockState state(String id, String variant) {
        return states.computeIfAbsent(id, key -> {
            Identifier name = Identifier.tryParse(key);
            Block block = name == null || !BuiltInRegistries.BLOCK.containsKey(name) ? null
                    : BuiltInRegistries.BLOCK.getValue(name);
            return block == null ? Map.of() : block.getStateDefinition().getPossibleStates().stream()
                    .collect(Collectors.toMap(OldVariants::variant, state -> state, (one, other) -> one));
        }).get(variant);
    }

    /** What names a block's state among the others. */
    static String variant(BlockState state) {
        return state.getProperties().stream().sorted(Comparator.comparing(Property::getName))
                .map(property -> property.getName() + "=" + named(state, property)).collect(Collectors.joining(","));
    }

    private static <T extends Comparable<T>> String named(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    @Override
    public Object get(String id, String variant) {
        if (variant.equals(INVENTORY)) {
            Item item = item(id);
            return item == null ? null : OldItems.model(item);
        }

        BlockState state = state(id, variant);
        return state == null ? null : OldModelCalls.theirs(models.getBlockStateModelSet().get(state));
    }

    @Override
    public boolean put(String id, String variant, Object model) {
        if (!(model instanceof BlockStateModel theirs)) {
            return false;
        }

        if (variant.equals(INVENTORY)) {
            Item item = item(id);

            if (item != null && !(theirs instanceof OldItemModel)) {
                OldItems.replace(item, theirs);
                replaced++;
            }

            return item != null;
        }

        BlockState state = state(id, variant);

        if (state == null) {
            return false;
        }

        if (byState == null) {
            BlockStateModelSet set = models.getBlockStateModelSet();
            byState = new HashMap<>(Hidden.<Map<BlockState, BlockStateModel>>read(BlockStateModelSet.class,
                    "modelByState", set));
            Hidden.write(BlockStateModelSet.class, "modelByState", set, byState);
        }

        BlockStateModel now = byState.getOrDefault(state, models.getBlockStateModelSet().missingModel());

        if (OldModelCalls.own(theirs).isModel()) {
            BlockStateModel game = now instanceof OldBlockModel old ? old.game() : now;
            byState.put(state, new OldBlockModel(theirs, state, game));
            replaced++;
        } else if (theirs != now) {
            byState.put(state, theirs);
            replaced++;
        }

        return true;
    }

    @Override
    public int replaced() {
        return replaced;
    }

    // ------------------------------------------------------------ names

    @Instead(value = "net/minecraft/client/renderer/block/BlockModelShaper.stateToModelLocation",
            descriptor = "(Lnet/minecraft/resources/Identifier;Lnet/minecraft/world/level/block/state/BlockState;)"
                    + "Lnet/minecraft/client/resources/model/ModelResourceLocation;")
    public static Object location(Identifier block, BlockState state) {
        try {
            return Class.forName("net.minecraft.client.resources.model.ModelResourceLocation")
                    .getConstructor(Identifier.class, String.class).newInstance(block, variant(state));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Instead(value = "net/minecraft/client/renderer/block/BlockModelShaper.stateToModelLocation",
            descriptor = "(Lnet/minecraft/world/level/block/state/BlockState;)"
                    + "Lnet/minecraft/client/resources/model/ModelResourceLocation;")
    public static Object location(BlockState state) {
        return location(BuiltInRegistries.BLOCK.getKey(state.getBlock()), state);
    }

    @Instead("net/minecraft/client/renderer/block/BlockModelShaper.statePropertiesToString")
    public static String properties(Map<Property<?>, Comparable<?>> values) {
        return values.entrySet().stream().sorted(Comparator.comparing(entry -> entry.getKey().getName()))
                .map(entry -> entry.getKey().getName() + "=" + name(entry.getKey(), entry.getValue()))
                .collect(Collectors.joining(","));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String name(Property<T> property, Comparable<?> value) {
        return property.getName((T) value);
    }
}
