package studios.milkdromeda.octo.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import org.objectweb.asm.Type;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The constants NeoForge mods add to the game's enums, read from the file each
 * names in its metadata ({@code enumExtensions}).
 *
 * <p>The Aether's mobs are of spawn categories of its own, its rarest items of
 * a rarity of its own: every one it names with {@code valueOf} as its classes
 * load, and the class that could not was lost with all it registers.
 * {@code ExtensibleEnums} puts the constants into the enum as it is loaded and
 * asks here, as the enum is made, what each is made with.
 *
 * <p>An enum may take more now than the mod's Minecraft gave it: what it was
 * given goes where it fits, in order, and the rest is the last text given, or
 * nothing.
 */
public final class EnumExtensions {
    private static final OctoLog LOG = OctoLog.of(EnumExtensions.class);
    private static final Map<String, List<Extension>> BY_ENUM = new ConcurrentHashMap<>();

    private EnumExtensions() {
    }

    /**
     * @param holder the class that has the values, or {@code null} when they are {@code literals}
     * @param member the name of its field ({@code EnumProxy}) or method
     */
    public record Extension(String mod, String name, String constructor, String holder, String member,
            boolean isField, List<JsonElement> literals) {
    }

    /** Takes a mod's file; a malformed entry costs that entry. */
    public static void read(String mod, String text) {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();

        for (JsonElement element : root.getAsJsonArray("entries")) {
            try {
                JsonObject entry = element.getAsJsonObject();
                JsonElement parameters = entry.get("parameters");
                List<JsonElement> literals = new ArrayList<>();
                String holder = null;
                String member = null;
                boolean isField = false;

                if (parameters instanceof JsonArray array) {
                    array.forEach(literals::add);
                } else if (parameters instanceof JsonObject object) {
                    holder = object.get("class").getAsString();
                    isField = object.has("field");
                    member = object.get(isField ? "field" : "method").getAsString();
                }

                add(entry.get("enum").getAsString(), new Extension(mod, entry.get("name").getAsString(),
                        entry.get("constructor").getAsString(), holder, member, isField, literals));
            } catch (RuntimeException e) {
                LOG.warn("{} extends an enum in a way that cannot be read: {}", mod, e.toString());
            }
        }
    }

    public static void add(String enumName, Extension extension) {
        List<Extension> known = BY_ENUM.computeIfAbsent(enumName, key -> new ArrayList<>());

        if (known.stream().noneMatch(other -> other.name().equals(extension.name()))) {
            known.add(extension);
        }
    }

    public static List<Extension> of(String enumName) {
        return BY_ENUM.getOrDefault(enumName, List.of());
    }

    static void clear() {
        BY_ENUM.clear();
    }

    /** What a constant is made with: one value for each of the constructor's parameters. */
    public static Object[] arguments(Class<?> type, int index, int ordinal, String constructor) {
        Extension extension = of(Type.getInternalName(type)).get(index);
        Type[] given = Type.getArgumentTypes(extension.constructor());
        Type[] wanted = Type.getArgumentTypes(constructor);
        Object[] values = new Object[given.length];

        for (int i = 0; i < given.length; i++) {
            try {
                values[i] = value(extension, i, given[i], type.getClassLoader());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOG.warn("{}'s {}.{} is made without its value {}: {}", extension.mod(), type.getSimpleName(),
                        extension.name(), i, e.toString());
            }
        }

        // NeoForge numbers the constants of an enum that is told its number.
        if (given.length > 0 && given[0].getSort() == Type.INT && Integer.valueOf(-1).equals(values[0])) {
            values[0] = ordinal;
        }

        return fit(given, values, wanted);
    }

