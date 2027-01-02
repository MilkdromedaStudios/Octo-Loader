package octo.game.client;

import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.Stream;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.monster.zombie.ZombieVillagerModel;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import octo.game.Hidden;
import octo.game.util.Above;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/**
 * Entity models from before 1.21.2, which are posed from the entity itself
 * and draw themselves.
 */
@SuppressWarnings({ "unchecked", "rawtypes" })
public final class OldModels {
    private static final String ENTITY_MODEL = "net/minecraft/client/model/EntityModel.";
    private static final String HUMANOID = "net/minecraft/client/model/HumanoidModel.";
    private static final String MODEL = "net/minecraft/client/model/Model.";
    private static final String PART = "net/minecraft/client/model/geom/ModelPart.";
    private static final MethodType OF_STATE = MethodType.methodType(void.class, Object.class);

    /** What every entity model said of the entity it was about to draw. */
    private static final class Posed {
        float attackTime;
        boolean riding;
        boolean young = true;
    }

    private static final Map<Object, Posed> POSED = Collections.synchronizedMap(new WeakHashMap<>());
    /** The models drawing themselves now: what they call above is the game's own. */
    private static final ThreadLocal<java.util.List<Object>> DRAWING = ThreadLocal.withInitial(java.util.ArrayList::new);

    private OldModels() {
    }

    private static Posed posed(Object model) {
        return POSED.computeIfAbsent(model, key -> new Posed());
    }

    // -------------------------------------------------------------------- posing

    @Overridden("net/minecraft/client/model/EntityModel")
    public interface Animated {
        void setupAnim(Entity entity, float walked, float walking, float age, float headYaw, float headPitch);

        static void setupAnim(Animated model, Object state) {
            Entity entity = OldRenderers.entity(state);

            if (entity == null) {
                Above.call(model, "setupAnim", OF_STATE, state);
                return;
            }

            pose((EntityModel) model, entity, (EntityRenderState) state);
        }
    }

    /** Older still: told what is coming before it is posed. */
    @Overridden("net/minecraft/client/model/EntityModel")
    public interface Prepared {
        void prepareMobModel(Entity entity, float walked, float walking, float partialTick);
    }

    private static void pose(EntityModel model, Entity entity, EntityRenderState state) {
        float partialTick = LegacyRenderers.partialTick(state);
        Posed posed = posed(model);
        posed.riding = entity.isPassenger();
        float walked = 0;
        float walking = 0;
        float yaw = 0;
        float pitch = 0;

        if (state instanceof LivingEntityRenderState living) {
            posed.young = living.isBaby;
            walked = living.walkAnimationPos;
            walking = Math.min(1, living.walkAnimationSpeed);
            yaw = living.yRot;
            pitch = living.xRot;
        }

        if (entity instanceof LivingEntity living) {
            posed.attackTime = living.getSwingAnimation(partialTick);
        }

        float[] at = { walked, walking, yaw, pitch };
        OldRenderers.within(state, model, () -> {
            if (model instanceof Prepared prepared) {
                prepared.prepareMobModel(entity, at[0], at[1], partialTick);
            }

            ((Animated) model).setupAnim(entity, at[0], at[1], state.ageInTicks, at[2], at[3]);
        });
    }

    /** The state to pose a model of the game's with, for a call that has only the entity. */
    static EntityRenderState state(EntityModel model, Entity entity) {
        Class<?> wanted = OldRenderers.taken(model.getClass(), "setupAnim", 1, 0);
        LegacyRenderers.Scene scene = LegacyRenderers.scene();
        EntityRenderState state = scene != null && scene.state() instanceof EntityRenderState now
                && OldRenderers.entity(now) == entity ? now
                : Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(entity,
                        OldRenderers.partialTick());
        return OldRenderers.as(wanted, state);
    }

