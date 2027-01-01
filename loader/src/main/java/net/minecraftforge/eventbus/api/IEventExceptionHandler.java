package net.minecraftforge.eventbus.api;

/** Told when a listener of a bus throws, before the event goes on. */
public interface IEventExceptionHandler {
    void handleException(IEventBus bus, Event event, IEventListener[] listeners, int index, Throwable throwable);
}
