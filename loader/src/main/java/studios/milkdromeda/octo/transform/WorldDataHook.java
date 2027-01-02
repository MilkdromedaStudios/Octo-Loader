package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.util.Set;

/**
 * Puts Octo between the game and the registries it loads a world from.
 *
 * <p>The load itself goes through {@link studios.milkdromeda.octo.bridge.WorldData},
 * which makes it again without an older mod's entry the game refused, and the
 * lists of what is loaded and told to clients can be added to, which is how a
 * mod has a registry of its own filled from data. Such a registry's files are
 * under its mod's name, where NeoForge and Fabric both keep them; the game
 * looks by the registry's own name alone.
 */
public final class WorldDataHook implements Transformer {
    private static final String OWNER = "net/minecraft/resources/RegistryDataLoader";
    private static final String BRIDGE = "studios/milkdromeda/octo/bridge/WorldData";
    private static final String FACTORY = OWNER + "$LoaderFactory";
    private static final String KEPT = "octo$load";
    private static final String REPORT = "logErrors";
    private static final String REGISTRIES = "net/minecraft/core/registries/Registries";
    private static final String DATA_REGISTRIES = "studios/milkdromeda/octo/bridge/DataRegistries";
    private static final Set<String> LISTS = Set.of("WORLD_REGISTRIES", "SYNCHRONIZED_REGISTRIES");

    @Override
    public String name() {
        return "world-data-hook";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(OWNER) || className.equals(REGISTRIES);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);

        if (className.equals(REGISTRIES)) {
            reader.accept(underItsName(writer), 0);
            return writer.toByteArray();
        }

        String[] load = new String[1];
        String[] report = new String[1];

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                String kept = name;

                if (name.equals("load") && (access & Opcodes.ACC_STATIC) != 0
                        && descriptor.startsWith("(L" + FACTORY + ";")) {
                    load[0] = descriptor;
                    kept = KEPT;
                }

                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, kept, descriptor, signature,
                        exceptions)) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor,
                            boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC && owner.equals(OWNER) && called.equals(REPORT)
                                && calledDescriptor.startsWith("(Ljava/util/Map;)L")) {
                            report[0] = calledDescriptor;
                            super.visitMethodInsn(opcode, owner, "octo$" + REPORT, calledDescriptor, isInterface);
                        } else {
                            super.visitMethodInsn(opcode, owner, called, calledDescriptor, isInterface);
                        }
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String fieldDescriptor) {
                        if (opcode == Opcodes.PUTSTATIC && owner.equals(OWNER) && LISTS.contains(field)
                                && fieldDescriptor.equals("Ljava/util/List;")) {
                            super.visitLdcInsn(field);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, DATA_REGISTRIES, "open",
                                    "(Ljava/util/List;Ljava/lang/String;)Ljava/util/List;", false);
                        }

                        super.visitFieldInsn(opcode, owner, field, fieldDescriptor);
                    }
                };
            }

            @Override
            public void visitEnd() {
                if (load[0] != null) {
                    writeLoad(cv, load[0]);
                }

                if (report[0] != null) {
                    writeReport(cv, report[0]);
                }

                super.visitEnd();
            }
        }, 0);

        return writer.toByteArray();
    }

    private static ClassVisitor underItsName(ClassVisitor writer) {
        return new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);

                if (!name.equals("registryDirPath") || (access & Opcodes.ACC_STATIC) == 0
                        || !descriptor.endsWith(")Ljava/lang/String;")) {
                    return method;
                }

                return new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.ARETURN) {
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, DATA_REGISTRIES, "directory",
                                    "(Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/String;", false);
                        }

                        super.visitInsn(opcode);
                    }
                };
            }
        };
    }

    private static void writeLoad(ClassVisitor writer, String descriptor) {
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "load", descriptor, null,
                null);
        method.visitCode();
        method.visitLdcInsn(Type.getObjectType(OWNER));

        for (int i = 0; i < 4; i++) {
            method.visitVarInsn(Opcodes.ALOAD, i);
        }

        method.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "load", "(Ljava/lang/Class;Ljava/lang/Object;"
                + "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
        method.visitTypeInsn(Opcodes.CHECKCAST, Type.getReturnType(descriptor).getInternalName());
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
    }

    /** The game's report of a failed load, unless it is made again: then nothing to report, and nothing to read. */
    private static void writeReport(ClassVisitor writer, String descriptor) {
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "octo$" + REPORT,
                descriptor, null, null);
        method.visitCode();
        Label report = new Label();
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "failed", "(Ljava/util/Map;)Z", false);
        method.visitJumpInsn(Opcodes.IFEQ, report);
        method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Map", "of", "()Ljava/util/Map;", true);
        method.visitMethodInsn(Opcodes.INVOKESTATIC, OWNER, "createReportWithBriefInfo", descriptor, false);
        method.visitInsn(Opcodes.ARETURN);
        method.visitLabel(report);
        method.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitMethodInsn(Opcodes.INVOKESTATIC, OWNER, REPORT, descriptor, false);
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
    }
}
