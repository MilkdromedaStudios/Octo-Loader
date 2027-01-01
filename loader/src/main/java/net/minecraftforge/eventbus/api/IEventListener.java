package net.minecraftforge.eventbus.api;

/** Something called with each event of the type it was added for. */
public interface IEventListener {
    void invoke(Event event);

    default String listenerName() {
        return getClass().getName();
    }
}
