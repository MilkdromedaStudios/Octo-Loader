package studios.milkdromeda.octo.transform;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Makes the game classes Forge attaches capabilities to its capability
 * providers, answered by {@link studios.milkdromeda.octo.bridge.forge.AttachedCapabilities},
 * and has a {@code CapabilityToken} say what it is for.
 */
public final class AttachedCapabilitiesHook implements Transformer {
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final Set<String> HOLDERS = Set.of(ENTITY, "net/minecraft/world/level/block/entity/BlockEntity",
            "net/minecraft/world/level/Level", "net/minecraft/world/level/chunk/LevelChunk",
            "net/minecraft/world/item/ItemStack");
    private static final String CAPABILITIES = "net/minecraftforge/common/capabilities/";
    private static final String TOKEN = CAPABILITIES + "CapabilityToken";
    private static final String GET = "(L" + CAPABILITIES + "Capability;Lnet/minecraft/core/Direction;)"
            + "Lnet/minecraftforge/common/util/LazyOptional;";
    private static final String HELPER = "studios/milkdromeda/octo/bridge/forge/AttachedCapabilities";
    private static final String HOLDER = HELPER + "$Holder";
    private static final String FIELD = "octo$capabilities";
    private static final String OUTPUT = "(Lnet/minecraft/world/level/storage/ValueOutput;)V";
    private static final String INPUT = "(Lnet/minecraft/world/level/storage/ValueInput;)V";

    @Override
    public String name() {
        return "attached-capabilities";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(TOKEN) || HOLDERS.contains(className);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);

        if (List.of(reader.getInterfaces()).contains(HOLDER)) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(className.equals(TOKEN) ? new Token(writer) : new Provider(writer, className), 0);
        return writer.toByteArray();
    }

    private static final class Token extends ClassVisitor {
        Token(ClassVisitor delegate) {
            super(Opcodes.ASM9, delegate);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
            MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);

            if (!name.equals("getType") || !descriptor.equals("()Ljava/lang/String;")) {
                return method;
            }

            method.visitCode();
            method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, "typeOf", "(Ljava/lang/Object;)Ljava/lang/String;",
                    false);
            method.visitInsn(Opcodes.ARETURN);
            method.visitMaxs(1, 1);
            method.visitEnd();
            return null;
        }
    }

    private static final class Provider extends ClassVisitor {
        private final String owner;
        private final Set<String> declared = new java.util.HashSet<>();

        Provider(ClassVisitor delegate, String owner) {
            super(Opcodes.ASM9, delegate);
            this.owner = owner;
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName,
                String[] interfaces) {
            List<String> faces = new ArrayList<>(List.of(interfaces));
            String more = signature;

            for (String face : List.of(HOLDER, CAPABILITIES + "ICapabilityProvider")) {
                faces.add(face);
                more = more == null ? null : more + "L" + face + ";";
            }

            super.visit(version, access, name, more, superName, faces.toArray(String[]::new));
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
            declared.add(name + descriptor);
            MethodVisitor delegate = super.visitMethod(access, name, descriptor, signature, exceptions);
            boolean save = name.equals("saveWithoutId") && descriptor.equals(OUTPUT);

            if (!owner.equals(ENTITY) || !save && !(name.equals("load") && descriptor.equals(INPUT))) {
                return delegate;
            }

            return new MethodVisitor(Opcodes.ASM9, delegate) {
                @Override
                public void visitCode() {
                    super.visitCode();
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    super.visitVarInsn(Opcodes.ALOAD, 1);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, save ? "save" : "load",
                            "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                }
            };
        }

        @Override
        public void visitEnd() {
            super.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_TRANSIENT, FIELD,
                    "Ljava/lang/Object;", null, null).visitEnd();

            MethodVisitor read = super.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, FIELD,
                    "()Ljava/lang/Object;", null, null);
            read.visitCode();
            read.visitVarInsn(Opcodes.ALOAD, 0);
            read.visitFieldInsn(Opcodes.GETFIELD, owner, FIELD, "Ljava/lang/Object;");
            read.visitInsn(Opcodes.ARETURN);
            read.visitMaxs(1, 1);
            read.visitEnd();

            MethodVisitor write = super.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, FIELD,
                    "(Ljava/lang/Object;)V", null, null);
            write.visitCode();
            write.visitVarInsn(Opcodes.ALOAD, 0);
            write.visitVarInsn(Opcodes.ALOAD, 1);
            write.visitFieldInsn(Opcodes.PUTFIELD, owner, FIELD, "Ljava/lang/Object;");
            write.visitInsn(Opcodes.RETURN);
            write.visitMaxs(2, 2);
            write.visitEnd();

            if (!declared.contains("getCapability" + GET)) {
                MethodVisitor get = super.visitMethod(Opcodes.ACC_PUBLIC, "getCapability", GET, null, null);
                get.visitCode();
                get.visitVarInsn(Opcodes.ALOAD, 0);
                get.visitVarInsn(Opcodes.ALOAD, 1);
                get.visitVarInsn(Opcodes.ALOAD, 2);
                get.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, "get",
                        "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                get.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraftforge/common/util/LazyOptional");
                get.visitInsn(Opcodes.ARETURN);
                get.visitMaxs(3, 3);
                get.visitEnd();
            }

            // Nothing attached goes stale here, so there is nothing to withdraw or bring back.
            for (String name : List.of("invalidateCaps", "reviveCaps")) {
                if (!declared.contains(name + "()V")) {
                    MethodVisitor none = super.visitMethod(Opcodes.ACC_PUBLIC, name, "()V", null, null);
                    none.visitCode();
                    none.visitInsn(Opcodes.RETURN);
                    none.visitMaxs(0, 1);
                    none.visitEnd();
                }
            }

            super.visitEnd();
        }
    }
}