    private static void pose(EntityRenderState state, float walked, float walking, float age, float headYaw,
            float headPitch, Runnable posing) {
        float ageBefore = state.ageInTicks;
        state.ageInTicks = age;

        if (state instanceof LivingEntityRenderState living) {
            float[] before = { living.walkAnimationPos, living.walkAnimationSpeed, living.yRot, living.xRot };
            living.walkAnimationPos = walked;
            living.walkAnimationSpeed = walking;
            living.yRot = headYaw;
            living.xRot = headPitch;

            try {
                posing.run();
            } finally {
                living.walkAnimationPos = before[0];
                living.walkAnimationSpeed = before[1];
                living.yRot = before[2];
                living.xRot = before[3];
                state.ageInTicks = ageBefore;
            }
        } else {
            posing.run();
            state.ageInTicks = ageBefore;
        }
    }

    @Instead(value = ENTITY_MODEL + "setupAnim", kind = Instead.Kind.SUPER)
    public static void poseAbove(EntityModel model, Entity entity, float walked, float walking, float age,
            float headYaw, float headPitch) {
        EntityRenderState state = state(model, entity);
        pose(state, walked, walking, age, headYaw, headPitch, () -> Above.call(model, "setupAnim", OF_STATE, state));
    }

    @Instead(ENTITY_MODEL + "setupAnim")
    public static void pose(EntityModel model, Entity entity, float walked, float walking, float age, float headYaw,
            float headPitch) {
        if (model instanceof Animated animated) {
            animated.setupAnim(entity, walked, walking, age, headYaw, headPitch);
        } else {
            EntityRenderState state = state(model, entity);
            pose(state, walked, walking, age, headYaw, headPitch, () -> model.setupAnim(state));
        }
    }

    @Instead(ENTITY_MODEL + "prepareMobModel")
    public static void prepare(EntityModel model, Entity entity, float walked, float walking, float partialTick) {
        if (model instanceof Prepared prepared) {
            prepared.prepareMobModel(entity, walked, walking, partialTick);
        }
    }

    @Instead(value = ENTITY_MODEL + "prepareMobModel", kind = Instead.Kind.SUPER)
    public static void prepareAbove(EntityModel model, Entity entity, float walked, float walking,
            float partialTick) {
    }

    @Instead(value = ENTITY_MODEL + "attackTime", kind = Instead.Kind.READ)
    public static float attackTime(EntityModel model) {
        return posed(model).attackTime;
    }

    @Instead(value = ENTITY_MODEL + "attackTime", kind = Instead.Kind.WRITE)
    public static void attackTime(EntityModel model, float time) {
        posed(model).attackTime = time;

        if (now() instanceof ArmedEntityRenderState armed) {
            armed.swingAnimation = time;
        }
    }

    @Instead(value = ENTITY_MODEL + "riding", kind = Instead.Kind.READ)
    public static boolean riding(EntityModel model) {
        return posed(model).riding;
    }

    @Instead(value = ENTITY_MODEL + "riding", kind = Instead.Kind.WRITE)
    public static void riding(EntityModel model, boolean riding) {
        posed(model).riding = riding;

        if (now() instanceof HumanoidRenderState humanoid) {
            humanoid.isPassenger = riding;
        }
    }

    @Instead(value = ENTITY_MODEL + "young", kind = Instead.Kind.READ)
    public static boolean young(EntityModel model) {
        return posed(model).young;
    }

    @Instead(value = ENTITY_MODEL + "young", kind = Instead.Kind.WRITE)
    public static void young(EntityModel model, boolean young) {
        posed(model).young = young;
    }

    private static Object now() {
        LegacyRenderers.Scene scene = LegacyRenderers.scene();
        return scene == null ? null : scene.state();
    }

    @Instead(ENTITY_MODEL + "copyPropertiesTo")
    public static void copy(EntityModel from, EntityModel to) {
        Posed was = posed(from);
        Posed now = posed(to);
        now.attackTime = was.attackTime;
        now.riding = was.riding;
        now.young = was.young;

        if (from instanceof HumanoidModel body && to instanceof HumanoidModel worn) {
            copy(worn.head, body.head);
            copy(worn.hat, body.hat);
            copy(worn.body, body.body);
            copy(worn.rightArm, body.rightArm);
            copy(worn.leftArm, body.leftArm);
            copy(worn.rightLeg, body.rightLeg);
            copy(worn.leftLeg, body.leftLeg);
        }
    }

    @Instead(value = ENTITY_MODEL + "copyPropertiesTo", kind = Instead.Kind.SUPER)
    public static void copyAbove(EntityModel from, EntityModel to) {
        copy(from, to);
    }

