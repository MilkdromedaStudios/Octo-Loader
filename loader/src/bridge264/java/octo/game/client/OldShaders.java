package octo.game.client;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.backend.opengl.GlProgram;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceProvider;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The shaders mods drew with until 26.x, by name. None is a program on the
 * graphics card: the game compiles shaders as part of a pipeline now, and what
 * is drawn with one of these is drawn with the pipeline nearest to it
 * ({@link OldTypes}).
 */
public final class OldShaders {
    private static final String RENDERER = "net/minecraft/client/renderer/GameRenderer.";
    private static final Map<String, GlProgram> NAMED = new ConcurrentHashMap<>();

    private OldShaders() {
    }

    static GlProgram named(String name) {
        return NAMED.computeIfAbsent(name, made -> Hidden.make(GlProgram.class, 0, made));
    }

    /** What a shader is called, without what namespace it is from; nothing for none. */
    static String name(Object shader) {
        return shader instanceof GlProgram program && program.getDebugLabel() != null
                ? program.getDebugLabel().substring(program.getDebugLabel().lastIndexOf(':') + 1) : "";
    }

    /** A mod's own, whose source the game could not compile. */
    @Instead("com/mojang/renderpearl/backend/opengl/GlProgram.<init>")
    public static GlProgram own(ResourceProvider resources, Identifier id, VertexFormat format) {
        return named(id.toString());
    }

    @Instead("com/mojang/renderpearl/backend/opengl/GlProgram.<init>")
    public static GlProgram own(ResourceProvider resources, String id, VertexFormat format) {
        return named(id);
    }

    @Instead("com/mojang/renderpearl/backend/opengl/GlProgram.getName")
    public static String called(GlProgram program) {
        return program.getDebugLabel();
    }

    @Instead(RENDERER + "getShader")
    public static GlProgram shader(GameRenderer renderer, String name) {
        return named(name);
    }

    @Instead(RENDERER + "getPositionShader")
    public static GlProgram position() {
        return named("position");
    }

    @Instead(RENDERER + "getPositionColorShader")
    public static GlProgram positionColor() {
        return named("position_color");
    }

    @Instead(RENDERER + "getPositionColorTexShader")
    public static GlProgram positionColorTex() {
        return named("position_color_tex");
    }

    @Instead(RENDERER + "getPositionTexShader")
    public static GlProgram positionTex() {
        return named("position_tex");
    }

    @Instead(RENDERER + "getPositionTexColorShader")
    public static GlProgram positionTexColor() {
        return named("position_tex_color");
    }

    @Instead(RENDERER + "getParticleShader")
    public static GlProgram particle() {
        return named("particle");
    }

    @Instead(RENDERER + "getPositionColorLightmapShader")
    public static GlProgram positionColorLightmap() {
        return named("position_color_lightmap");
    }

    @Instead(RENDERER + "getPositionColorTexLightmapShader")
    public static GlProgram positionColorTexLightmap() {
        return named("position_color_tex_lightmap");
    }

    @Instead(RENDERER + "getPositionTexColorNormalShader")
    public static GlProgram positionTexColorNormal() {
        return named("position_tex_color_normal");
    }

    @Instead(RENDERER + "getPositionTexLightmapColorShader")
    public static GlProgram positionTexLightmapColor() {
        return named("position_tex_lightmap_color");
    }

    @Instead(RENDERER + "getRendertypeSolidShader")
    public static GlProgram rendertypeSolid() {
        return named("rendertype_solid");
    }

    @Instead(RENDERER + "getRendertypeCutoutMippedShader")
    public static GlProgram rendertypeCutoutMipped() {
        return named("rendertype_cutout_mipped");
    }

    @Instead(RENDERER + "getRendertypeCutoutShader")
    public static GlProgram rendertypeCutout() {
        return named("rendertype_cutout");
    }

    @Instead(RENDERER + "getRendertypeTranslucentShader")
    public static GlProgram rendertypeTranslucent() {
        return named("rendertype_translucent");
    }

    @Instead(RENDERER + "getRendertypeTranslucentMovingBlockShader")
    public static GlProgram rendertypeTranslucentMovingBlock() {
        return named("rendertype_translucent_moving_block");
    }

