package octo.game.client;

import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import octo.game.util.Above;
import studios.milkdromeda.octo.bridge.client.Drawing;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;
import studios.milkdromeda.octo.bridge.client.RendererProviders;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/**
 * Entity renderers from before 1.21.2, which asked the entity itself for what
 * is in a render state now.
 *
 * <p>The game's renderer still does the drawing. Each state is made with the
 * entity kept beside it, so what an old renderer overrides is called as it
 * was written, and what it calls on its superclass goes on with the state.
 */
@SuppressWarnings({ "unchecked", "rawtypes" })
public final class OldRenderers implements Drawing {
    private static final String RENDERER = "net/minecraft/client/renderer/entity/EntityRenderer.";
    private static final String LIVING = "net/minecraft/client/renderer/entity/LivingEntityRenderer.";
    private static final String DISPATCHER = "net/minecraft/client/renderer/entity/EntityRenderDispatcher.";

    static {
        octo.game.data.Access.client(() -> {
            var connection = Minecraft.getInstance().getConnection();
            return connection == null ? null : connection.registryAccess();
        });
    }

    private static final MethodType OF_STATE = MethodType.methodType(void.class, LivingEntityRenderState.class,
            PoseStack.class);

    /** How a state is made for each renderer's class. */
    private static final Map<Class<?>, Constructor<? extends EntityRenderState>> STATES = new ConcurrentHashMap<>();

    // --------------------------------------------------------- what is being drawn

    public static Entity entity(Object state) {
        return LegacyRenderers.subject(state) instanceof Entity entity ? entity : null;
    }

    static SubmitNodeCollector collector() {
        return LegacyRenderers.collector() instanceof SubmitNodeCollector collector ? collector : null;
    }

    static CameraRenderState camera() {
        LegacyRenderers.Scene scene = LegacyRenderers.scene();

        if (scene != null && scene.camera() instanceof CameraRenderState camera) {
            return camera;
        }

        return Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
    }