    // ------------------------------------------------------------------- people

    @Instead(value = HUMANOID + "crouching", kind = Instead.Kind.READ)
    public static boolean crouching(HumanoidModel model) {
        return now() instanceof HumanoidRenderState state && state.isCrouching;
    }

    @Instead(value = HUMANOID + "crouching", kind = Instead.Kind.WRITE)
    public static void crouching(HumanoidModel model, boolean crouching) {
        if (now() instanceof HumanoidRenderState state) {
            state.isCrouching = crouching;
        }
    }

    @Instead(value = HUMANOID + "swimAmount", kind = Instead.Kind.READ)
    public static float swimAmount(HumanoidModel model) {
        return now() instanceof HumanoidRenderState state ? state.swimAmount : 0;
    }

    @Instead(value = HUMANOID + "rightArmPose", kind = Instead.Kind.READ)
    public static HumanoidModel.ArmPose rightArmPose(HumanoidModel model) {
        return now() instanceof ArmedEntityRenderState state ? state.rightArmPose : HumanoidModel.ArmPose.EMPTY;
    }

    @Instead(value = HUMANOID + "rightArmPose", kind = Instead.Kind.WRITE)
    public static void rightArmPose(HumanoidModel model, HumanoidModel.ArmPose pose) {
        if (now() instanceof ArmedEntityRenderState state) {
            state.rightArmPose = pose;
        }
    }

    @Instead(value = HUMANOID + "leftArmPose", kind = Instead.Kind.READ)
    public static HumanoidModel.ArmPose leftArmPose(HumanoidModel model) {
        return now() instanceof ArmedEntityRenderState state ? state.leftArmPose : HumanoidModel.ArmPose.EMPTY;
    }

    @Instead(value = HUMANOID + "leftArmPose", kind = Instead.Kind.WRITE)
    public static void leftArmPose(HumanoidModel model, HumanoidModel.ArmPose pose) {
        if (now() instanceof ArmedEntityRenderState state) {
            state.leftArmPose = pose;
        }
    }

    @Overridden("net/minecraft/client/model/ArmedModel")
    public interface Handed {
        void translateToHand(HumanoidArm arm, PoseStack pose);

        static void translateToHand(Handed model, EntityRenderState state, HumanoidArm arm, PoseStack pose) {
            OldRenderers.within(state, model, () -> model.translateToHand(arm, pose));
        }
    }

    @Instead("net/minecraft/client/model/ArmedModel.translateToHand")
    public static void toHand(ArmedModel model, HumanoidArm arm, PoseStack pose) {
        if (model instanceof Handed handed) {
            handed.translateToHand(arm, pose);
        } else if (now() instanceof EntityRenderState state) {
            model.translateToHand(OldRenderers.as(HumanoidRenderState.class, state), arm, pose);
        }
    }

    @Instead(value = HUMANOID + "translateToHand", kind = Instead.Kind.SUPER)
    public static void toHandAbove(HumanoidModel model, HumanoidArm arm, PoseStack pose) {
        (arm == HumanoidArm.LEFT ? model.leftArm : model.rightArm).translateAndRotate(pose);
    }

    /** A zombie's arms, held out by how far it has swung and not by its state. */
    @Instead("net/minecraft/client/model/AnimationUtils.animateZombieArms")
    public static void zombieArms(ModelPart left, ModelPart right, boolean aggressive, float attackTime, float age) {
        float swing = Mth.sin(attackTime * Mth.PI);
        float back = Mth.sin((1 - (1 - attackTime) * (1 - attackTime)) * Mth.PI);
        float held = -Mth.PI / (aggressive ? 1.5F : 2.25F);
        right.zRot = 0;
        left.zRot = 0;
        right.yRot = -(0.1F - swing * 0.6F);
        left.yRot = 0.1F - swing * 0.6F;
        right.xRot = held + swing * 1.2F - back * 0.4F;
        left.xRot = held + swing * 1.2F - back * 0.4F;
        net.minecraft.client.model.AnimationUtils.bobArms(right, left, age);
    }

    // -------------------------------------------------------------------- drawing

