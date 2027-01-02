package octo.game.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.pipeline.variant.TextRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderType$CompositeState;
import net.minecraft.client.renderer.rendertype.RenderType$OutlineProperty;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import octo.game.Hidden;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Render types mods put together themselves, from a shader, a texture and the
 * state to draw with.
 *
 * <p>The game draws with pipelines now, each made once of a compiled shader
 * and all of that state. So what the pieces set is read once, and the
 * pipeline is the game's own nearest to the shader they name, with their
 * blending, depth test, faces and masks in place of its own. A mod's own
 * shader is drawn as what its vertices are made of: one for entities as the
 * game draws an entity.
 */
public final class OldTypes {
    private static final Logger LOG = LoggerFactory.getLogger("octo");
    private static final String TYPE = "net/minecraft/client/renderer/rendertype/RenderType.";

    /** What a pipeline is made from: the shader's family, and the state set. */
    private record Look(String kind, String shader, BlendFunction blend, boolean cull, int depth, boolean depthWrite,
            boolean color, boolean alpha, boolean lightmap, boolean overlay, boolean matrix, boolean raised,
            PrimitiveTopology topology) {
    }

    private record Made(OldState.Values values, VertexFormat format, VertexFormat$Mode mode) {
    }

    private record Drawn(Look look, Identifier texture) {
    }

    private record Changed(RenderType type, BlendFunction blend, boolean cull, int depth, boolean depthWrite,
            boolean color, boolean alpha) {
    }

    private static final Map<RenderType, Made> MADE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Look, RenderPipeline> PIPELINES = new ConcurrentHashMap<>();
    private static final Map<Drawn, RenderType> DRAWN = new ConcurrentHashMap<>();
    private static final Map<Changed, RenderType> CHANGED = new ConcurrentHashMap<>();

    private OldTypes() {
    }

    // ---------------------------------------------------------- made by a mod

    @Instead(TYPE + "create")
    public static RenderType create(String name, VertexFormat format, VertexFormat$Mode mode, int size,
            RenderType$CompositeState state) {
        return create(name, format, mode, size, false, false, state);
    }

    @Instead(TYPE + "create")
    public static RenderType create(String name, VertexFormat format, VertexFormat$Mode mode, int size,
            boolean crumbling, boolean sorted, RenderType$CompositeState state) {
        OldState.Values values = OldState.of(() -> state.octo$pieces().forEach(OldTypes::set));
        boolean raised = false;
        LayeringTransform layering = LayeringTransform.NO_LAYERING;
        RenderStateShard texturing = null;

        for (RenderStateShard piece : state.octo$pieces()) {
            if (piece instanceof RenderStateShard.LayeringStateShard) {
                String called = String.valueOf(piece);
                raised = called.contains("polygon_offset");
                layering = called.contains("view_offset") ? LayeringTransform.VIEW_OFFSET_Z_LAYERING : layering;
            } else if (piece instanceof RenderStateShard.TexturingStateShard && values.textureMatrix != null) {
                texturing = piece;
            }
        }

        String shader = values.shaderName();
        String kind = kind(shader.isEmpty() ? name : shader, format, mode);
        Look look = look(kind, shader.isEmpty() ? name : shader, values, texturing != null, raised,
                KeptMesh.topology(mode));
        RenderSetup.RenderSetupBuilder setup = setup(pipeline(look), values.texture).setLayeringTransform(layering);

        if (texturing != null) {
            RenderStateShard moving = texturing;
            setup.setTextureTransform(new TextureTransform("octo", () -> {
                Matrix4f matrix = OldState.of(() -> set(moving)).textureMatrix;
                return matrix == null ? new Matrix4f() : matrix;
            }));
        }

        if (crumbling) {
            setup.affectsCrumbling();
        }

        if (sorted) {
            setup.sortOnUpload();
        }

        if (state.octo$outline() == RenderType$OutlineProperty.AFFECTS_OUTLINE && values.texture != null) {
            setup.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
        }

        RenderType type = Hidden.call(RenderType.class, "create", null, name, setup.createRenderSetup());
        MADE.put(type, new Made(values, format, mode));
        return type;
    }

