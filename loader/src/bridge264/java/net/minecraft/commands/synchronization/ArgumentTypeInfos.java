package net.minecraft.commands.synchronization;

import com.mojang.brigadier.arguments.ArgumentType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The kinds of argument mods brought, by the class of the argument. */
public class ArgumentTypeInfos {
    public static final Map<Class<?>, ArgumentTypeInfo<?, ?>> BY_CLASS = new ConcurrentHashMap<>();

    public static <A extends ArgumentType<?>, T extends ArgumentTypeInfo.Template<A>, I extends ArgumentTypeInfo<A, T>>
            I registerByClass(Class<A> type, I info) {
        BY_CLASS.put(type, info);
        return info;
    }

    public static boolean isClassRecognized(Class<?> type) {
        return BY_CLASS.containsKey(type);
    }

    @SuppressWarnings("unchecked")
    public static <A extends ArgumentType<?>> ArgumentTypeInfo<A, ?> byClass(A argument) {
        ArgumentTypeInfo<?, ?> info = BY_CLASS.get(argument.getClass());

        if (info == null) {
            throw new IllegalArgumentException("Unrecognized argument type " + argument);
        }

        return (ArgumentTypeInfo<A, ?>) info;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <A extends ArgumentType<?>> ArgumentTypeInfo.Template<A> unpack(A argument) {
        return ((ArgumentTypeInfo) byClass(argument)).unpack(argument);
    }
}
