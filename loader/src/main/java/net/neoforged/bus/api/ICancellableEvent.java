package net.neoforged.bus.api;

/** An event a listener can stop: on NeoForge the interface is what makes one so. */
public interface ICancellableEvent {
    default void setCanceled(boolean canceled) {
        ((Event) this).cancel(canceled);
    }

    default boolean isCanceled() {
        return ((Event) this).cancelled();
    }
}
