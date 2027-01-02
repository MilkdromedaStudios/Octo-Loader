package octo.game.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import octo.game.Hidden;
import org.joml.Quaternionf;
import studios.milkdromeda.octo.bridge.RecordAdapter;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Particles as mods wrote them.
 *
 * <p>One had a render type, which set up what its kind was drawn with, and
 * drew itself into a buffer. Every particle that is a picture hands the game
 * its corners now, and a render type is a name. A mod's that only said which
 * sheet its picture is on is one of the game's quads; one that draws itself,
 * or is drawn by a type of the mod's, is drawn here, its own way.
 */
public final class OldParticles {
    private static final OctoLog LOG = OctoLog.of(OldParticles.class);
    private static final String TYPE = "net/minecraft/client/particle/ParticleRenderType.";
    private static final String ENGINE = "net/minecraft/client/particle/ParticleEngine.";
    private static final String PARTICLE = "net/minecraft/client/particle/Particle.";

    /** Those that are drawn by what the mod wrote for them. */
    static final ParticleRenderType OWN = new ParticleRenderType("octo:own", "O");

    private static final ParticleRenderType TERRAIN = new ParticleRenderType("TERRAIN_SHEET", "T");
    private static final ParticleRenderType OPAQUE = new ParticleRenderType("PARTICLE_SHEET_OPAQUE", "P");
    private static final ParticleRenderType TRANSLUCENT = new ParticleRenderType("PARTICLE_SHEET_TRANSLUCENT", "R");
    private static final ParticleRenderType LIT = new ParticleRenderType("PARTICLE_SHEET_LIT", "L");
    private static final ParticleRenderType CUSTOM = new ParticleRenderType("CUSTOM", "C");

    private static final Set<Object> FAILED = ConcurrentHashMap.newKeySet();

    /** What a particle's class has of the old methods, each {@code null} where it has not. */
    private record Written(Method type, Method render, boolean mod) {
    }

    private static final ClassValue<Written> WRITTEN = new ClassValue<>() {
        @Override
        protected Written computeValue(Class<?> type) {
            Method render = own(type, "render", VertexConsumer.class, Camera.class, float.class);

            // What it is called from 1.21.9 on, which is what an older one is renamed to.
            return new Written(own(type, "getRenderType"), render != null ? render
                    : own(type, "extract", VertexConsumer.class, Camera.class, float.class),
                    !type.getName().startsWith("net.minecraft."));
        }
    };

    private OldParticles() {
    }

    private static Method own(Class<?> type, String name, Class<?>... parameters) {
        for (Class<?> at = type; at != null && !at.getName().startsWith("net.minecraft."); at = at.getSuperclass()) {
            try {
                Method method = at.getDeclaredMethod(name, parameters);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException e) {
                // Further up, or not at all.
            }
        }

        return null;
    }

    // ------------------------------------------------------------ render types

    @Instead(value = TYPE + "TERRAIN_SHEET", kind = Instead.Kind.READ)
    public static ParticleRenderType terrain() {
        return TERRAIN;
    }

    @Instead(value = TYPE + "PARTICLE_SHEET_OPAQUE", kind = Instead.Kind.READ)
    public static ParticleRenderType opaque() {
        return OPAQUE;
    }

    @Instead(value = TYPE + "PARTICLE_SHEET_TRANSLUCENT", kind = Instead.Kind.READ)
    public static ParticleRenderType translucent() {
        return TRANSLUCENT;
    }

    @Instead(value = TYPE + "PARTICLE_SHEET_LIT", kind = Instead.Kind.READ)
    public static ParticleRenderType lit() {
        return LIT;
    }

    @Instead(value = TYPE + "CUSTOM", kind = Instead.Kind.READ)
    public static ParticleRenderType custom() {
        return CUSTOM;
    }

    @Instead(PARTICLE + "getRenderType")
    public static ParticleRenderType renderType(Particle particle) {
        Method method = WRITTEN.get(particle.getClass()).type;

        if (method != null) {
            return (ParticleRenderType) RecordAdapter.adapt(call(method, particle), ParticleRenderType.class);
        }

        return particle instanceof SingleQuadParticle ? TRANSLUCENT : particle.getGroup();
    }

    /** Where the game keeps an older particle, or {@code null} for what it would say itself. */
    @Asks("net/minecraft/client/particle/SingleQuadParticle.getGroup()"
            + "Lnet/minecraft/client/particle/ParticleRenderType;")
    public static ParticleRenderType group(SingleQuadParticle particle) {
        return group((Particle) particle);
    }

