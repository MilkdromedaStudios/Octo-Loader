package net.minecraftforge.eventbus.api;

import java.lang.reflect.Type;

/** An event about one type among several, which a listener can ask for alone. */
public interface IGenericEvent<T> {
    Type getGenericType();
}