    /** A model that drew itself, by the name it goes by since the game's own became final. */
    public interface Drawn {
        void octo$final$renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color);
    }

    /** The same from before 1.21, with its colour in four parts. */
    @Overridden("net/minecraft/client/model/Model")
    public interface Coloured {
        void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float red, float green,
                float blue, float alpha);
    }

    /** A model that says what its root is, rather than handing it to its superclass. */
    public interface Rooted {
        ModelPart octo$final$root();
    }

    @Asks(MODEL + "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V")
    public static Object draws(Model model, PoseStack pose, VertexConsumer buffer, int light, int overlay,
            int color) {
        if (!(model instanceof Drawn || model instanceof Coloured) || isDrawing(model)) {
            return null;
        }

        java.util.List<Object> drawing = DRAWING.get();
        drawing.add(model);
        int depth = LegacyRenderers.depth(pose);

        try {
            if (model instanceof Drawn drawn) {
                drawn.octo$final$renderToBuffer(pose, buffer, light, overlay, color);
            } else {
                ((Coloured) model).renderToBuffer(pose, buffer, light, overlay, ARGB.redFloat(color),
                        ARGB.greenFloat(color), ARGB.blueFloat(color), ARGB.alphaFloat(color));
            }
        } catch (Throwable e) {
            LegacyRenderers.failed(model, e);
        } finally {
            LegacyRenderers.balance(pose, depth);
            drawing.removeLast();
        }

        return model;
    }

    private static boolean isDrawing(Object model) {
        for (Object one : DRAWING.get()) {
            if (one == model) {
                return true;
            }
        }

        return false;
    }

    private static final ThreadLocal<Object> ASKED = new ThreadLocal<>();

    @Asks(MODEL + "root()Lnet/minecraft/client/model/geom/ModelPart;")
    public static ModelPart root(Model model) {
        if (!(model instanceof Rooted rooted) || ASKED.get() == model) {
            return null;
        }

        Object before = ASKED.get();
        ASKED.set(model);

        try {
            return rooted.octo$final$root();
        } finally {
            ASKED.set(before);
        }
    }

    @Instead(MODEL + "renderToBuffer")
    public static void draw(Model model, PoseStack pose, VertexConsumer buffer, int light, int overlay, float red,
            float green, float blue, float alpha) {
        model.renderToBuffer(pose, buffer, light, overlay, ARGB.colorFromFloat(alpha, red, green, blue));
    }

    @Instead(MODEL + "renderToBuffer")
    public static void draw(Model model, PoseStack pose, VertexConsumer buffer, int light, int overlay) {
        model.renderToBuffer(pose, buffer, light, overlay, -1);
    }

    @Instead(value = MODEL + "renderToBuffer", kind = Instead.Kind.SUPER)
    public static void drawAbove(Model model, PoseStack pose, VertexConsumer buffer, int light, int overlay,
            float red, float green, float blue, float alpha) {
        model.root().render(pose, buffer, light, overlay, ARGB.colorFromFloat(alpha, red, green, blue));
    }

    /** A whole suit, where the game makes one piece for each slot now. */
    @Instead({ "net/minecraft/client/model/monster/zombie/ZombieVillagerModel.createBaseArmorMesh",
            "net/minecraft/client/model/monster/zombie/ZombieVillagerModel.createArmorLayer" })
    public static LayerDefinition villagerArmor(CubeDeformation larger) {
        return LayerDefinition.create(Hidden.<MeshDefinition>call(ZombieVillagerModel.class, "createBaseArmorMesh",
                null, larger), 64, 32);
    }

    // --------------------------------------------------------------------- parts

    @Instead(PART + "render")
    public static void draw(ModelPart part, PoseStack pose, VertexConsumer buffer, int light, int overlay, float red,
            float green, float blue, float alpha) {
        part.render(pose, buffer, light, overlay, ARGB.colorFromFloat(alpha, red, green, blue));
    }

    @Instead(PART + "getAllParts")
    public static Stream<ModelPart> parts(ModelPart part) {
        return part.getAllParts().stream();
    }

    @Instead(PART + "copyFrom")
    public static void copy(ModelPart part, ModelPart from) {
        part.loadPose(from.storePose());
    }
}