    static Object[] fit(Type[] given, Object[] values, Type[] wanted) {
        Object[] out = new Object[wanted.length];
        Object text = null;
        int next = 0;

        for (int i = 0; i < wanted.length; i++) {
            int at = next;
            int left = given.length - next;

            while (at < given.length && !given[at].equals(wanted[i])) {
                at++;
            }

            // A later value is not taken while each of them still has a place.
            if (at < given.length && (at == next || left > wanted.length - i)) {
                out[i] = values[at];
                next = at + 1;
                text = wanted[i].getDescriptor().equals("Ljava/lang/String;") ? out[i] : text;
            } else if (at < given.length && canWait(given, next, wanted, i)) {
                out[i] = nothing(wanted[i], text);
            } else if (at < given.length) {
                out[i] = values[at];
                next = at + 1;
            } else {
                out[i] = nothing(wanted[i], text);
            }

            if (out[i] == null) {
                out[i] = nothing(wanted[i], text);
            }
        }

        return out;
    }

    /** Whether what is left still fits after this one is passed over. */
    private static boolean canWait(Type[] given, int next, Type[] wanted, int i) {
        int at = next;

        for (int j = i + 1; j < wanted.length && at < given.length; j++) {
            if (given[at].equals(wanted[j])) {
                at++;
            }
        }

        return at == given.length;
    }

    private static Object nothing(Type type, Object text) {
        return switch (type.getSort()) {
            case Type.BOOLEAN -> false;
            case Type.CHAR -> (char) 0;
            case Type.BYTE -> (byte) 0;
            case Type.SHORT -> (short) 0;
            case Type.INT -> 0;
            case Type.LONG -> 0L;
            case Type.FLOAT -> 0F;
            case Type.DOUBLE -> 0D;
            default -> type.getDescriptor().equals("Ljava/lang/String;") ? text : null;
        };
    }

    private static Object value(Extension extension, int index, Type type, ClassLoader loader)
            throws ReflectiveOperationException {
        if (extension.holder() == null) {
            return literal(extension.literals().get(index), type);
        }

        Class<?> holder = Class.forName(extension.holder().replace('/', '.'), true, loader);

        if (extension.isField()) {
            return proxy(extension, holder).getParameter(index);
        }

        var method = holder.getDeclaredMethod(extension.member(), int.class, Class.class);
        method.setAccessible(true);
        return method.invoke(null, index, classOf(type, loader));
    }

    private static EnumProxy<?> proxy(Extension extension, Class<?> holder) throws ReflectiveOperationException {
        var field = holder.getDeclaredField(extension.member());
        field.setAccessible(true);
        return (EnumProxy<?>) field.get(null);
    }

    /** Called with each constant as it is made, for the mod that waits for it. */
    public static void made(Enum<?> constant, int index) {
        Extension extension = of(Type.getInternalName(constant.getDeclaringClass())).get(index);
        LOG.debug("{} added {}.{}", extension.mod(), constant.getDeclaringClass().getSimpleName(), constant.name());

        if (!extension.isField()) {
            return;
        }

        try {
            proxy(extension, Class.forName(extension.holder().replace('/', '.'), true,
                    constant.getDeclaringClass().getClassLoader())).set(constant);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOG.debug("{}'s {} has no proxy to hand it to: {}", extension.mod(), constant, e.toString());
        }
    }

    private static Object literal(JsonElement value, Type type) {
        if (value.isJsonNull()) {
            return null;
        }

        return switch (type.getSort()) {
            case Type.BOOLEAN -> value.getAsBoolean();
            case Type.CHAR -> value.getAsString().charAt(0);
            case Type.BYTE -> value.getAsByte();
            case Type.SHORT -> value.getAsShort();
            case Type.INT -> value.getAsInt();
            case Type.LONG -> value.getAsLong();
            case Type.FLOAT -> value.getAsFloat();
            case Type.DOUBLE -> value.getAsDouble();
            default -> value.getAsString();
        };
    }

    private static Class<?> classOf(Type type, ClassLoader loader) throws ClassNotFoundException {
        return switch (type.getSort()) {
            case Type.BOOLEAN -> boolean.class;
            case Type.CHAR -> char.class;
            case Type.BYTE -> byte.class;
            case Type.SHORT -> short.class;
            case Type.INT -> int.class;
            case Type.LONG -> long.class;
            case Type.FLOAT -> float.class;
            case Type.DOUBLE -> double.class;
            default -> Class.forName(type.getSort() == Type.ARRAY ? type.getDescriptor().replace('/', '.')
                    : type.getClassName(), false, loader);
        };
    }
}
