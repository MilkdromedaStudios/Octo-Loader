package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Has the {@code NetworkDirection} of Forge's older channels make this game's
 * packets ({@link studios.milkdromeda.octo.bridge.forge.OldForgeNetwork}): its
 * own allocates a packet the game's patches gave a channel, a buffer and an
 * index, which no packet here has.
 */
public final class OldForgeNetworkHook implements Transformer {
    private static final String DIRECTION = "net/minecraftforge/network/NetworkDirection";
    private static final String HELPER = "studios/milkdromeda/octo/bridge/forge/OldForgeNetwork";

    @Override
    public String name() {
        return "old-forge-network";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(DIRECTION);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        boolean[] changed = { false };

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);

                if (!name.equals("buildPacket") || !descriptor.startsWith("(Lorg/apache/commons/lang3/tuple/Pair;L")
                        || Type.getArgumentCount(descriptor) != 2) {
                    return method;
                }

                method.visitCode();
                method.visitVarInsn(Opcodes.ALOAD, 0);
                method.visitVarInsn(Opcodes.ALOAD, 1);
                method.visitVarInsn(Opcodes.ALOAD, 2);
                method.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, "buildPacket",
                        "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                method.visitTypeInsn(Opcodes.CHECKCAST, Type.getReturnType(descriptor).getInternalName());
                method.visitInsn(Opcodes.ARETURN);
                method.visitMaxs(3, 3);
                method.visitEnd();
                changed[0] = true;
                return null;
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }
}
