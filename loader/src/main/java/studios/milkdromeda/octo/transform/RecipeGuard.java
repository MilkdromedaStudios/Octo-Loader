package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Has the game's recipe lists made through {@code Recipes}, where one recipe's failure is its own. */
public final class RecipeGuard implements Transformer {
    private static final String CRAFTING = "net/minecraft/world/item/crafting/";
    private static final String BUILDER = "com/google/common/collect/ImmutableMultimap$Builder";
    private static final String HELPER = "studios/milkdromeda/octo/bridge/Recipes";

    @Override
    public String name() {
        return "recipe-guard";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(CRAFTING + "RecipeMap") || className.equals(CRAFTING + "RecipeManager");
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9,
                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String desc,
                            boolean isInterface) {
                        if (owner.equals(BUILDER) && method.equals("put")
                                && desc.startsWith("(Ljava/lang/Object;Ljava/lang/Object;)")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, "sort", "(Ljava/lang/Object;"
                                    + "Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, BUILDER);
                        } else if (owner.equals(CRAFTING + "Recipe") && method.equals("display")
                                && desc.equals("()Ljava/util/List;")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER, "display",
                                    "(Ljava/lang/Object;)Ljava/util/List;", false);
                        } else {
                            super.visitMethodInsn(opcode, owner, method, desc, isInterface);
                        }
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }
}
