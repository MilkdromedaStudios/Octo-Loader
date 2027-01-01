package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * {@code ForgeRegistries}' lookup of each registry, answering the game's own
 * ({@link studios.milkdromeda.octo.bridge.forge.ForgeRegistryViews}) where the
 * game has one of that name.
 */
public final class ForgeRegistriesHook implements Transformer {
    private static final String REGISTRIES = "net/minecraftforge/registries/ForgeRegistries";
    private static final String VIEWS = "studios/milkdromeda/octo/bridge/forge/ForgeRegistryViews";
    private static final String KEY = "(Lnet/minecraft/resources/ResourceKey;)";

    @Override
    public String name() {
        return "forge-registries";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(REGISTRIES);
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
                MethodVisitor delegate = super.visitMethod(access, name, descriptor, signature, exceptions);

                if (!name.equals("active") || !descriptor.startsWith(KEY) || (access & Opcodes.ACC_STATIC) == 0) {
                    return delegate;
                }

                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.ARETURN) {
                            visitVarInsn(Opcodes.ALOAD, 0);
                            visitMethodInsn(Opcodes.INVOKESTATIC, VIEWS, "of",
                                    "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false);
                            visitTypeInsn(Opcodes.CHECKCAST, Type.getReturnType(descriptor).getInternalName());
                            changed[0] = true;
                        }

                        super.visitInsn(opcode);
                    }
                };
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }
}
