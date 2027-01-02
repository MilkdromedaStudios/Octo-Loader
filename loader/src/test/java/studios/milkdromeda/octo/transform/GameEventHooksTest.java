package studios.milkdromeda.octo.transform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.List;

@DisplayName("The game tells mods what happens")
class GameEventHooksTest {
    private static final String SERVER = "net/minecraft/server/MinecraftServer";

    @Test
    @DisplayName("a level is told of once the server has it")
    void levels() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, SERVER, null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PROTECTED, "createLevels", "()V", null, null);
        method.visitCode();
        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitFieldInsn(Opcodes.GETFIELD, SERVER, "levels", "Ljava/util/Map;");
        method.visitInsn(Opcodes.ACONST_NULL);
        method.visitInsn(Opcodes.ACONST_NULL);
        method.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/Map", "put",
                "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", true);
        method.visitInsn(Opcodes.POP);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        writer.visitEnd();

        byte[] hooked = new GameEventHooks().transform(SERVER.replace('/', '.'), writer.toByteArray(), null);

        if (hooked.length == writer.toByteArray().length) {
            hooked = new GameEventHooks().transform(SERVER, writer.toByteArray(), null);
        }

        List<String> calls = new ArrayList<>();
        new ClassReader(hooked).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor,
                            boolean isInterface) {
                        calls.add(called);
                    }
                };
            }
        }, 0);

        assertEquals(List.of("put", "levelsAdded", "levelsAdded"), calls);
    }
}
