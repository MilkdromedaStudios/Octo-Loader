package octo.game.data;

import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;

/** The registries in use, for what reads and writes things without being handed them. */
public final class Access {
    private static final RegistryAccess BUILT_IN = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    /** What a client knows, once there is one: set by the half that may name its classes. */
    private static volatile Supplier<RegistryAccess> client = () -> null;

    private Access() {
    }

    public static void client(Supplier<RegistryAccess> registries) {
        client = registries;
    }

    public static RegistryAccess registries() {
        MinecraftServer server = Running.server();

        if (server != null && server.isRunning()) {
            return server.registryAccess();
        }

        RegistryAccess known = client.get();
        return known != null ? known : BUILT_IN;
    }

    public static HolderLookup.Provider lookup() {
        return registries();
    }
}
