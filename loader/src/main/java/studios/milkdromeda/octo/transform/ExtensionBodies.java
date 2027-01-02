package studios.milkdromeda.octo.transform;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Gives the game's classes the methods the loaders' extension interfaces
 * leave to their patches: {@code KeyMapping.getKeyModifier()}, {@code
 * Level.getMaxEntityRadius()}, {@code BaseRailBlock.getRailDirection(…)}.
 *
 * <p>The interfaces are added to an unpatched game as they are, and most of
 * what they declare has a body of its own. What has none failed every call to
 * it with an {@code AbstractMethodError}: Create asks which modifier its keys
 * are held with at every key and click, and none of its controls worked.
 *
 * <p>What each answers is in {@code bridge.forge.Extensions}.
 */
public final class ExtensionBodies implements Transformer {
    static final String ANSWERS = "studios/milkdromeda/octo/bridge/forge/Extensions";

    private final MemberIndex index;

    public ExtensionBodies(MemberIndex index) {
        this.index = index;
    }

    @Override
    public String name() {
        return "extension-bodies";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.startsWith("net/minecraft/") && !MemberIndex.isReading();
    }

    static boolean isExtension(String name) {
        return (name.startsWith("net/neoforged/neoforge/") || name.startsWith("net/minecraftforge/"))
                && (name.contains("/extensions/") || name.endsWith("Extension"));
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        Map<String, String> missing = new LinkedHashMap<>();
        Deque<String> faces = new ArrayDeque<>();

        for (String face : reader.getInterfaces()) {
            if (isExtension(face)) {
                faces.add(face);
            }
        }

        if (faces.isEmpty()) {
            return bytes;
        }

        Set<String> seen = new HashSet<>();

        while (!faces.isEmpty()) {
            MemberIndex.Shape face = index.shape(faces.poll());

            if (face == null || !seen.add(face.name())) {
                continue;
            }

            faces.addAll(face.interfaces());

            for (String method : face.methods()) {
                Integer access = face.access().get(method);

                if (access != null && (access & Opcodes.ACC_ABSTRACT) != 0) {
                    missing.putIfAbsent(method, face.name());
                }
            }
        }

        // Its own methods, and those of the classes above it.
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                missing.remove(name + descriptor);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        for (String above = reader.getSuperName(); above != null && !missing.isEmpty();) {
            MemberIndex.Shape shape = index.shape(above);

            if (shape == null) {
                break;
            }

            missing.keySet().removeAll(shape.methods());
            above = shape.superName();
        }

        // And those the game's own interfaces have, however far up: a listener
        // of packets answers which way they flow two interfaces above the one
        // the loaders extend, and a body here would have come before it.
        Deque<String> own = new ArrayDeque<>(java.util.List.of(reader.getInterfaces()));

        for (String above = reader.getSuperName(); above != null;) {
            MemberIndex.Shape shape = index.shape(above);
            own.addAll(shape == null ? java.util.List.of() : shape.interfaces());
            above = shape == null ? null : shape.superName();
        }

        while (!own.isEmpty() && !missing.isEmpty()) {
            String face = own.poll();
            MemberIndex.Shape shape = isExtension(face) || !seen.add(face) ? null : index.shape(face);

            if (shape != null) {
                missing.keySet().removeAll(shape.methods());
                own.addAll(shape.interfaces());
            }
        }

        if (missing.isEmpty()) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        String simple = className.substring(className.lastIndexOf('/') + 1);

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visitEnd() {
                missing.keySet().forEach(method -> body(this, simple, method));
                super.visitEnd();
            }
        }, 0);

        context.note(missing.size() + " method(s) of the loaders' extensions answered");
        return writer.toByteArray();
    }

    /** {@code return (T) Extensions.call("KeyMapping.getKey", this, new Object[] {…})}. */
    private static void body(ClassVisitor into, String simple, String method) {
        int paren = method.indexOf('(');
        String name = method.substring(0, paren);
        String descriptor = method.substring(paren);
        Type[] parameters = Type.getArgumentTypes(descriptor);
        Type answer = Type.getReturnType(descriptor);
        MethodVisitor body = into.visitMethod(Opcodes.ACC_PUBLIC, name, descriptor, null, null);

        body.visitCode();
        body.visitLdcInsn(simple + "." + name);
        body.visitLdcInsn(descriptor);
        body.visitVarInsn(Opcodes.ALOAD, 0);
        body.visitIntInsn(Opcodes.BIPUSH, parameters.length);
        body.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
        int slot = 1;

        for (int i = 0; i < parameters.length; i++) {
            body.visitInsn(Opcodes.DUP);
            body.visitIntInsn(Opcodes.BIPUSH, i);
            body.visitVarInsn(parameters[i].getOpcode(Opcodes.ILOAD), slot);
            box(body, parameters[i]);
            body.visitInsn(Opcodes.AASTORE);
            slot += parameters[i].getSize();
        }

        body.visitMethodInsn(Opcodes.INVOKESTATIC, ANSWERS, "call",
                "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false);

        if (answer.getSort() == Type.VOID) {
            body.visitInsn(Opcodes.POP);
        } else {
            unbox(body, answer);
        }

        body.visitInsn(answer.getOpcode(Opcodes.IRETURN));
        body.visitMaxs(0, 0);
        body.visitEnd();
    }

    private static String box(Type type) {
        return switch (type.getSort()) {
            case Type.BOOLEAN -> "java/lang/Boolean";
            case Type.CHAR -> "java/lang/Character";
            case Type.BYTE -> "java/lang/Byte";
            case Type.SHORT -> "java/lang/Short";
            case Type.INT -> "java/lang/Integer";
            case Type.LONG -> "java/lang/Long";
            case Type.FLOAT -> "java/lang/Float";
            case Type.DOUBLE -> "java/lang/Double";
            default -> null;
        };
    }

    private static void box(MethodVisitor body, Type type) {
        String boxed = box(type);

        if (boxed != null) {
            body.visitMethodInsn(Opcodes.INVOKESTATIC, boxed, "valueOf",
                    "(" + type.getDescriptor() + ")L" + boxed + ";", false);
        }
    }

    private static void unbox(MethodVisitor body, Type type) {
        String boxed = box(type);

        if (boxed == null) {
            body.visitTypeInsn(Opcodes.CHECKCAST, type.getInternalName());
        } else {
            body.visitTypeInsn(Opcodes.CHECKCAST, boxed);
            body.visitMethodInsn(Opcodes.INVOKEVIRTUAL, boxed, type.getClassName() + "Value",
                    "()" + type.getDescriptor(), false);
        }
    }
}
