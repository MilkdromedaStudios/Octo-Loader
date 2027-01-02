package studios.milkdromeda.octo.transform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import studios.milkdromeda.octo.mod.Side;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("What a mod marks for one side is not there on the other")
class SideOnlyTest {
    private static final String NAME = "test/Link";

    private static byte[] mod(String mark, String sideType) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, NAME, null, "java/lang/Object", null);
        method(writer, "place", null, null, false);
        method(writer, "clientTick", mark, sideType, true);
        method(writer, "lambda$clientTick$0", null, null, false);
        method(writer, "lambda$place$1", null, null, false);
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void method(ClassWriter writer, String name, String mark, String sideType, boolean lambda) {
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_STATIC, name, "()V", null, null);

        if (mark != null) {
            AnnotationVisitor annotation = method.visitAnnotation(mark, true);
            annotation.visitEnum("value", sideType, "CLIENT");
            annotation.visitEnd();
        }

        method.visitCode();

        if (lambda) {
            method.visitInvokeDynamicInsn("run", "()Ljava/lang/Runnable;",
                    new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory", "()V", false),
                    Type.getType("()V"), new Handle(Opcodes.H_INVOKESTATIC, NAME, "lambda$clientTick$0", "()V", false),
                    Type.getType("()V"));
            method.visitInsn(Opcodes.POP);
        }

        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(1, 0);
        method.visitEnd();
    }

    private static List<String> left(byte[] mod, Side side) {
        ClassNode node = new ClassNode();
        new ClassReader(new SideOnly(side).transform(NAME, mod, null)).accept(node, 0);
        return node.methods.stream().map(method -> method.name).toList();
    }

    @Test
    @DisplayName("a server has neither the client's method nor its lambda")
    void server() {
        assertEquals(List.of("place", "lambda$place$1"), left(mod("Lnet/neoforged/api/distmarker/OnlyIn;",
                "Lnet/neoforged/api/distmarker/Dist;"), Side.SERVER));
        assertEquals(List.of("place", "lambda$place$1"), left(mod("Lnet/fabricmc/api/Environment;",
                "Lnet/fabricmc/api/EnvType;"), Side.SERVER));
    }

    @Test
    @DisplayName("the client has all of it")
    void client() {
        assertEquals(4, left(mod("Lnet/minecraftforge/api/distmarker/OnlyIn;",
                "Lnet/minecraftforge/api/distmarker/Dist;"), Side.CLIENT).size());
    }
}
