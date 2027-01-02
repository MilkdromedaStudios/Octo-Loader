package octo.game.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat$Mode;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import studios.milkdromeda.octo.transform.bridge.Instead;

/**
 * The game's render types by the names mods know them by. They were methods
 * of {@code RenderType} itself; now they are {@code RenderTypes}', and some
 * are called something else: what culled was {@code entityCutout} and what
 * did not had {@code NoCull} after it, where it is the other way about now.
 */
public final class OldTypeNames {
    private static final String TYPE = "net/minecraft/client/renderer/rendertype/RenderType.";
    private static final String TYPES = "net/minecraft/client/renderer/rendertype/RenderTypes.";

    private OldTypeNames() {
    }

    @Instead(value = { TYPE + "armorCutoutNoCull", TYPES + "armorCutoutNoCull" })
    public static RenderType armorCutoutNoCull(Identifier texture) {
        return RenderTypes.armorCutoutNoCull(texture);
    }

    @Instead(value = { TYPE + "createArmorDecalCutoutNoCull", TYPES + "createArmorDecalCutoutNoCull" })
    public static RenderType createArmorDecalCutoutNoCull(Identifier texture) {
        return RenderTypes.armorTrim(texture, true);
    }

    @Instead(value = { TYPE + "armorTranslucent", TYPES + "armorTranslucent" })
    public static RenderType armorTranslucent(Identifier texture) {
        return RenderTypes.entityTranslucent(texture);
    }

    @Instead(value = { TYPE + "entitySolid", TYPES + "entitySolid" })
    public static RenderType entitySolid(Identifier texture) {
        return RenderTypes.entitySolid(texture);
    }

    @Instead(value = { TYPE + "entitySolidZOffsetForward", TYPES + "entitySolidZOffsetForward" })
    public static RenderType entitySolidZOffsetForward(Identifier texture) {
        return RenderTypes.entitySolidZOffsetForward(texture);
    }

    @Instead(value = { TYPE + "entityCutout", TYPES + "entityCutout" })
    public static RenderType entityCutout(Identifier texture) {
        return RenderTypes.entityCutoutCull(texture);
    }

    @Instead(value = { TYPE + "entityCutoutNoCull", TYPES + "entityCutoutNoCull" })
    public static RenderType entityCutoutNoCull(Identifier texture) {
        return RenderTypes.entityCutout(texture);
    }

    @Instead(value = { TYPE + "entityCutoutNoCullZOffset", TYPES + "entityCutoutNoCullZOffset" })
    public static RenderType entityCutoutNoCullZOffset(Identifier texture) {
        return RenderTypes.entityCutoutZOffset(texture);
    }

    @Instead(value = { TYPE + "itemEntityTranslucentCull", TYPES + "itemEntityTranslucentCull" })
    public static RenderType itemEntityTranslucentCull(Identifier texture) {
        return RenderTypes.entityTranslucentCull(texture);
    }

    @Instead(value = { TYPE + "entityTranslucentCull", TYPES + "entityTranslucentCull" })
    public static RenderType entityTranslucentCull(Identifier texture) {
        return RenderTypes.entityTranslucentCull(texture);
    }

    @Instead(value = { TYPE + "entityTranslucent", TYPES + "entityTranslucent" })
    public static RenderType entityTranslucent(Identifier texture) {
        return RenderTypes.entityTranslucent(texture);
    }

    @Instead(value = { TYPE + "entityTranslucentEmissive", TYPES + "entityTranslucentEmissive" })
    public static RenderType entityTranslucentEmissive(Identifier texture) {
        return RenderTypes.entityTranslucentEmissive(texture);
    }

    @Instead(value = { TYPE + "entitySmoothCutout", TYPES + "entitySmoothCutout" })
    public static RenderType entitySmoothCutout(Identifier texture) {
        return RenderTypes.entityCutout(texture);
    }

    @Instead(value = { TYPE + "entityDecal", TYPES + "entityDecal" })
    public static RenderType entityDecal(Identifier texture) {
        return RenderTypes.entityCutout(texture);
    }

    @Instead(value = { TYPE + "entityNoOutline", TYPES + "entityNoOutline" })
    public static RenderType entityNoOutline(Identifier texture) {
        return RenderTypes.entityTranslucent(texture, false);
    }

    @Instead(value = { TYPE + "entityShadow", TYPES + "entityShadow" })
    public static RenderType entityShadow(Identifier texture) {
        return RenderTypes.entityShadow(texture);
    }

    @Instead(value = { TYPE + "dragonExplosionAlpha", TYPES + "dragonExplosionAlpha" })
    public static RenderType dragonExplosionAlpha(Identifier texture) {
        return RenderTypes.entityTranslucent(texture);
    }

