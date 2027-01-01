package net.minecraftforge.fml;

import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.event.IModBusEvent;

import studios.milkdromeda.octo.bridge.forge.ForgeBuses;
import studios.milkdromeda.octo.mod.ModFormat;
import studios.milkdromeda.octo.runtime.LoadedMod;
import studios.milkdromeda.octo.runtime.OctoRuntime;

import java.util.function.Function;

/**
 * FML's mod loader, as far as Forge's own code and its mods call it: whether
 * loading went well, and events for every mod's bus.
 *
 * <p>The first matters more than it looks. Forge wraps each reload listener a
 * mod adds in one that does nothing at all when loading has failed, and a
 * listener that does nothing never says it is prepared: the data load then
 * waits for it without end. The stand-in this class was until now answered
 * {@code false}, and a server with such a mod stopped before its world.
 */
public final class ModLoader {
    private static final ModLoader INSTANCE = new ModLoader();

    private ModLoader() {
    }

    public static ModLoader get() {
        return INSTANCE;
    }

    /** Loading problems are reported by Octo itself, and a mod that has one is not here to ask. */
    public static boolean isLoadingStateValid() {
        return true;
    }

    public static boolean hasErrors() {
        return false;
    }

    public void postEvent(Event event) {
        ForgeBuses.postToEveryMod(event);
    }

    public void postEvent(IModBusEvent event) {
        ForgeBuses.postToEveryMod(event);
    }

    public void postEventWrapContainerInModOrder(Event event) {
        ForgeBuses.postToEveryMod(event);
    }

    public void postEventWrapContainerInModOrder(IModBusEvent event) {
        ForgeBuses.postToEveryMod(event);
    }

    /** One event for each mod, made for its container and posted to its bus alone. */
    public void runEventGenerator(Function<ModContainer, ? extends Event> generator) {
        if (!OctoRuntime.isRunning()) {
            return;
        }

        String previous = ForgeBuses.activeModId();

        try {
            for (LoadedMod mod : OctoRuntime.get().loadedMods()) {
                if (mod.format() == ModFormat.FORGE) {
                    ForgeBuses.setActive(mod.id());
                    ForgeBuses.forgeBusFor(mod.id()).post(generator.apply(ForgeBuses.forgeContainerFor(mod.id())));
                }
            }
        } finally {
            ForgeBuses.setActive(previous);
        }
    }
}
