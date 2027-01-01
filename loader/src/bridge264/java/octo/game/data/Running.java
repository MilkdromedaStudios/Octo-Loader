package octo.game.data;

import net.minecraft.server.MinecraftServer;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.lang.ref.WeakReference;

/** The server that is running here, for what was never told which. */
public final class Running {
    private static volatile WeakReference<MinecraftServer> server = new WeakReference<>(null);

    private Running() {
    }

    @Asks("net/minecraft/server/MinecraftServer.runServer()V")
    public static Object starting(MinecraftServer started) {
        server = new WeakReference<>(started);
        return null;
    }

    public static MinecraftServer server() {
        return server.get();
    }
}
