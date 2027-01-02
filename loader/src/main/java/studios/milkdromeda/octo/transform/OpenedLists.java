package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets a mod add to a list of the game's that the game has closed since.
 *
 * <p>A mixin that shadows a list field of a game class most often does so to
 * put something of its own in it, as the Wither Storm does with the title
 * screen's splashes. Where the game now fills that field with
 * {@code List.copyOf}, the mod's {@code add} throws, in the middle of loading
 * resources. Such a field is given a list that can still be added to.
 */
public final class OpenedLists {
    private static final String SELF = "studios/milkdromeda/octo/transform/OpenedLists";
    private static final Map<String, Set<String>> SHADOWED = new ConcurrentHashMap<>();

    private OpenedLists() {
    }

    /** Told of each field a mixin shadows, before the class it is in is loaded. */
    public static void shadowed(String owner, String field, String descriptor) {
        if (opens(descriptor)) {
            SHADOWED.computeIfAbsent(owner, key -> ConcurrentHashMap.newKeySet()).add(field);
        }
    }

    private static boolean opens(String descriptor) {
        return switch (descriptor) {
            case "Ljava/util/List;", "Ljava/util/Set;", "Ljava/util/Map;", "Ljava/util/Collection;" -> true;
            default -> false;
        };
    }

    /**
     * The class with its mixins in it, its shadowed lists opened. It is done
     * then and not before: what a mixin shadows is known only once it is read.
     */
    public static byte[] weave(String className, byte[] bytes) {
        Set<String> fields = SHADOWED.get(className);

        if (fields == null) {
            return bytes;
        }

        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        boolean[] changed = { false };

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9,
                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        if ((opcode == Opcodes.PUTFIELD || opcode == Opcodes.PUTSTATIC) && owner.equals(className)
                                && fields.contains(field) && opens(type)) {
                            changed[0] = true;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, SELF, "open",
                                    "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, Type.getType(type).getInternalName());
                        }

                        super.visitFieldInsn(opcode, owner, field, type);
                    }
                };
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }

    /** One that can be added to, with the same in it, where the one given cannot. */
    public static Object open(Object held) {
        if (held == null || !closed(held.getClass().getName())) {
            return held;
        }

        if (held instanceof Set<?> set) {
            return new LinkedHashSet<>(set);
        }

        return held instanceof Map<?, ?> map ? new LinkedHashMap<>(map)
                : held instanceof Collection<?> any ? new ArrayList<>(any) : held;
    }

    private static boolean closed(String type) {
        return type.startsWith("java.util.ImmutableCollections") || type.startsWith("java.util.Collections$Unmodifiable")
                || type.startsWith("java.util.Collections$Empty") || type.startsWith("java.util.Collections$Singleton")
                || type.startsWith("com.google.common.collect.") && type.contains("Immutable");
    }
}
