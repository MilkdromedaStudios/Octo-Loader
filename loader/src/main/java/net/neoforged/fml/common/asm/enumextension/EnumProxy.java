package net.neoforged.fml.common.asm.enumextension;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** What a constant a mod adds to one of the game's enums is made with, and the constant once it is. */
public final class EnumProxy<T extends Enum<T>> {
    private final Class<T> type;
    private final List<Object> parameters;
    private volatile Enum<?> value;

    public EnumProxy(Class<T> type, Object... parameters) {
        this(type, Arrays.asList(parameters));
    }

    public EnumProxy(Class<T> type, List<Object> parameters) {
        this.type = type;
        this.parameters = parameters;
    }

    /** One of them; given as a supplier where the constant takes something else, when it is needed. */
    public Object getParameter(int index) {
        return parameters.get(index);
    }

    public Object getParameter(int index, Class<?> wanted) {
        Object parameter = getParameter(index);
        return parameter instanceof Supplier<?> supplier && !wanted.isInstance(parameter) ? supplier.get() : parameter;
    }

    public void set(Enum<?> value) {
        this.value = value;
    }

    public T getValue() {
        if (value == null) {
            // Made as the enum is.
            type.getEnumConstants();
        }

        if (value == null) {
            throw new IllegalStateException("nothing was added to " + type.getName() + " with this");
        }

        return type.cast(value);
    }
}