    /** Sets what one piece sets, in the state kept for it. */
    private static void set(RenderStateShard piece) {
        // These move what is drawn or say what it is drawn to, which a pipeline does not.
        if (piece instanceof RenderStateShard.LayeringStateShard || piece instanceof RenderStateShard.OutputStateShard
                || piece instanceof RenderStateShard.LineStateShard) {
            return;
        }

        if (piece instanceof RenderStateShard.EmptyTextureStateShard texture) {
            // Asked for rather than set: setting one loads it.
            Optional<Identifier> id = texture.cutoutTexture();

            if (id.isPresent()) {
                OldState.setShaderTexture(0, id.get());
                return;
            }
        }

        if (piece instanceof RenderStateShard.DepthTestStateShard) {
            // One that tests nothing sets nothing.
            OldState.disableDepthTest();
        }

        try {
            piece.setupRenderState();
        } catch (RuntimeException | LinkageError e) {
            LOG.debug("an old render type's {} could not be read", piece, e);
        }
    }

    // ------------------------------------------------------------- what it is

    private static String kind(String shader, VertexFormat format, VertexFormat$Mode mode) {
        for (String own : List.of("end_portal", "end_gateway", "lightning", "leash", "crumbling", "beacon_beam",
                "water_mask")) {
            if (shader.contains(own)) {
                return own;
            }
        }

        boolean lines = mode == VertexFormat$Mode.LINES || mode == VertexFormat$Mode.LINE_STRIP;

        if (lines || shader.equals("rendertype_lines")) {
            return "lines";
        }

        if (format == DefaultVertexFormat.PARTICLE || shader.equals("particle")) {
            return "particle";
        }

        if (has(format, "UV1") || shader.startsWith("rendertype_entity") || shader.startsWith("rendertype_item_entity")
                || shader.startsWith("rendertype_armor_c") || shader.startsWith("rendertype_eyes")
                || shader.startsWith("rendertype_energy")) {
            return "entity";
        }

        if (format == DefaultVertexFormat.BLOCK || shader.startsWith("rendertype_solid")
                || shader.startsWith("rendertype_cutout") || shader.startsWith("rendertype_translucent")
                || shader.startsWith("rendertype_tripwire")) {
            return "block";
        }

        return has(format, "UV0") ? "textured" : "plain";
    }

    private static boolean has(VertexFormat format, String element) {
        return format != null && format.contains(element);
    }

    private static Look look(String kind, String shader, OldState.Values values, boolean matrix, boolean raised,
            PrimitiveTopology topology) {
        return new Look(kind, shader, values.blending(), values.cull, values.depthTest ? values.depthFunction : 0,
                values.depthWrite, values.colorWrite, values.alphaWrite, values.lightmap, values.overlay, matrix,
                raised, topology);
    }

    private static RenderPipeline pipeline(Look look) {
        RenderPipeline known = PIPELINES.get(look);

        if (known == null) {
            known = look.kind().equals("entity") ? entity(look)
                    : copy(nearest(look), look.blend(), look.cull(), depth(look), mask(look.color(), look.alpha()),
                            look.topology());
            PIPELINES.put(look, known);
        }

        return known;
    }

