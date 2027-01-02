package octo.game.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.animal.equine.HorseModel;
import net.minecraft.client.model.animal.llama.LlamaModel;
import net.minecraft.client.model.animal.squid.SquidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.piglin.PiglinModel;
import net.minecraft.client.model.monster.skeleton.SkeletonModel;
import net.minecraft.client.model.monster.zombie.ZombieModel;
import net.minecraft.client.renderer.entity.AbstractHorseRenderer;
import net.minecraft.client.renderer.entity.AbstractZombieRenderer;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.GlowSquidRenderer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.LlamaRenderer;
import net.minecraft.client.renderer.entity.PiglinRenderer;
import net.minecraft.client.renderer.entity.SkeletonRenderer;
import net.minecraft.client.renderer.entity.SquidRenderer;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import com.mojang.datafixers.util.Pair;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.AbstractBoatRenderer;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.boat.Boat;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * The game's mob renderers with the constructors they had until 1.21.2: a
 * model, or where one is, for the mob whatever its age, and two more for its
 * armour. What the mod gives draws the mob, and the game's own armour for that
 * kind of mob goes over it.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public final class OldMobs {
    private static final String RENDERER = "net/minecraft/client/renderer/entity/";

    private OldMobs() {
    }

    /** Has a renderer draw with this model, whatever the age. */
    static void draws(LivingEntityRenderer renderer, EntityModel adult, EntityModel baby) {
        Hidden.write(LivingEntityRenderer.class, "model", renderer, adult);

        if (renderer instanceof AgeableMobRenderer) {
            Hidden.write(AgeableMobRenderer.class, "adultModel", renderer, adult);
            Hidden.write(AgeableMobRenderer.class, "babyModel", renderer, baby);
        }
    }

    /** A renderer that was given too few models draws with the one it has. */
    static void settle(LivingEntityRenderer renderer) {
        if (!(renderer instanceof AgeableMobRenderer)) {
            return;
        }

        EntityModel model = renderer.getModel();
        EntityModel adult = Hidden.read(AgeableMobRenderer.class, "adultModel", renderer);
        EntityModel baby = Hidden.read(AgeableMobRenderer.class, "babyModel", renderer);
        EntityModel any = adult != null ? adult : model != null ? model : baby;

        if (any != null && (adult == null || baby == null || model == null)) {
            draws(renderer, any, baby == null ? any : baby);
        }
    }

    private static ArmorModelSet zombieArmor(EntityRendererProvider.Context context) {
        return ArmorModelSet.bake(ModelLayers.ZOMBIE_ARMOR, context.getModelSet(), part -> new ZombieModel(part));
    }

    @InPlaceOf(RENDERER + "HumanoidMobRenderer")
    public abstract static class Humanoids extends HumanoidMobRenderer {
        protected Humanoids(EntityRendererProvider.Context context, HumanoidModel model, float shadow) {
            super(context, model, shadow);
        }

        /** With how large what is worn on the head is. */
        protected Humanoids(EntityRendererProvider.Context context, HumanoidModel model, float shadow, float x,
                float y, float z) {
            super(context, model, shadow);
        }

        protected Humanoids(EntityRendererProvider.Context context, HumanoidModel model, HumanoidModel baby,
                float shadow) {
            super(context, model, baby, shadow);
        }

        protected Humanoids(EntityRendererProvider.Context context, HumanoidModel model, HumanoidModel baby,
                float shadow, CustomHeadLayer.Transforms transforms) {
            super(context, model, baby, shadow, transforms);
        }
    }

    @InPlaceOf(RENDERER + "AbstractZombieRenderer")
    public abstract static class AnyZombies extends AbstractZombieRenderer {
        protected AnyZombies(EntityRendererProvider.Context context, ZombieModel model, ZombieModel inner,
                ZombieModel outer) {
            super(context, model, model, zombieArmor(context), zombieArmor(context));
        }

        protected AnyZombies(EntityRendererProvider.Context context, HumanoidModel model, HumanoidModel baby,
                ArmorModelSet armor, ArmorModelSet babyArmor) {
            super(context, model, baby, armor, babyArmor);
        }
    }

    @InPlaceOf(RENDERER + "ZombieRenderer")
    public static class Zombies extends ZombieRenderer {
        public Zombies(EntityRendererProvider.Context context) {
            super(context);
        }

        public Zombies(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation inner,
                ModelLayerLocation outer) {
            super(context);
            ZombieModel model = new ZombieModel(context.bakeLayer(body));
            draws(this, model, model);
        }

        public Zombies(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation babyBody,
                ArmorModelSet armor, ArmorModelSet babyArmor) {
            super(context, body, babyBody, armor, babyArmor);
        }
    }

    @Instead(RENDERER + "ZombieRenderer.<init>")
    public static ZombieRenderer zombies(EntityRendererProvider.Context context, ModelLayerLocation body,
            ModelLayerLocation inner, ModelLayerLocation outer) {
        return new Zombies(context, body, inner, outer);
    }

    @InPlaceOf(RENDERER + "SkeletonRenderer")
    public static class Skeletons extends SkeletonRenderer {
        public Skeletons(EntityRendererProvider.Context context) {
            super(context);
        }

        public Skeletons(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation inner,
                ModelLayerLocation outer) {
            this(context, inner, outer, new SkeletonModel(context.bakeLayer(body)));
        }

        public Skeletons(EntityRendererProvider.Context context, ModelLayerLocation inner, ModelLayerLocation outer,
                SkeletonModel model) {
            super(context);
            draws(this, model, model);
        }
    }

    @Instead(RENDERER + "SkeletonRenderer.<init>")
    public static SkeletonRenderer skeletons(EntityRendererProvider.Context context, ModelLayerLocation body,
            ModelLayerLocation inner, ModelLayerLocation outer) {
        return new Skeletons(context, body, inner, outer);
    }

    @InPlaceOf(RENDERER + "PiglinRenderer")
    public static class Piglins extends PiglinRenderer {
        public Piglins(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation inner,
                ModelLayerLocation outer, boolean noRightEar) {
            super(context, body, body, ModelLayers.PIGLIN_ARMOR, ModelLayers.PIGLIN_ARMOR);
        }

        public Piglins(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation babyBody,
                ArmorModelSet armor, ArmorModelSet babyArmor) {
            super(context, body, babyBody, armor, babyArmor);
        }
    }

    @Instead(RENDERER + "PiglinRenderer.<init>")
    public static PiglinRenderer piglins(EntityRendererProvider.Context context, ModelLayerLocation body,
            ModelLayerLocation inner, ModelLayerLocation outer, boolean noRightEar) {
        return new Piglins(context, body, inner, outer, noRightEar);
    }

    @InPlaceOf(RENDERER + "SquidRenderer")
    public static class Squids extends SquidRenderer {
        public Squids(EntityRendererProvider.Context context, SquidModel model) {
            super(context, model, model);
        }

        public Squids(EntityRendererProvider.Context context, SquidModel model, SquidModel baby) {
            super(context, model, baby);
        }
    }

    @Instead(RENDERER + "SquidRenderer.<init>")
    public static SquidRenderer squids(EntityRendererProvider.Context context, SquidModel model) {
        return new SquidRenderer(context, model, model);
    }

    @InPlaceOf(RENDERER + "GlowSquidRenderer")
    public static class GlowSquids extends GlowSquidRenderer {
        public GlowSquids(EntityRendererProvider.Context context, SquidModel model) {
            super(context, model, model);
        }

        public GlowSquids(EntityRendererProvider.Context context, SquidModel model, SquidModel baby) {
            super(context, model, baby);
        }
    }

    @Instead(RENDERER + "GlowSquidRenderer.<init>")
    public static GlowSquidRenderer glowSquids(EntityRendererProvider.Context context, SquidModel model) {
        return new GlowSquidRenderer(context, model, model);
    }

    @InPlaceOf(RENDERER + "LlamaRenderer")
    public static class Llamas extends LlamaRenderer {
        public Llamas(EntityRendererProvider.Context context, ModelLayerLocation body) {
            super(context, body, ModelLayers.LLAMA_BABY);
            LlamaModel model = new LlamaModel(context.bakeLayer(body));
            draws(this, model, model);
        }

        public Llamas(EntityRendererProvider.Context context, ModelLayerLocation body, ModelLayerLocation baby) {
            super(context, body, baby);
        }
    }

    @Instead(RENDERER + "LlamaRenderer.<init>")
    public static LlamaRenderer llamas(EntityRendererProvider.Context context, ModelLayerLocation body) {
        return new Llamas(context, body);
    }

    @InPlaceOf(RENDERER + "AbstractHorseRenderer")
    public abstract static class Horses extends AbstractHorseRenderer {
        protected Horses(EntityRendererProvider.Context context, HorseModel model, float scale) {
            super(context, model, model);
        }

        protected Horses(EntityRendererProvider.Context context, EntityModel model, EntityModel baby) {
            super(context, model, baby);
        }
    }

    // ------------------------------------------------------------------- boats

    /**
     * The renderer of every boat there was, which asked for a boat's texture
     * and model by the boat; each kind of wood is drawn by one of its own now.
     */
    @InPlaceOf(RENDERER + "BoatRenderer")
    public static class Boats extends BoatRenderer {
        private EntityModel<BoatRenderState> own;

        public Boats(EntityRendererProvider.Context context, boolean chest) {
            super(context, chest ? ModelLayers.OAK_CHEST_BOAT : ModelLayers.OAK_BOAT);
        }

        public Boats(EntityRendererProvider.Context context, ModelLayerLocation layer) {
            super(context, layer);
        }

        /** What a mod's own answers for its boats. */
        public Pair getModelWithLocation(Boat boat) {
            return null;
        }

        @Override
        public void extractRenderState(AbstractBoat boat, BoatRenderState state, float partialTick) {
            super.extractRenderState(boat, state, partialTick);

            try {
                Pair<?, ?> found = getModelWithLocation(boat instanceof Boat one ? one : null);

                if (found != null && found.getFirst() instanceof Identifier texture) {
                    Hidden.write(AbstractBoatRenderer.class, "texture", this, texture);
                }

                if (found != null && found.getSecond() instanceof EntityModel model) {
                    own = model;
                }
            } catch (NullPointerException e) {
                // One that goes by what the boat is, asked about a boat that
                // is not of the class it was: drawn as the game's.
                own = null;
            }
        }

        @Override
        protected EntityModel<BoatRenderState> model() {
            return own != null ? own : super.model();
        }
    }

    @Instead(RENDERER + "BoatRenderer.<init>")
    public static BoatRenderer boats(EntityRendererProvider.Context context, boolean chest) {
        return new Boats(context, chest);
    }

    // ------------------------------------------------------------------ shapes

    /** The body of a four-legged mob, before its legs could mirror each other. */
    @Instead("net/minecraft/client/model/QuadrupedModel.createBodyMesh")
    public static MeshDefinition body(int legs, CubeDeformation wider) {
        return QuadrupedModel.createBodyMesh(legs, false, false, wider);
    }
}