    static float partialTick() {
        LegacyRenderers.Scene scene = LegacyRenderers.scene();
        return scene != null && entity(scene.state()) != null ? LegacyRenderers.partialTick(scene.state())
                : Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    /** The state a call about this entity is about. */
    static EntityRenderState state(EntityRenderer renderer, Entity entity) {
        LegacyRenderers.Scene scene = LegacyRenderers.scene();

        if (scene != null && scene.state() instanceof EntityRenderState state && entity(state) == entity
                && constructor(renderer).getDeclaringClass().isInstance(state)) {
            return state;
        }

        return renderer.createRenderState(entity, partialTick());
    }

    /** Has old code draw into buffers, and queues what it drew. */
    static void draw(Object who, EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
            CameraRenderState camera, int order, Consumer<MultiBufferSource> drawing) {
        Recorded recorded = new Recorded();
        int depth = LegacyRenderers.depth(pose);
        LegacyRenderers.Scene before = LegacyRenderers.enter(state, collector, camera);

        try {
            drawing.accept((MultiBufferSource) recorded.buffers());
        } catch (Throwable e) {
            LegacyRenderers.failed(who, e);
        } finally {
            LegacyRenderers.balance(pose, depth);
            LegacyRenderers.leave(before);
        }

        recorded.submit(order == 0 ? collector : collector.order(order));
    }

    @Override
    public Drawing.Recorder record() {
        return new Recorded();
    }

    // -------------------------------------------------------------- render states

    @Override
    public Object newEntityState(Object renderer) {
        if (renderer instanceof LivingEntityRenderer living) {
            OldMobs.settle(living);
        }

        return make(constructor((EntityRenderer) renderer));
    }

    private static EntityRenderState make(Constructor<? extends EntityRenderState> constructor) {
        try {
            return constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Constructor<? extends EntityRenderState> constructor(EntityRenderer renderer) {
        return STATES.computeIfAbsent(renderer.getClass(), type -> {
            Class<?> wanted = narrower(EntityRenderState.class, taken(type, "extractRenderState", 3, 1));

            if (renderer instanceof LivingEntityRenderer living) {
                wanted = narrower(wanted, LivingEntityRenderState.class);

                if (living.getModel() != null) {
                    wanted = narrower(wanted, taken(living.getModel().getClass(), "setupAnim", 1, 0));
                    wanted = narrower(wanted, declared(living.getModel().getClass(), EntityModel.class));
                }

                List<RenderLayer> layers = Hidden.read(LivingEntityRenderer.class, "layers", living);

                for (RenderLayer layer : layers) {
                    wanted = narrower(wanted, taken(layer.getClass(), "submit", 6, 3));
                    wanted = narrower(wanted, declared(layer.getClass(), RenderLayer.class));
                }
            }

            for (Class<?> at = wanted; ; at = at.getSuperclass()) {
                try {
                    if (!Modifier.isAbstract(at.getModifiers())) {
                        return (Constructor<? extends EntityRenderState>) at.getConstructor();
                    }
                } catch (NoSuchMethodException e) {
                    // The one above it has to do.
                }
            }
        });
    }

    private static Class<?> narrower(Class<?> one, Class<?> other) {
        return other != null && one.isAssignableFrom(other) ? other : one;
    }

    /** The state the nearest of the game's own classes says it is of, where none of its methods does. */
    private static Class<?> declared(Class<?> type, Class<?> base) {
        Class<?> at = type;

        while (at != null && !at.getName().startsWith("net.minecraft.")) {
            at = at.getSuperclass();
        }

        Class<?> state = at == null || at == base ? null : RendererProviders.typeArgument(at, base);
        return state != null && EntityRenderState.class.isAssignableFrom(state) ? state : null;
    }

    /** The type the nearest of the game's own classes takes in a method, past the bridge of the same name. */
    static Class<?> taken(Class<?> type, String method, int parameters, int which) {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            if (!at.getName().startsWith("net.minecraft.")) {
                continue;
            }

            for (Method declared : at.getDeclaredMethods()) {
                if (declared.getName().equals(method) && !declared.isBridge()
                        && declared.getParameterCount() == parameters
                        && EntityRenderState.class.isAssignableFrom(declared.getParameterTypes()[which])) {
                    return declared.getParameterTypes()[which];
                }
            }
        }

        return null;
    }

    private static final String CREATE = RENDERER + "createRenderState(Lnet/minecraft/world/entity/Entity;F)"
            + "Lnet/minecraft/client/renderer/entity/state/EntityRenderState;";

    /** A renderer that has no state of its own is given the kind its superclasses take. */
    @Asks(CREATE)
    public static EntityRenderState create(EntityRenderer renderer, Entity entity, float partialTick) {
        if (renderer.getClass().getName().startsWith("net.minecraft.")) {
            return null;
        }

        Constructor<? extends EntityRenderState> constructor = constructor(renderer);

        if (constructor.getDeclaringClass().isInstance(renderer.createRenderState())) {
            return null;
        }

        EntityRenderState state = make(constructor);
        LegacyRenderers.captureEntity(state, entity, partialTick);
        fill(renderer, entity, state, partialTick);
        renderer.extractRenderState(entity, state, partialTick);
        made(renderer, entity, partialTick, state);
        Hidden.call(EntityRenderer.class, "finalizeRenderState", renderer, entity, state);
        return state;
    }

    @Asks(value = CREATE, after = true)
    public static EntityRenderState made(EntityRenderer renderer, Entity entity, float partialTick,
            EntityRenderState state) {
        LegacyRenderers.captureEntity(state, entity, partialTick);

        if (renderer instanceof Bobbing bobbing && entity instanceof LivingEntity living) {
            state.ageInTicks = bobbing.getBob(living, partialTick);
        }

        return state;
    }

    /**
     * What a narrower state holds is filled in by a renderer of the game's,
     * which an old one may not extend: a cow's model takes a cow's state, and
     * its renderer extended the one for any mob.
     */
    private static void fill(EntityRenderer renderer, Entity entity, EntityRenderState state, float partialTick) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        Map<?, EntityRenderer> all = Hidden.read(EntityRenderDispatcher.class, "renderers", dispatcher);

        for (EntityRenderer own : all.values()) {
            if (own.getClass().getName().startsWith("net.minecraft.") && !own.getClass().isInstance(renderer)
                    && fills(own.getClass(), entity, state)) {
                own.extractRenderState(entity, state, partialTick);
                return;
            }
        }

        if (entity instanceof LivingEntity living && !(renderer instanceof HumanoidMobRenderer)) {
            var items = Minecraft.getInstance().getItemModelResolver();

            if (state instanceof HumanoidRenderState humanoid) {
                HumanoidMobRenderer.extractHumanoidRenderState(living, humanoid, partialTick, items);
            } else if (state instanceof ArmedEntityRenderState armed) {
                ArmedEntityRenderState.extractArmedEntityRenderState(living, armed, items, partialTick);
            }
        }
    }

    private static final Map<List<Class<?>>, Boolean> FILLS = new ConcurrentHashMap<>();

    private static boolean fills(Class<?> renderer, Entity entity, EntityRenderState state) {
        return FILLS.computeIfAbsent(List.of(renderer, entity.getClass(), state.getClass()), key -> {
            for (Method method : renderer.getDeclaredMethods()) {
                if (method.getName().equals("extractRenderState") && !method.isBridge()
                        && method.getParameterCount() == 3) {
                    return method.getParameterTypes()[0].isInstance(entity)
                            && method.getParameterTypes()[1] == state.getClass();
                }
            }

            return false;
        });
    }

    /** The same entity's state, as another kind: what both have is copied. */
    static EntityRenderState as(Class<?> wanted, EntityRenderState state) {
        if (wanted == null || wanted.isInstance(state)) {
            return state;
        }

        try {
            EntityRenderState out = (EntityRenderState) wanted.getConstructor().newInstance();

            for (Class<?> at = state.getClass(); at != Object.class; at = at.getSuperclass()) {
                if (at.isInstance(out)) {
                    for (Field field : at.getDeclaredFields()) {
                        int access = field.getModifiers();

                        if (Modifier.isPublic(access) && !Modifier.isStatic(access) && !Modifier.isFinal(access)) {
                            field.set(out, field.get(state));
                        }
                    }
                }
            }

            LegacyRenderers.captureEntity(out, entity(state), LegacyRenderers.partialTick(state));
            return out;
        } catch (ReflectiveOperationException e) {
            return state;
        }
    }

    // ------------------------------------------------------------------- drawing

    /** What a renderer that draws for itself calls to have the game's drawn as well. */
    @Instead(value = { RENDERER + "submit", RENDERER + "render" }, kind = Instead.Kind.SUPER)
    public static void renderAbove(EntityRenderer renderer, Entity entity, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffers, int light) {
        SubmitNodeCollector collector = collector();

        if (collector != null) {
            EntityRenderState state = state(renderer, entity);
            state.lightCoords = light;
            Above.call(renderer, "submit", MethodType.methodType(void.class, EntityRenderState.class, PoseStack.class,
                    SubmitNodeCollector.class, CameraRenderState.class), state, pose, collector, camera());
        }
    }

    @Instead({ RENDERER + "submit", RENDERER + "render" })
    public static void render(EntityRenderer renderer, Entity entity, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        SubmitNodeCollector collector = collector();

        if (collector != null) {
            EntityRenderState state = state(renderer, entity);
            state.lightCoords = light;
            renderer.submit(state, pose, collector, camera());
        }
    }

    @Instead({ DISPATCHER + "render", DISPATCHER + "submit" })
    public static void render(EntityRenderDispatcher dispatcher, Entity entity, double x, double y, double z,
            float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        SubmitNodeCollector collector = collector();

        if (collector != null) {
            EntityRenderState state = dispatcher.extractEntity(entity, partialTick);
            state.lightCoords = light;
            dispatcher.submit(state, camera(), x, y, z, pose, collector);
        }
    }

    @Instead(DISPATCHER + "shouldRender")
    public static boolean shouldRender(EntityRenderDispatcher dispatcher, Entity entity, Frustum seen, double x,
            double y, double z) {
        return dispatcher.shouldRender(entity, seen, x, y, z, partialTick());
    }

    @Instead(DISPATCHER + "getSkinMap")
    public static Map<String, EntityRenderer<?, ?>> players(EntityRenderDispatcher dispatcher) {
        Map<Enum<?>, EntityRenderer<?, ?>> renderers = Hidden.read(EntityRenderDispatcher.class, "playerRenderers",
                dispatcher);
        Map<String, EntityRenderer<?, ?>> out = new java.util.HashMap<>();
        renderers.forEach((skin, renderer) -> out.put(skin.name().equals("WIDE") ? "default" : "slim", renderer));
        return out;
    }

    // ------------------------------------------------------------------- texture

    @Overridden("net/minecraft/client/renderer/entity/EntityRenderer")
    public interface Textured {
        Identifier getTextureLocation(Entity entity);

        static Identifier getTextureLocation(Textured renderer, LivingEntityRenderState state) {
            Identifier texture = renderer.getTextureLocation(entity(state));
            return texture == null ? Identifier.withDefaultNamespace("missingno") : texture;
        }
    }

    @Instead(RENDERER + "getTextureLocation")
    public static Identifier texture(EntityRenderer renderer, Entity entity) {
        if (renderer instanceof Textured textured) {
            return textured.getTextureLocation(entity);
        }

        return renderer instanceof LivingEntityRenderer living
                ? living.getTextureLocation((LivingEntityRenderState) state(renderer, entity))
                : Identifier.withDefaultNamespace("missingno");
    }

    @Instead(value = RENDERER + "getTextureLocation", kind = Instead.Kind.SUPER)
    public static Identifier textureAbove(EntityRenderer renderer, Entity entity) {
        return Above.call(renderer, "getTextureLocation", MethodType.methodType(Identifier.class,
                LivingEntityRenderState.class), state(renderer, entity));
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Typed {
        RenderType getRenderType(LivingEntity entity, boolean visible, boolean translucent, boolean glowing);

        static RenderType getRenderType(Typed renderer, LivingEntityRenderState state, boolean visible,
                boolean translucent, boolean glowing) {
            return renderer.getRenderType((LivingEntity) entity(state), visible, translucent, glowing);
        }
    }

    @Instead(value = LIVING + "getRenderType", kind = Instead.Kind.SUPER)
    public static RenderType typeAbove(LivingEntityRenderer renderer, LivingEntity entity, boolean visible,
            boolean translucent, boolean glowing) {
        return Above.call(renderer, "getRenderType", MethodType.methodType(RenderType.class,
                LivingEntityRenderState.class, boolean.class, boolean.class, boolean.class), state(renderer, entity),
                visible, translucent, glowing);
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Bodied {
        boolean isBodyVisible(LivingEntity entity);

        static boolean isBodyVisible(Bodied renderer, LivingEntityRenderState state) {
            return renderer.isBodyVisible((LivingEntity) entity(state));
        }
    }

    @Instead(value = LIVING + "isBodyVisible", kind = Instead.Kind.SUPER)
    public static boolean isBodyVisibleAbove(LivingEntityRenderer renderer, LivingEntity entity) {
        return !entity.isInvisible();
    }

    @Instead(LIVING + "getOverlayCoords")
    public static int overlay(LivingEntity entity, float white) {
        return OverlayTexture.pack(OverlayTexture.u(white), OverlayTexture.v(entity.hurtTime > 0
                || entity.deathTime > 0));
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Flashing {
        float getWhiteOverlayProgress(LivingEntity entity, float partialTick);

        static float getWhiteOverlayProgress(Flashing renderer, LivingEntityRenderState state) {
            return renderer.getWhiteOverlayProgress((LivingEntity) entity(state), LegacyRenderers.partialTick(state));
        }
    }

    @Instead(value = LIVING + "getWhiteOverlayProgress", kind = Instead.Kind.SUPER)
    public static float whiteAbove(LivingEntityRenderer renderer, LivingEntity entity, float partialTick) {
        return Above.<Float>call(renderer, "getWhiteOverlayProgress", MethodType.methodType(float.class,
                LivingEntityRenderState.class), state(renderer, entity));
    }

    // ---------------------------------------------------------- where it is drawn

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Scaled {
        void scale(LivingEntity entity, PoseStack pose, float partialTick);

        static void scale(Scaled renderer, LivingEntityRenderState state, PoseStack pose) {
            within(state, renderer, () -> renderer.scale((LivingEntity) entity(state), pose,
                    LegacyRenderers.partialTick(state)));
        }
    }

    @Instead(value = LIVING + "scale", kind = Instead.Kind.SUPER)
    public static void scaleAbove(LivingEntityRenderer renderer, LivingEntity entity, PoseStack pose,
            float partialTick) {
        Above.call(renderer, "scale", OF_STATE, state(renderer, entity), pose);
    }

    /** Turned by its body, with how far it bobs; and since 1.20.5 by its own scale as well. */
    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Turned {
        void setupRotations(LivingEntity entity, PoseStack pose, float bob, float bodyYaw, float partialTick);

        static void setupRotations(Turned renderer, LivingEntityRenderState state, PoseStack pose, float bodyYaw,
                float scale) {
            within(state, renderer, () -> renderer.setupRotations((LivingEntity) entity(state), pose,
                    state.ageInTicks, bodyYaw, LegacyRenderers.partialTick(state)));
        }
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface TurnedAndScaled {
        void setupRotations(LivingEntity entity, PoseStack pose, float bob, float bodyYaw, float partialTick,
                float scale);

        static void setupRotations(TurnedAndScaled renderer, LivingEntityRenderState state, PoseStack pose,
                float bodyYaw, float scale) {
            within(state, renderer, () -> renderer.setupRotations((LivingEntity) entity(state), pose,
                    state.ageInTicks, bodyYaw, LegacyRenderers.partialTick(state), scale));
        }
    }

    @Instead(value = LIVING + "setupRotations", kind = Instead.Kind.SUPER)
    public static void turnAbove(LivingEntityRenderer renderer, LivingEntity entity, PoseStack pose, float bob,
            float bodyYaw, float partialTick) {
        turnAbove(renderer, entity, pose, bob, bodyYaw, partialTick, entity.getScale());
    }

    @Instead(value = LIVING + "setupRotations", kind = Instead.Kind.SUPER)
    public static void turnAbove(LivingEntityRenderer renderer, LivingEntity entity, PoseStack pose, float bob,
            float bodyYaw, float partialTick, float scale) {
        Above.call(renderer, "setupRotations", MethodType.methodType(void.class, LivingEntityRenderState.class,
                PoseStack.class, float.class, float.class), state(renderer, entity), pose, bodyYaw, scale);
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Bobbing {
        float getBob(LivingEntity entity, float partialTick);
    }

    @Instead(value = LIVING + "getBob", kind = Instead.Kind.SUPER)
    public static float bobAbove(LivingEntityRenderer renderer, LivingEntity entity, float partialTick) {
        return entity.tickCount + partialTick;
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Falling {
        float getFlipDegrees(LivingEntity entity);

        static float getFlipDegrees(Falling renderer) {
            LegacyRenderers.Scene scene = LegacyRenderers.scene();
            return scene != null && entity(scene.state()) instanceof LivingEntity entity
                    ? renderer.getFlipDegrees(entity) : 90;
        }
    }

    @Instead(value = LIVING + "getFlipDegrees", kind = Instead.Kind.SUPER)
    public static float flipAbove(LivingEntityRenderer renderer, LivingEntity entity) {
        return Above.<Float>call(renderer, "getFlipDegrees", MethodType.methodType(float.class));
    }

    @Overridden("net/minecraft/client/renderer/entity/LivingEntityRenderer")
    public interface Shaking {
        boolean isShaking(LivingEntity entity);

        static boolean isShaking(Shaking renderer, LivingEntityRenderState state) {
            return renderer.isShaking((LivingEntity) entity(state));
        }
    }

    @Instead(value = LIVING + "isShaking", kind = Instead.Kind.SUPER)
    public static boolean isShakingAbove(LivingEntityRenderer renderer, LivingEntity entity) {
        return Above.<Boolean>call(renderer, "isShaking", MethodType.methodType(boolean.class,
                LivingEntityRenderState.class), state(renderer, entity));
    }

    @Overridden("net/minecraft/client/renderer/entity/EntityRenderer")
    public interface Placed {
        Vec3 getRenderOffset(Entity entity, float partialTick);

        static Vec3 getRenderOffset(Placed renderer, EntityRenderState state) {
            return renderer.getRenderOffset(entity(state), LegacyRenderers.partialTick(state));
        }
    }

    @Instead(value = RENDERER + "getRenderOffset", kind = Instead.Kind.SUPER)
    public static Vec3 offsetAbove(EntityRenderer renderer, Entity entity, float partialTick) {
        return Above.call(renderer, "getRenderOffset", MethodType.methodType(Vec3.class, EntityRenderState.class),
                state(renderer, entity));
    }

    @Overridden("net/minecraft/client/renderer/entity/EntityRenderer")
    public interface Shadowed {
        float getShadowRadius(Entity entity);

        static float getShadowRadius(Shadowed renderer, EntityRenderState state) {
            return renderer.getShadowRadius(entity(state));
        }
    }

    @Instead(value = RENDERER + "getShadowRadius", kind = Instead.Kind.SUPER)
    public static float shadowAbove(EntityRenderer renderer, Entity entity) {
        return Hidden.<Float>read(EntityRenderer.class, "shadowRadius", renderer)
                * (entity instanceof LivingEntity living ? living.getScale() : 1);
    }

    /** Runs old code with what is drawn at hand, and goes on without it when it fails. */
    static void within(EntityRenderState state, Object who, Runnable code) {
        LegacyRenderers.Scene now = LegacyRenderers.scene();
        LegacyRenderers.Scene before = LegacyRenderers.enter(state, now == null ? null : now.collector(),
                now == null ? null : now.camera());

        try {
            code.run();
        } catch (Throwable e) {
            LegacyRenderers.failed(who, e);
        } finally {
            LegacyRenderers.leave(before);
        }
    }

    // ------------------------------------------------------------- whether and name

    @Overridden("net/minecraft/client/renderer/entity/EntityRenderer")
    public interface Shown {
        boolean shouldRender(Entity entity, Frustum seen, double x, double y, double z);

        static boolean shouldRender(Shown renderer, Entity entity, Frustum seen, double x, double y, double z,
                float partialTick) {
            return renderer.shouldRender(entity, seen, x, y, z);
        }
    }

    @Instead(value = RENDERER + "shouldRender", kind = Instead.Kind.SUPER)
    public static boolean shouldRenderAbove(EntityRenderer renderer, Entity entity, Frustum seen, double x, double y,
            double z) {
        return Above.<Boolean>call(renderer, "shouldRender", MethodType.methodType(boolean.class, Entity.class,
                Frustum.class, double.class, double.class, double.class, float.class), entity, seen, x, y, z,
                partialTick());
    }

    @Instead(RENDERER + "shouldRender")
    public static boolean shouldRender(EntityRenderer renderer, Entity entity, Frustum seen, double x, double y,
            double z) {
        return renderer.shouldRender(entity, seen, x, y, z, partialTick());
    }

    @Overridden("net/minecraft/client/renderer/entity/EntityRenderer")
    public interface Named {
        boolean shouldShowName(Entity entity);

        static boolean shouldShowName(Named renderer, Entity entity, double distance) {
            return renderer.shouldShowName(entity);
        }
    }

    @Instead(value = RENDERER + "shouldShowName", kind = Instead.Kind.SUPER)
    public static boolean shouldShowNameAbove(EntityRenderer renderer, Entity entity) {
        return Above.<Boolean>call(renderer, "shouldShowName", MethodType.methodType(boolean.class, Entity.class,
                double.class), entity, Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(entity));
    }

    @Instead(value = RENDERER + "renderNameTag", kind = Instead.Kind.SUPER)
    public static void nameAbove(EntityRenderer renderer, Entity entity, Component name, PoseStack pose,
            MultiBufferSource buffers, int light) {
        name(renderer, entity, name, pose, buffers, light, partialTick());
    }

    @Instead(value = RENDERER + "renderNameTag", kind = Instead.Kind.SUPER)
    public static void nameAbove(EntityRenderer renderer, Entity entity, Component name, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick) {
        name(renderer, entity, name, pose, buffers, light, partialTick);
    }

    @Instead(RENDERER + "renderNameTag")
    public static void name(EntityRenderer renderer, Entity entity, Component name, PoseStack pose,
            MultiBufferSource buffers, int light) {
        name(renderer, entity, name, pose, buffers, light, partialTick());
    }

    @Instead(RENDERER + "renderNameTag")
    public static void name(EntityRenderer renderer, Entity entity, Component name, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick) {
        OrderedSubmitNodeCollector collector = collector();

        if (collector != null) {
            collector.submitNameTag(pose, state(renderer, entity).nameTagAttachment, 0, name, !entity.isDiscrete(),
                    light, camera());
        }
    }

    @Instead(LIVING + "getAttackAnim")
    public static float swing(LivingEntityRenderer renderer, LivingEntity entity, float partialTick) {
        return entity.getSwingAnimation(partialTick);
    }

    @Instead(value = LIVING + "getAttackAnim", kind = Instead.Kind.SUPER)
    public static float swingAbove(LivingEntityRenderer renderer, LivingEntity entity, float partialTick) {
        return entity.getSwingAnimation(partialTick);
    }

    @Instead("net/minecraft/world/entity/LivingEntity.getAttackAnim")
    public static float swing(LivingEntity entity, float partialTick) {
        return entity.getSwingAnimation(partialTick);
    }

    @Instead(value = "net/minecraft/client/player/LocalPlayer.clientLevel", kind = Instead.Kind.READ)
    public static net.minecraft.client.multiplayer.ClientLevel level(net.minecraft.client.player.LocalPlayer player) {
        return (net.minecraft.client.multiplayer.ClientLevel) player.level();
    }

    /** The model a renderer draws, for what is written against the model's own class. */
    static Model<?> model(EntityRenderer renderer) {
        return renderer instanceof LivingEntityRenderer living ? living.getModel() : null;
    }
}
