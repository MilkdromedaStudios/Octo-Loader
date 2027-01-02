package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Opens what a loader API's class keeps to itself and its nested classes.
 *
 * <p>A nested class today's API dropped comes from an older one, next to an
 * outer class of today's that does not count it as its own, so that the first
 * private method it used ended it: {@code Capabilities.ItemHandler} names
 * itself with its outer class's {@code create}. Only what is static, and
 * constructors: an instance method made public could be overridden unasked.
 */
public final class ApiNests implements Transformer {
    @Override
    public String name() {
        return "api-nests";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.startsWith("net/neoforged/neoforge/") || className.startsWith("net/minecraftforge/");
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        boolean[] changed = { false };

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            private int open(int access, boolean opens) {
                if (!opens || (access & Opcodes.ACC_PRIVATE) == 0 || (access & Opcodes.ACC_SYNTHETIC) != 0) {
                    return access;
                }

                changed[0] = true;
                return access & ~Opcodes.ACC_PRIVATE | Opcodes.ACC_PUBLIC;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return super.visitMethod(open(access, (access & Opcodes.ACC_STATIC) != 0 || name.equals("<init>")),
                        name, descriptor, signature, exceptions);
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                return super.visitField(open(access, (access & Opcodes.ACC_STATIC) != 0), name, descriptor, signature,
                        value);
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }
}
