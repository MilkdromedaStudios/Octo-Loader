package octo.game.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.gui.components.spectator.SpectatorGui;
import net.minecraft.network.chat.Component;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What is drawn over the world, which was part of the interface and is a thing of its own within it. */
public final class Hud {
    private static final String GUI = "net/minecraft/client/gui/Gui.";

    private Hud() {
    }

    @Instead(GUI + "getBossOverlay")
    public static BossHealthOverlay bosses(Gui gui) {
        return gui.hud.getBossOverlay();
    }

    @Instead(GUI + "getChat")
    public static ChatComponent chat(Gui gui) {
        return gui.hud.getChat();
    }

    @Instead(GUI + "getSpectatorGui")
    public static SpectatorGui spectator(Gui gui) {
        return gui.hud.getSpectatorGui();
    }

    @Instead(GUI + "getTabList")
    public static PlayerTabOverlay tabs(Gui gui) {
        return gui.hud.getTabList();
    }

    @Instead(GUI + "getDebugOverlay")
    public static DebugScreenOverlay debug(Gui gui) {
        return gui.hud.getDebugOverlay();
    }

    @Instead(GUI + "getGuiTicks")
    public static int ticks(Gui gui) {
        return gui.hud.getGuiTicks();
    }

    @Instead(GUI + "getFont")
    public static Font font(Gui gui) {
        return Minecraft.getInstance().font;
    }

    @Instead(GUI + "setOverlayMessage")
    public static void message(Gui gui, Component message, boolean animate) {
        gui.hud.setOverlayMessage(message, animate);
    }

    @Instead(GUI + "setNowPlaying")
    public static void playing(Gui gui, Component message) {
        gui.hud.setNowPlaying(message);
    }

    @Instead(GUI + "setTimes")
    public static void times(Gui gui, int in, int stay, int out) {
        gui.hud.setTimes(in, stay, out);
    }

    @Instead(GUI + "resetTitleTimes")
    public static void times(Gui gui) {
        gui.hud.resetTitleTimes();
    }

    @Instead(GUI + "setTitle")
    public static void title(Gui gui, Component title) {
        gui.hud.setTitle(title);
    }

    @Instead(GUI + "setSubtitle")
    public static void subtitle(Gui gui, Component title) {
        gui.hud.setSubtitle(title);
    }

    @Instead({ GUI + "clear", GUI + "clearTitles" })
    public static void clear(Gui gui) {
        gui.hud.clearTitles();
    }

    @Instead(GUI + "clearCache")
    public static void forget(Gui gui) {
        gui.hud.clearCache();
    }
}
