package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import studios.milkdromeda.octo.mod.ModFormat;

import java.util.List;

/**
 * The client a mod kept a hold of before there was one.
 *
 * <p>Forge and NeoForge make a mod while the client is being made, and {@code
 * Minecraft.getInstance()} answers it by then. Octo makes them earlier, as a
 * game that is not patched leaves no place in the middle of its constructor:
 * the field Create's value boxes keep the client in was filled with nothing,
 * and every tick after failed on it. Where such a field is read and holds
 * nothing, the client is asked for again.
 */
public final class LateMinecraft implements Transformer {
    private static final String MINECRAFT = "net/minecraft/client/Minecraft";
    private static final String DESCRIPTOR = "L" + MINECRAFT + ";";
    private static final String LATE = "studios/milkdromeda/octo/bridge/client/LateClient";

    private static final ByteScan USES = new ByteScan(List.of(DESCRIPTOR));

    @Override
    public String name() {
        return "late-minecraft";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && (context.mod().format() == ModFormat.FORGE
                || context.mod().format() == ModFormat.NEOFORGE);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        if (!USES.matches(bytes)) {
            return bytes;
        }

        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        boolean[] changed = { false };

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9,
                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field, String type) {
                        super.visitFieldInsn(opcode, owner, field, type);

                        if ((opcode == Opcodes.GETFIELD || opcode == Opcodes.GETSTATIC) && type.equals(DESCRIPTOR)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, LATE, "minecraft",
                                    "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, MINECRAFT);
                            changed[0] = true;
                        }
                    }
                };
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }
}