    static ParticleRenderType group(Particle particle) {
        Written written = WRITTEN.get(particle.getClass());

        if (written.type == null && written.render == null) {
            return null;
        }

        ParticleRenderType type = written.type == null ? null : renderType(particle);

        if (type == ParticleRenderType.NO_RENDER) {
            return type;
        }

        return written.render != null || type == CUSTOM || RecordAdapter.source(type) != null ? OWN : null;
    }

    /** The game's sheet for a picture, and whether what is behind shows through it. */
    public static SingleQuadParticle.Layer layer(Particle particle, TextureAtlasSprite sprite) {
        SingleQuadParticle.Layer fit = SingleQuadParticle.Layer.bySprite(sprite);
        ParticleRenderType type = WRITTEN.get(particle.getClass()).type == null ? TRANSLUCENT : renderType(particle);

        if (type != TRANSLUCENT && type != TERRAIN || fit.translucent()) {
            return fit;
        }

        return fit == SingleQuadParticle.Layer.OPAQUE_TERRAIN ? SingleQuadParticle.Layer.TRANSLUCENT_TERRAIN
                : fit == SingleQuadParticle.Layer.OPAQUE_ITEMS ? SingleQuadParticle.Layer.TRANSLUCENT_ITEMS
                : SingleQuadParticle.Layer.TRANSLUCENT;
    }

    public static TextureAtlasSprite missing() {
        return Minecraft.getInstance().getAtlasManager()
                .getAtlasOrThrow(net.minecraft.data.AtlasIds.PARTICLES).missingSprite();
    }

    // ---------------------------------------------------------------- drawing

    /** A particle's corners, written where a mod draws them. */
    private static final class Into extends QuadParticleRenderState {
        private final VertexConsumer out;

        private Into(VertexConsumer out) {
            this.out = out;
        }

        @Override
        public void add(SingleQuadParticle.Layer layer, float x, float y, float z, float xRot, float yRot, float zRot,
                float wRot, float scale, float u0, float u1, float v0, float v1, int color, int light) {
            renderRotatedQuad(out, x, y, z, xRot, yRot, zRot, wRot, scale, u0, u1, v0, v1, color, light);
        }
    }

    public static QuadParticleRenderState into(VertexConsumer out) {
        return new Into(out);
    }

    /** What a particle that is a picture drew. */
    @Instead(value = { PARTICLE + "render", PARTICLE + "extract" }, kind = Instead.Kind.SUPER)
    public static void quad(Particle particle, VertexConsumer out, Camera camera, float partial) {
        if (particle instanceof SingleQuadParticle quad && out != null) {
            quad.extract(into(out), camera, partial);
        }
    }

    @Instead({ PARTICLE + "render", PARTICLE + "extract" })
    public static void render(Particle particle, VertexConsumer out, Camera camera, float partial) {
        Method method = WRITTEN.get(particle.getClass()).render;

        if (method != null) {
            call(method, particle, out, camera, partial);
        } else {
            quad(particle, out, camera, partial);
        }
    }

    @Instead("net/minecraft/client/particle/SingleQuadParticle.renderRotatedQuad")
    public static void rotated(SingleQuadParticle particle, VertexConsumer out, Camera camera, Quaternionf rotation,
            float partial) {
        Hidden.call(SingleQuadParticle.class, "extractRotatedQuad", particle, into(out), camera, rotation, partial);
    }

    @Instead("net/minecraft/client/particle/SingleQuadParticle.renderRotatedQuad")
    public static void rotated(SingleQuadParticle particle, VertexConsumer out, Quaternionf rotation, float x,
            float y, float z, float partial) {
        Hidden.call(SingleQuadParticle.class, "extractRotatedQuad", particle, into(out), rotation, x, y, z, partial);
    }

    /** What a type set up: a mod's own does it still, one of the game's is done here. */
    @Instead(TYPE + "begin")
    public static BufferBuilder begin(ParticleRenderType type, Tesselator tesselator, TextureManager textures) {
        Object source = RecordAdapter.source(type);

        if (source != null) {
            Method now = own(source.getClass(), "begin", Tesselator.class, TextureManager.class);

            if (now != null) {
                return (BufferBuilder) call(now, source, tesselator, textures);
            }

            BufferBuilder builder = tesselator.getBuilder();
            Method before = own(source.getClass(), "begin", BufferBuilder.class, TextureManager.class);

            if (before != null) {
                call(before, source, builder, textures);
                return builder;
            }
        }

        if (type == CUSTOM || type == ParticleRenderType.NO_RENDER) {
            return null;
        }

        sheet(type);
        return tesselator.begin(VertexFormat$Mode.QUADS, DefaultVertexFormat.PARTICLE);
    }