    @Instead(value = { TYPE + "eyes", TYPES + "eyes" })
    public static RenderType eyes(Identifier texture) {
        return RenderTypes.eyes(texture);
    }

    @Instead(value = { TYPE + "breezeEyes", TYPES + "breezeEyes" })
    public static RenderType breezeEyes(Identifier texture) {
        return RenderTypes.breezeEyes(texture);
    }

    @Instead(value = { TYPE + "outline", TYPES + "outline" })
    public static RenderType outline(Identifier texture) {
        return RenderTypes.outline(texture);
    }

    @Instead(value = { TYPE + "crumbling", TYPES + "crumbling" })
    public static RenderType crumbling(Identifier texture) {
        return RenderTypes.crumbling(texture);
    }

    @Instead(value = { TYPE + "text", TYPES + "text" })
    public static RenderType text(Identifier texture) {
        return RenderTypes.text(texture);
    }

    @Instead(value = { TYPE + "textIntensity", TYPES + "textIntensity" })
    public static RenderType textIntensity(Identifier texture) {
        return RenderTypes.textGrayscale(texture);
    }

    @Instead(value = { TYPE + "textPolygonOffset", TYPES + "textPolygonOffset" })
    public static RenderType textPolygonOffset(Identifier texture) {
        return RenderTypes.textPolygonOffset(texture);
    }

    @Instead(value = { TYPE + "textIntensityPolygonOffset", TYPES + "textIntensityPolygonOffset" })
    public static RenderType textIntensityPolygonOffset(Identifier texture) {
        return RenderTypes.textGrayscalePolygonOffset(texture);
    }

    @Instead(value = { TYPE + "textSeeThrough", TYPES + "textSeeThrough" })
    public static RenderType textSeeThrough(Identifier texture) {
        return RenderTypes.textSeeThrough(texture);
    }

    @Instead(value = { TYPE + "textIntensitySeeThrough", TYPES + "textIntensitySeeThrough" })
    public static RenderType textIntensitySeeThrough(Identifier texture) {
        return RenderTypes.textGrayscaleSeeThrough(texture);
    }

    @Instead(value = { TYPE + "entityCutoutNoCull", TYPES + "entityCutoutNoCull" })
    public static RenderType entityCutoutNoCull(Identifier texture, boolean outline) {
        return RenderTypes.entityCutout(texture, outline);
    }

    @Instead(value = { TYPE + "entityCutoutNoCullZOffset", TYPES + "entityCutoutNoCullZOffset" })
    public static RenderType entityCutoutNoCullZOffset(Identifier texture, boolean outline) {
        return RenderTypes.entityCutoutZOffset(texture, outline);
    }

    @Instead(value = { TYPE + "entityTranslucent", TYPES + "entityTranslucent" })
    public static RenderType entityTranslucent(Identifier texture, boolean outline) {
        return RenderTypes.entityTranslucent(texture, outline);
    }

    @Instead(value = { TYPE + "entityTranslucentEmissive", TYPES + "entityTranslucentEmissive" })
    public static RenderType entityTranslucentEmissive(Identifier texture, boolean outline) {
        return RenderTypes.entityTranslucentEmissive(texture);
    }

    @Instead(value = { TYPE + "beaconBeam", TYPES + "beaconBeam" })
    public static RenderType beaconBeam(Identifier texture, boolean outline) {
        return RenderTypes.beaconBeam(texture, outline);
    }

    @Instead(value = { TYPE + "breezeWind", TYPES + "breezeWind" })
    public static RenderType breezeWind(Identifier texture, float u, float v) {
        return RenderTypes.breezeWind(texture, u, v);
    }

    @Instead(value = { TYPE + "energySwirl", TYPES + "energySwirl" })
    public static RenderType energySwirl(Identifier texture, float u, float v) {
        return RenderTypes.energySwirl(texture, u, v);
    }

    @Instead(value = { TYPE + "translucentMovingBlock", TYPES + "translucentMovingBlock" })
    public static RenderType translucentMovingBlock() {
        return RenderTypes.translucentMovingBlock();
    }

    @Instead(value = { TYPE + "translucentNoCrumbling", TYPES + "translucentNoCrumbling" })
    public static RenderType translucentNoCrumbling() {
        return RenderTypes.translucentMovingBlock();
    }

    @Instead(value = { TYPE + "leash", TYPES + "leash" })
    public static RenderType leash() {
        return RenderTypes.leash();
    }

    @Instead(value = { TYPE + "waterMask", TYPES + "waterMask" })
    public static RenderType waterMask() {
        return RenderTypes.waterMask();
    }

