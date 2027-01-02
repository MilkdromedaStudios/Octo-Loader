package octo.game.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.Identifier;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The two models all armour was drawn with: a tighter one for the leggings,
 * and a wider one for the rest. There are four by now, with only the parts a
 * piece covers, and a mob of a mod that wears armour shows and hides the parts
 * of the two itself.
 */
public final class OldArmour {
    private static final String INNER = "_INNER_ARMOR";
    private static final String OUTER = "_OUTER_ARMOR";
    private static final Map<String, ModelLayerLocation> LAYERS = new HashMap<>();

    private OldArmour() {
    }

    @Instead(value = "net/minecraft/client/model/geom/ModelLayers.*", kind = Instead.Kind.READ)
    public static synchronized ModelLayerLocation layer(String constant) {
        boolean inner = constant.endsWith(INNER);

        if (!inner && !constant.endsWith(OUTER)) {
            return new ModelLayerLocation(Identifier.withDefaultNamespace(constant.toLowerCase(Locale.ROOT)), "main");
        }

        return LAYERS.computeIfAbsent(inner ? "inner_armor" : "outer_armor", part -> new ModelLayerLocation(
                Identifier.fromNamespaceAndPath("octo", "humanoid"), part));
    }

    @Asks(value = "net/minecraft/client/model/geom/LayerDefinitions.createRoots()Ljava/util/Map;", after = true)
    public static Map<ModelLayerLocation, LayerDefinition> roots(Map<ModelLayerLocation, LayerDefinition> roots) {
        Map<ModelLayerLocation, LayerDefinition> all = new HashMap<>(roots);
        all.put(layer("PLAYER" + INNER), armour(0.5F));
        all.put(layer("PLAYER" + OUTER), armour(1.0F));
        return com.google.common.collect.ImmutableMap.copyOf(all);
    }

    private static LayerDefinition armour(float wider) {
        return LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(wider), 0.0F), 64, 32);
    }
}