    @Instead(TYPE + "begin")
    public static void begin(ParticleRenderType type, BufferBuilder builder, TextureManager textures) {
        Object source = RecordAdapter.source(type);
        Method own = source == null ? null : own(source.getClass(), "begin", BufferBuilder.class,
                TextureManager.class);

        if (own != null) {
            call(own, source, builder, textures);
        } else if (type != CUSTOM && type != ParticleRenderType.NO_RENDER) {
            sheet(type);

            if (builder instanceof KeptBuilder kept) {
                kept.begin(VertexFormat$Mode.QUADS, DefaultVertexFormat.PARTICLE);
            }
        }
    }

    @Instead(TYPE + "end")
    public static void end(ParticleRenderType type, Tesselator tesselator) {
        Object source = RecordAdapter.source(type);
        Method own = source == null ? null : own(source.getClass(), "end", Tesselator.class);

        if (own != null) {
            call(own, source, tesselator);
        } else if (type != CUSTOM && type != ParticleRenderType.NO_RENDER) {
            tesselator.end();
        }
    }

    private static void sheet(ParticleRenderType type) {
        OldState.setShader(OldShaders::particle);
        OldState.setShaderTexture(0, type == TERRAIN ? TextureAtlas.LOCATION_BLOCKS : TextureAtlas.LOCATION_PARTICLES);
        OldState.enableDepthTest();
        OldState.depthMask(true);

        if (type == TERRAIN || type == TRANSLUCENT) {
            OldState.enableBlend();
            OldState.defaultBlendFunc();
        } else {
            OldState.disableBlend();
        }
    }

    /** Those a mod draws, kept together by their type and drawn one type after another. */
    private static final class Drawn extends ParticleGroup<Particle> {
        private Drawn(ParticleEngine engine) {
            super(engine);
        }

        @Override
        public ParticleGroupRenderState extractRenderState(Frustum frustum, Camera camera, float partial) {
            Map<ParticleRenderType, List<Particle>> byType = new LinkedHashMap<>();

            for (Particle particle : particles) {
                if (frustum.isVisible(particle.getBoundingBox().inflate(0.5))
                        && !FAILED.contains(particle.getClass())) {
                    byType.computeIfAbsent(renderType(particle), type -> new ArrayList<>()).add(particle);
                }
            }

            return new ParticleGroupRenderState() {
                @Override
                public void submit(SubmitNodeCollector nodes, CameraRenderState seen) {
                    if (!byType.isEmpty()) {
                        Recorded.drawing(seen, nodes, kept -> {
                            byType.forEach((type, all) -> OldState.of(() -> draw(type, all, camera, partial)));
                            return null;
                        });
                    }
                }
            };
        }
    }

    private static void draw(ParticleRenderType type, List<Particle> all, Camera camera, float partial) {
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder;

        try {
            builder = begin(type, tesselator, Minecraft.getInstance().getTextureManager());
        } catch (Throwable e) {
            failed(type, e);
            return;
        }

        for (Particle particle : all) {
            try {
                render(particle, builder == null ? new KeptBuilder() : builder, camera, partial);
            } catch (Throwable e) {
                failed(particle.getClass(), e);
            }
        }

        Object source = RecordAdapter.source(type);

        if (source != null && own(source.getClass(), "end", Tesselator.class) != null) {
            end(type, tesselator);
        } else if (builder != null) {
            MeshData mesh = builder.build();

            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        }
    }

    @Asks("net/minecraft/client/particle/ParticleEngine.createParticleGroup(Lnet/minecraft/client/particle/"
            + "ParticleRenderType;)Lnet/minecraft/client/particle/ParticleGroup;")
    public static ParticleGroup<?> made(ParticleEngine engine, ParticleRenderType type) {
        return type == OWN ? new Drawn(engine) : null;
    }

    @Asks(value = "net/minecraft/client/particle/ParticleEngine.extract(Lnet/minecraft/client/renderer/state/level/"
            + "ParticlesRenderState;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/Camera;F)V",
            after = true)
    public static void extracted(ParticleEngine engine, ParticlesRenderState state, Frustum frustum, Camera camera,
            float partial) {
        Map<ParticleRenderType, ParticleGroup<?>> groups = Hidden.read(ParticleEngine.class, "particles", engine);
        ParticleGroup<?> own = groups.get(OWN);

        if (own != null && !own.isEmpty()) {
            state.add(own.extractRenderState(frustum, camera, partial));
        }
    }

    // ----------------------------------------------------------------- failing

    /** One of a mod's that fails is gone, and the game goes on. */
    @Asks("net/minecraft/client/particle/ParticleGroup.tickParticle(Lnet/minecraft/client/particle/Particle;)V")
    public static Object ticked(ParticleGroup<?> group, Particle particle) {
        if (!WRITTEN.get(particle.getClass()).mod) {
            return null;
        }

        try {
            particle.tick();
        } catch (Throwable e) {
            failed(particle.getClass(), e);
            particle.remove();
        }

        return particle;
    }

