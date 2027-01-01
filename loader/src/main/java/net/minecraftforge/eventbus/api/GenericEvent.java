package net.minecraftforge.eventbus.api;

import java.lang.reflect.Type;

/** An event about one type among several, such as capabilities being attached to an entity rather than an item. */
public class GenericEvent<T> extends Event implements IGenericEvent<T> {
    private Class<T> type;

    public GenericEvent() {
    }

    protected GenericEvent(Class<T> type) {
        this.type = type;
    }

    @Override
    public Type getGenericType() {
        return type;
    }
}