    @Instead(value = { TYPE + "armorGlint", TYPES + "armorGlint" })
    public static RenderType armorGlint() {
        return RenderTypes.trimmedArmorGlint();
    }

    @Instead(value = { TYPE + "armorEntityGlint", TYPES + "armorEntityGlint" })
    public static RenderType armorEntityGlint() {
        return RenderTypes.trimmedArmorGlint();
    }

    @Instead(value = { TYPE + "glintTranslucent", TYPES + "glintTranslucent" })
    public static RenderType glintTranslucent() {
        return RenderTypes.patternedShieldGlint();
    }

    @Instead(value = { TYPE + "glint", TYPES + "glint" })
    public static RenderType glint() {
        return RenderTypes.patternedShieldGlint();
    }

    @Instead(value = { TYPE + "glintDirect", TYPES + "glintDirect" })
    public static RenderType glintDirect() {
        return RenderTypes.patternedShieldGlint();
    }

    @Instead(value = { TYPE + "entityGlint", TYPES + "entityGlint" })
    public static RenderType entityGlint() {
        return RenderTypes.patternedShieldGlint();
    }

    @Instead(value = { TYPE + "entityGlintDirect", TYPES + "entityGlintDirect" })
    public static RenderType entityGlintDirect() {
        return RenderTypes.patternedShieldGlint();
    }

    @Instead(value = { TYPE + "lightning", TYPES + "lightning" })
    public static RenderType lightning() {
        return RenderTypes.lightning();
    }

    @Instead(value = { TYPE + "dragonRays", TYPES + "dragonRays" })
    public static RenderType dragonRays() {
        return RenderTypes.dragonRays();
    }

    @Instead(value = { TYPE + "dragonRaysDepth", TYPES + "dragonRaysDepth" })
    public static RenderType dragonRaysDepth() {
        return RenderTypes.dragonRays();
    }

    @Instead(value = { TYPE + "endPortal", TYPES + "endPortal" })
    public static RenderType endPortal() {
        return RenderTypes.endPortal();
    }

    @Instead(value = { TYPE + "endGateway", TYPES + "endGateway" })
    public static RenderType endGateway() {
        return RenderTypes.endGateway();
    }

    @Instead(value = { TYPE + "lines", TYPES + "lines" })
    public static RenderType lines() {
        return RenderTypes.lines();
    }

    @Instead(value = { TYPE + "secondaryBlockOutline", TYPES + "secondaryBlockOutline" })
    public static RenderType secondaryBlockOutline() {
        return RenderTypes.lines();
    }

    @Instead(value = { TYPE + "debugFilledBox", TYPES + "debugFilledBox" })
    public static RenderType debugFilledBox() {
        return RenderTypes.debugFilledBox();
    }

    @Instead(value = { TYPE + "debugQuads", TYPES + "debugQuads" })
    public static RenderType debugQuads() {
        return RenderTypes.debugQuads();
    }

    @Instead(value = { TYPE + "debugStructureQuads", TYPES + "debugStructureQuads" })
    public static RenderType debugStructureQuads() {
        return RenderTypes.debugQuads();
    }

    @Instead(value = { TYPE + "debugSectionQuads", TYPES + "debugSectionQuads" })
    public static RenderType debugSectionQuads() {
        return RenderTypes.debugQuads();
    }

    @Instead(value = { TYPE + "lineStrip", TYPES + "lineStrip" })
    public static RenderType lineStrip() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat$Mode.LINE_STRIP);
    }

    @Instead(value = { TYPE + "textBackground", TYPES + "textBackground" })
    public static RenderType textBackground() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR_LIGHTMAP, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "textBackgroundSeeThrough", TYPES + "textBackgroundSeeThrough" })
    public static RenderType textBackgroundSeeThrough() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR_LIGHTMAP, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "gui", TYPES + "gui" })
    public static RenderType gui() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "guiOverlay", TYPES + "guiOverlay" })
    public static RenderType guiOverlay() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "guiTextHighlight", TYPES + "guiTextHighlight" })
    public static RenderType guiTextHighlight() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "guiGhostRecipeOverlay", TYPES + "guiGhostRecipeOverlay" })
    public static RenderType guiGhostRecipeOverlay() {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR, VertexFormat$Mode.QUADS);
    }

    @Instead(value = { TYPE + "debugLineStrip", TYPES + "debugLineStrip" })
    public static RenderType debugLineStrip(double width) {
        return OldTypes.plain(DefaultVertexFormat.POSITION_COLOR, VertexFormat$Mode.DEBUG_LINE_STRIP);
    }
}
