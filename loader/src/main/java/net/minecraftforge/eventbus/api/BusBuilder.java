package net.minecraftforge.eventbus.api;

import studios.milkdromeda.octo.bridge.forge.ForgeBuses;

/** Makes an event bus of a mod's own. */
public interface BusBuilder {
    static BusBuilder builder() {
        return new BusBuilder() {
        };
    }

    default BusBuilder setTrackPhases(boolean trackPhases) {
        return this;
    }

    default BusBuilder setExceptionHandler(IEventExceptionHandler handler) {
        return this;
    }

    default BusBuilder startShutdown() {
        return this;
    }

    default BusBuilder checkTypesOnDispatch() {
        return this;
    }

    default BusBuilder markerType(Class<?> type) {
        return this;
    }

    default BusBuilder useModLauncher() {
        return this;
    }

    default IEventBus build() {
        return ForgeBuses.ownForgeBus();
    }
}