    private static RenderPipeline entity(Look look) {
        String shader = look.shader();
        boolean glows = shader.contains("emissive") || shader.contains("eyes") || shader.contains("energy_swirl")
                || shader.contains("glow") || !look.lightmap();
        boolean flat = shader.contains("eyes") || shader.contains("energy_swirl");
        EntityRenderPipelineVariant variant = new EntityRenderPipelineVariant("octo_" + PIPELINES.size() + "_"
                + shader.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]", "_"), colors(look.blend(),
                        mask(look.color(), look.alpha())), depth(look),
                flat ? EntityRenderPipelineVariant.Lighting.NONE : look.cull()
                        ? EntityRenderPipelineVariant.Lighting.DEFAULT : EntityRenderPipelineVariant.Lighting.PER_FACE,
                false, look.overlay(), !shader.contains("solid") && !flat, look.cull(), false, glows, look.matrix(),
                false, false);
        RenderPipeline made = RenderPipelines.entity(new RenderPipelines.EntityParameters(variant, null));
        return look.topology() == made.getPrimitiveTopology() ? made
                : copy(made, look.blend(), look.cull(), depth(look), mask(look.color(), look.alpha()),
                        look.topology());
    }

    /** One of the game's own that takes the same vertices and draws them much the same way. */
    private static RenderPipeline nearest(Look look) {
        if (look.kind().equals("particle")) {
            return SingleQuadParticle.Layer.TRANSLUCENT.pipelineProvider().apply(null);
        }

        return pipeline(switch (look.kind()) {
            case "end_portal" -> RenderTypes.endPortal();
            case "end_gateway" -> RenderTypes.endGateway();
            case "lightning" -> RenderTypes.lightning();
            case "leash" -> RenderTypes.leash();
            case "crumbling" -> RenderTypes.crumbling(TextureAtlas.LOCATION_BLOCKS);
            case "beacon_beam" -> RenderTypes.beaconBeam(TextureAtlas.LOCATION_BLOCKS, look.blend() != null);
            case "water_mask" -> RenderTypes.waterMask();
            case "lines" -> RenderTypes.lines();
            case "block" -> look.blend() != null ? RenderTypes.translucentMovingBlock()
                    : look.shader().contains("solid") ? RenderTypes.solidMovingBlock()
                    : RenderTypes.cutoutMovingBlock();
            case "textured" -> RenderTypes.text(TextureAtlas.LOCATION_BLOCKS);
            default -> RenderTypes.debugQuads();
        });
    }

    private static RenderPipeline pipeline(RenderType type) {
        return Hidden.read(RenderType.class, "nonOitPipeline", type);
    }

    private static int mask(boolean color, boolean alpha) {
        return (color ? ColorTargetState.WRITE_COLOR : 0) | (alpha ? ColorTargetState.WRITE_ALPHA : 0);
    }

    private static ColorTargetState colors(BlendFunction blend, int mask) {
        return new ColorTargetState(Optional.ofNullable(blend), mask);
    }

    private static DepthStencilState depth(Look look) {
        return depth(look.depth(), look.depthWrite(), look.raised() ? 1 : 0, look.raised() ? 10 : 0);
    }

    /** What is near has the greater depth now, where it had the lesser. */
    private static DepthStencilState depth(int function, boolean write, float scale, float constant) {
        CompareOp test = switch (function) {
            case 0, 519 -> CompareOp.ALWAYS_PASS;
            case 513 -> CompareOp.GREATER_THAN;
            case 514 -> CompareOp.EQUAL;
            case 516 -> CompareOp.LESS_THAN;
            case 518 -> CompareOp.LESS_THAN_OR_EQUAL;
            default -> CompareOp.GREATER_THAN_OR_EQUAL;
        };
        return new DepthStencilState(test, write && function != 0, scale, constant);
    }

    /** A pipeline of the game's with other state around the same shader. */
    private static RenderPipeline copy(RenderPipeline base, BlendFunction blend, boolean cull, DepthStencilState depth,
            int mask, PrimitiveTopology topology) {
        RenderPipeline.Builder out = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("octo", "pipeline/" + base.getLocation().getPath()
                        + "_" + (PIPELINES.size() + CHANGED.size())))
                .withPolygonMode(base.getPolygonMode()).withCull(cull).withDepthStencilState(depth)
                .withPrimitiveTopology(topology).withPushConstantSize(base.pushConstantSize());
        base.getShaders().forEach((kind, id) -> {
            if (kind == ShaderType.VERTEX) {
                out.withVertexShader(id);
            } else {
                out.withFragmentShader(id);
            }
        });
        base.getShaderDefines().flags().forEach(out::withShaderDefine);
        base.getShaderDefines().values().forEach((name, value) -> {
            if (value.matches("-?\\d+")) {
                out.withShaderDefine(name, Integer.parseInt(value));
            } else {
                out.withShaderDefine(name, Float.parseFloat(value));
            }
        });
        base.getBindGroupLayouts().forEach(out::withBindGroupLayout);
        List<VertexFormat> formats = base.getVertexFormatBindings();

        for (int i = 0; i < formats.size(); i++) {
            if (formats.get(i) != null) {
                out.withVertexBinding(i, formats.get(i));
            }
        }

        return out.withColorTargetState(colors(blend, mask)).build();
    }

    // ------------------------------------------------------- what it draws with

    private static RenderSetup.RenderSetupBuilder setup(RenderPipeline pipeline, Identifier texture) {
        RenderSetup.RenderSetupBuilder setup = RenderSetup.nonOitBuilder(pipeline);

        for (BindGroupLayout.UniformDescription asked : BindGroupLayout.flattenUniforms(
                pipeline.getBindGroupLayouts())) {
            switch (asked.name()) {
                case "Sampler0" -> setup.withTexture("Sampler0", texture == null ? white() : texture);
                case "Sampler1" -> setup.useOverlay();
                case "Sampler2" -> setup.useLightmap();
                default -> {
                }
            }
        }

        return setup;
    }

    private static Identifier white;

    /** What is drawn without a texture by a shader that takes one. */
    private static synchronized Identifier white() {
        if (white == null) {
            Identifier id = Identifier.fromNamespaceAndPath("octo", "white");
            NativeImage image = new NativeImage(1, 1, false);
            image.setPixel(0, 0, -1);
            Textures.register(Minecraft.getInstance().getTextureManager(), id,
                    new DynamicTexture(() -> "octo white", image));
            white = id;
        }

        return white;
    }

    // --------------------------------------------------------- drawn directly

    /** The render type that draws with what is set now. */
    static RenderType current(VertexFormat format, VertexFormat$Mode mode) {
        OldState.Values now = OldState.now();

        if (now.type != null) {
            return now.changed ? changed(now.type, now) : now.type;
        }

        return drawn(now, format, mode);
    }

    /** One of the game's own that it has no more: what its vertices are made of, seen through where they are. */
    static RenderType plain(VertexFormat format, VertexFormat$Mode mode) {
        return drawn(OldState.of(() -> {
            OldState.enableBlend();
            OldState.defaultBlendFunc();
            OldState.disableCull();
        }), format, mode);
    }

    private static RenderType drawn(OldState.Values now, VertexFormat format, VertexFormat$Mode mode) {
        String shader = now.shaderName();
        String kind = kind(shader, format, mode);
        Look look = look(kind, shader, now, false, false, quads(mode) ? PrimitiveTopology.QUADS
                : KeptMesh.topology(mode));
        return DRAWN.computeIfAbsent(new Drawn(look, now.texture), key -> Hidden.call(RenderType.class, "create",
                null, "octo_drawn", setup(pipeline(look), key.texture()).createRenderSetup()));
    }

    static boolean quads(VertexFormat$Mode mode) {
        return switch (mode) {
            case QUADS, TRIANGLES, TRIANGLE_STRIP, TRIANGLE_FAN -> true;
            default -> false;
        };
    }

    /** A render type with something set otherwise since it was set up. */
    private static RenderType changed(RenderType type, OldState.Values now) {
        Changed key = new Changed(type, now.blending(), now.cull, now.depthTest ? now.depthFunction : 0,
                now.depthWrite, now.colorWrite, now.alphaWrite);
        return CHANGED.computeIfAbsent(key, made -> {
            RenderPipeline base = pipeline(type);
            RenderPipeline pipeline = copy(base, made.blend(), made.cull(),
                    depth(made.depth(), made.depthWrite(), 0, 0), mask(made.color(), made.alpha()),
                    base.getPrimitiveTopology());
            RenderSetup old = Hidden.read(RenderType.class, "state", type);
            RenderSetup.RenderSetupBuilder setup = setup(pipeline, null)
                    .setLayeringTransform(Hidden.read(RenderSetup.class, "layeringTransform", old))
                    .setTextureTransform(Hidden.read(RenderSetup.class, "textureTransform", old));
            Map<String, Object> textures = Hidden.read(RenderSetup.class, "textures", old);
            textures.forEach((name, binding) -> setup.withTexture(name,
                    Hidden.<Identifier>read(binding.getClass(), "location", binding),
                    Hidden.<Supplier>read(binding.getClass(), "sampler", binding)));
            return Hidden.call(RenderType.class, "create", null, "octo_changed", setup.createRenderSetup());
        });
    }

    /** The texture a render type draws with, or {@code null}. */
    static Identifier texture(RenderType type) {
        Map<String, Object> textures = Hidden.read(RenderSetup.class, "textures",
                Hidden.read(RenderType.class, "state", type));
        Object binding = textures.get("Sampler0");
        return binding == null ? null : Hidden.read(binding.getClass(), "location", binding);
    }

    /** Sets what a render type sets. */
    static void describe(RenderType type, OldState.Values into) {
        RenderPipeline pipeline = pipeline(type);
        into.texture = texture(type);
        into.cull = pipeline.isCull();
        ColorTargetState target = pipeline.getColorTargetStates().isEmpty() ? null
                : pipeline.getColorTargetStates().get(0);

        if (target != null) {
            into.colorWrite = target.writeRed() || target.writeGreen() || target.writeBlue();
            into.alphaWrite = target.writeAlpha();
            target.blendFunction().ifPresent(blend -> {
                into.blend = true;
                into.source = blend.color().sourceFactor();
                into.destination = blend.color().destFactor();
                into.sourceAlpha = blend.alpha().sourceFactor();
                into.destinationAlpha = blend.alpha().destFactor();
            });
        }

        DepthStencilState depth = pipeline.getDepthStencilState();

        if (depth == null) {
            into.depthTest = false;
            into.depthWrite = false;
        } else {
            into.depthWrite = depth.writeDepth();
            into.depthFunction = switch (depth.depthTest()) {
                case GREATER_THAN -> 513;
                case EQUAL -> 514;
                case LESS_THAN -> 516;
                case LESS_THAN_OR_EQUAL -> 518;
                case ALWAYS_PASS -> 519;
                default -> 515;
            };
        }

        Made made = MADE.get(type);
        into.shader = made == null ? OldShaders.named(type.toString()) : made.values().shader;
    }

    // ---------------------------------------------------------- vertex formats

    @Instead(value = "com/mojang/blaze3d/vertex/DefaultVertexFormat.NEW_ENTITY", kind = Instead.Kind.READ)
    public static VertexFormat entityFormat() {
        return DefaultVertexFormat.ENTITY;
    }

    /** The same things said of each vertex, whichever is first. */
    @Instead(value = "com/mojang/blaze3d/vertex/DefaultVertexFormat.POSITION_COLOR_TEX", kind = Instead.Kind.READ)
    public static VertexFormat colorTextureFormat() {
        return DefaultVertexFormat.POSITION_TEX_COLOR;
    }

    @Instead(value = { "com/mojang/blaze3d/vertex/DefaultVertexFormat.BLIT_SCREEN",
            "com/mojang/blaze3d/vertex/DefaultVertexFormat.EMPTY" }, kind = Instead.Kind.READ)
    public static VertexFormat positionFormat() {
        return DefaultVertexFormat.POSITION;
    }

    // --------------------------------------------------------------- asked of it

    @Instead(TYPE + "mode")
    public static VertexFormat$Mode mode(RenderType type) {
        Made made = MADE.get(type);

        if (made != null) {
            return made.mode();
        }

        return switch (type.primitiveTopology()) {
            case LINES -> VertexFormat$Mode.LINES;
            case DEBUG_LINES -> VertexFormat$Mode.DEBUG_LINES;
            case DEBUG_LINE_STRIP -> VertexFormat$Mode.DEBUG_LINE_STRIP;
            case TRIANGLES -> VertexFormat$Mode.TRIANGLES;
            case TRIANGLE_STRIP -> VertexFormat$Mode.TRIANGLE_STRIP;
            case TRIANGLE_FAN -> VertexFormat$Mode.TRIANGLE_FAN;
            default -> VertexFormat$Mode.QUADS;
        };
    }

    @Instead(TYPE + "asOptional")
    public static Optional<RenderType> asOptional(RenderType type) {
        return Optional.of(type);
    }
}