    private static void failed(Object what, Throwable e) {
        Failures.rethrowIfFatal(e);

        if (FAILED.add(what)) {
            LOG.warn("{} could not be drawn or moved as a particle: {}", what, Failures.describe(Failures.unwrap(e)));
            OctoLog.detail(Failures.unwrap(e));
        }
    }

    private static Object call(Method method, Object of, Object... arguments) {
        try {
            return method.invoke(of, arguments);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw sneak(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneak(Throwable e) throws E {
        throw (E) e;
    }

    // --------------------------------------------------------------- providers

    /** A mod's provider, which may fail without the game doing so. */
    private record Guarded(ParticleProvider<ParticleOptions> provider) implements ParticleProvider<ParticleOptions> {
        @Override
        public Particle createParticle(ParticleOptions options, ClientLevel level, double x, double y, double z,
                double xa, double ya, double za, RandomSource random) {
            if (FAILED.contains(provider)) {
                return null;
            }

            try {
                return provider.createParticle(options, level, x, y, z, xa, ya, za, random);
            } catch (Throwable e) {
                failed(provider, e);
                return null;
            }
        }
    }

    @SuppressWarnings("unchecked")
    static ParticleProvider<?> guarded(ParticleProvider<?> provider) {
        return provider == null || provider instanceof Guarded ? provider
                : new Guarded((ParticleProvider<ParticleOptions>) provider);
    }

    @Instead("net/minecraft/client/particle/ParticleProvider.createParticle")
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static Particle create(ParticleProvider provider, ParticleOptions options, ClientLevel level, double x,
            double y, double z, double xa, double ya, double za) {
        return provider.createParticle(options, level, x, y, z, xa, ya, za, level.getRandom());
    }

    @Instead(ENGINE + "register")
    public static void register(ParticleEngine engine, ParticleType<?> type, ParticleProvider<?> provider) {
        ClientContents.particle(null, type, provider);
    }

    @Instead(value = ENGINE + "register", descriptor = "(Lnet/minecraft/client/particle/ParticleEngine;"
            + "Lnet/minecraft/core/particles/ParticleType;"
            + "Lnet/minecraft/client/particle/ParticleEngine$SpriteParticleRegistration;)V")
    public static void registerSprites(ParticleEngine engine, ParticleType<?> type, Object provider) {
        ClientContents.spriteParticle(null, type, provider);
    }

    /** One that makes the particle without its picture, which is picked for it. */
    @Instead(ENGINE + "register")
    public static void registerSprite(ParticleEngine engine, ParticleType<?> type, ParticleProvider.Sprite<?> made) {
        ClientContents.sprites(type, sprites -> new Picked(made, sprites));
    }

    private record Picked(ParticleProvider.Sprite<?> made, SpriteSet sprites)
            implements ParticleProvider<ParticleOptions> {
        @Override
        @SuppressWarnings({ "unchecked", "rawtypes" })
        public Particle createParticle(ParticleOptions options, ClientLevel level, double x, double y, double z,
                double xa, double ya, double za, RandomSource random) {
            SingleQuadParticle particle = ((ParticleProvider.Sprite) made).createParticle(options, level, x, y, z,
                    xa, ya, za, random);

            if (particle != null) {
                Hidden.call(SingleQuadParticle.class, "setSprite", particle, sprites.get(random));
            }

            return particle;
        }
    }

    /** What the engine kept them in, by their names. */
    @Instead(value = ENGINE + "providers", kind = Instead.Kind.READ)
    public static Map<Identifier, ParticleProvider<?>> providers(ParticleEngine engine) {
        Map<Identifier, ParticleProvider<?>> out = new LinkedHashMap<>();
        BuiltInClientRegistries.PARTICLE_PROVIDER.entrySet()
                .forEach(entry -> out.put(entry.getKey().identifier(), entry.getValue()));
        return out;
    }

    // ------------------------------------------------------------------ blocks

    @Instead(ENGINE + "destroy")
    public static void destroy(ParticleEngine engine, BlockPos pos, BlockState state) {
        ClientLevel level = Minecraft.getInstance().level;

        if (level != null) {
            level.addDestroyBlockEffect(pos, state);
        }
    }

    @Instead(ENGINE + "crack")
    public static void crack(ParticleEngine engine, BlockPos pos, Direction side) {
        ClientLevel level = Minecraft.getInstance().level;

        if (level != null) {
            level.addBreakingBlockEffects(pos, side, false);
        }
    }
}