    @Instead(RENDERER + "getRendertypeTranslucentNoCrumblingShader")
    public static GlProgram rendertypeTranslucentNoCrumbling() {
        return named("rendertype_translucent_no_crumbling");
    }

    @Instead(RENDERER + "getRendertypeArmorCutoutNoCullShader")
    public static GlProgram rendertypeArmorCutoutNoCull() {
        return named("rendertype_armor_cutout_no_cull");
    }

    @Instead(RENDERER + "getRendertypeEntitySolidShader")
    public static GlProgram rendertypeEntitySolid() {
        return named("rendertype_entity_solid");
    }

    @Instead(RENDERER + "getRendertypeEntityCutoutShader")
    public static GlProgram rendertypeEntityCutout() {
        return named("rendertype_entity_cutout");
    }

    @Instead(RENDERER + "getRendertypeEntityCutoutNoCullShader")
    public static GlProgram rendertypeEntityCutoutNoCull() {
        return named("rendertype_entity_cutout_no_cull");
    }

    @Instead(RENDERER + "getRendertypeEntityCutoutNoCullZOffsetShader")
    public static GlProgram rendertypeEntityCutoutNoCullZOffset() {
        return named("rendertype_entity_cutout_no_cull_z_offset");
    }

    @Instead(RENDERER + "getRendertypeItemEntityTranslucentCullShader")
    public static GlProgram rendertypeItemEntityTranslucentCull() {
        return named("rendertype_item_entity_translucent_cull");
    }

    @Instead(RENDERER + "getRendertypeEntityTranslucentCullShader")
    public static GlProgram rendertypeEntityTranslucentCull() {
        return named("rendertype_entity_translucent_cull");
    }

    @Instead(RENDERER + "getRendertypeEntityTranslucentShader")
    public static GlProgram rendertypeEntityTranslucent() {
        return named("rendertype_entity_translucent");
    }

    @Instead(RENDERER + "getRendertypeEntityTranslucentEmissiveShader")
    public static GlProgram rendertypeEntityTranslucentEmissive() {
        return named("rendertype_entity_translucent_emissive");
    }

    @Instead(RENDERER + "getRendertypeEntitySmoothCutoutShader")
    public static GlProgram rendertypeEntitySmoothCutout() {
        return named("rendertype_entity_smooth_cutout");
    }

    @Instead(RENDERER + "getRendertypeBeaconBeamShader")
    public static GlProgram rendertypeBeaconBeam() {
        return named("rendertype_beacon_beam");
    }

    @Instead(RENDERER + "getRendertypeEntityDecalShader")
    public static GlProgram rendertypeEntityDecal() {
        return named("rendertype_entity_decal");
    }

    @Instead(RENDERER + "getRendertypeEntityNoOutlineShader")
    public static GlProgram rendertypeEntityNoOutline() {
        return named("rendertype_entity_no_outline");
    }

    @Instead(RENDERER + "getRendertypeEntityShadowShader")
    public static GlProgram rendertypeEntityShadow() {
        return named("rendertype_entity_shadow");
    }

    @Instead(RENDERER + "getRendertypeEntityAlphaShader")
    public static GlProgram rendertypeEntityAlpha() {
        return named("rendertype_entity_alpha");
    }

    @Instead(RENDERER + "getRendertypeEyesShader")
    public static GlProgram rendertypeEyes() {
        return named("rendertype_eyes");
    }

    @Instead(RENDERER + "getRendertypeEnergySwirlShader")
    public static GlProgram rendertypeEnergySwirl() {
        return named("rendertype_energy_swirl");
    }

    @Instead(RENDERER + "getRendertypeLeashShader")
    public static GlProgram rendertypeLeash() {
        return named("rendertype_leash");
    }

    @Instead(RENDERER + "getRendertypeWaterMaskShader")
    public static GlProgram rendertypeWaterMask() {
        return named("rendertype_water_mask");
    }

    @Instead(RENDERER + "getRendertypeOutlineShader")
    public static GlProgram rendertypeOutline() {
        return named("rendertype_outline");
    }

    @Instead(RENDERER + "getRendertypeArmorGlintShader")
    public static GlProgram rendertypeArmorGlint() {
        return named("rendertype_armor_glint");
    }

