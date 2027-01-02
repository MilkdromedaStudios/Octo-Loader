package octo.game.client;

import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** The render types of whole atlases, by the names they had until 26.x. */
public final class OldSheets {
    private static final String SHEETS = "net/minecraft/client/renderer/Sheets.";

    private OldSheets() {
    }

    @Instead({ SHEETS + "solidBlockSheet", SHEETS + "cutoutBlockSheet" })
    public static RenderType cutoutBlockSheet() {
        return Sheets.cutoutBlockItemSheet();
    }

    @Instead({ SHEETS + "translucentCullBlockSheet", SHEETS + "translucentItemSheet" })
    public static RenderType translucentCullBlockSheet() {
        return Sheets.translucentBlockItemSheet();
    }

    private static Identifier atlas(String name) {
        return Identifier.withDefaultNamespace("textures/atlas/" + name + ".png");
    }

    @Instead(SHEETS + "bannerSheet")
    public static RenderType bannerSheet() {
        return RenderTypes.entityTranslucent(atlas("banner_patterns"));
    }

    @Instead(SHEETS + "shieldSheet")
    public static RenderType shieldSheet() {
        return RenderTypes.entityTranslucent(atlas("shield_patterns"));
    }

    @Instead(SHEETS + "bedSheet")
    public static RenderType bedSheet() {
        return RenderTypes.entitySolid(atlas("beds"));
    }

    @Instead(SHEETS + "shulkerBoxSheet")
    public static RenderType shulkerBoxSheet() {
        return RenderTypes.entityCutout(atlas("shulker_boxes"));
    }

    @Instead({ SHEETS + "signSheet", SHEETS + "hangingSignSheet" })
    public static RenderType signSheet() {
        return RenderTypes.entityCutout(atlas("signs"));
    }

    @Instead(SHEETS + "chestSheet")
    public static RenderType chestSheet() {
        return RenderTypes.entityCutout(atlas("chest"));
    }
}