    @Instead(RENDERER + "getRendertypeArmorEntityGlintShader")
    public static GlProgram rendertypeArmorEntityGlint() {
        return named("rendertype_armor_entity_glint");
    }

    @Instead(RENDERER + "getRendertypeGlintTranslucentShader")
    public static GlProgram rendertypeGlintTranslucent() {
        return named("rendertype_glint_translucent");
    }

    @Instead(RENDERER + "getRendertypeGlintShader")
    public static GlProgram rendertypeGlint() {
        return named("rendertype_glint");
    }

    @Instead(RENDERER + "getRendertypeGlintDirectShader")
    public static GlProgram rendertypeGlintDirect() {
        return named("rendertype_glint_direct");
    }

    @Instead(RENDERER + "getRendertypeEntityGlintShader")
    public static GlProgram rendertypeEntityGlint() {
        return named("rendertype_entity_glint");
    }

    @Instead(RENDERER + "getRendertypeEntityGlintDirectShader")
    public static GlProgram rendertypeEntityGlintDirect() {
        return named("rendertype_entity_glint_direct");
    }

    @Instead(RENDERER + "getRendertypeTextShader")
    public static GlProgram rendertypeText() {
        return named("rendertype_text");
    }

    @Instead(RENDERER + "getRendertypeTextBackgroundShader")
    public static GlProgram rendertypeTextBackground() {
        return named("rendertype_text_background");
    }

    @Instead(RENDERER + "getRendertypeTextIntensityShader")
    public static GlProgram rendertypeTextIntensity() {
        return named("rendertype_text_intensity");
    }

    @Instead(RENDERER + "getRendertypeTextSeeThroughShader")
    public static GlProgram rendertypeTextSeeThrough() {
        return named("rendertype_text_see_through");
    }

    @Instead(RENDERER + "getRendertypeTextBackgroundSeeThroughShader")
    public static GlProgram rendertypeTextBackgroundSeeThrough() {
        return named("rendertype_text_background_see_through");
    }

    @Instead(RENDERER + "getRendertypeTextIntensitySeeThroughShader")
    public static GlProgram rendertypeTextIntensitySeeThrough() {
        return named("rendertype_text_intensity_see_through");
    }

    @Instead(RENDERER + "getRendertypeLightningShader")
    public static GlProgram rendertypeLightning() {
        return named("rendertype_lightning");
    }

    @Instead(RENDERER + "getRendertypeTripwireShader")
    public static GlProgram rendertypeTripwire() {
        return named("rendertype_tripwire");
    }

    @Instead(RENDERER + "getRendertypeEndPortalShader")
    public static GlProgram rendertypeEndPortal() {
        return named("rendertype_end_portal");
    }

    @Instead(RENDERER + "getRendertypeEndGatewayShader")
    public static GlProgram rendertypeEndGateway() {
        return named("rendertype_end_gateway");
    }

    @Instead(RENDERER + "getRendertypeLinesShader")
    public static GlProgram rendertypeLines() {
        return named("rendertype_lines");
    }

    @Instead(RENDERER + "getRendertypeCrumblingShader")
    public static GlProgram rendertypeCrumbling() {
        return named("rendertype_crumbling");
    }

    @Instead(RENDERER + "getRendertypeGuiShader")
    public static GlProgram rendertypeGui() {
        return named("rendertype_gui");
    }

    @Instead(RENDERER + "getRendertypeGuiOverlayShader")
    public static GlProgram rendertypeGuiOverlay() {
        return named("rendertype_gui_overlay");
    }

    @Instead(RENDERER + "getRendertypeGuiTextHighlightShader")
    public static GlProgram rendertypeGuiTextHighlight() {
        return named("rendertype_gui_text_highlight");
    }

    @Instead(RENDERER + "getRendertypeGuiGhostRecipeOverlayShader")
    public static GlProgram rendertypeGuiGhostRecipeOverlay() {
        return named("rendertype_gui_ghost_recipe_overlay");
    }

    @Instead(RENDERER + "getRendertypeBreezeWindShader")
    public static GlProgram rendertypeBreezeWind() {
        return named("rendertype_breeze_wind");
    }

    @Instead(RENDERER + "getRendertypeCloudsShader")
    public static GlProgram rendertypeClouds() {
        return named("rendertype_clouds");
    }
}
