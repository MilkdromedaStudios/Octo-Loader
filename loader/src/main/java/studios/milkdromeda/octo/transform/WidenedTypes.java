package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.MethodRemapper;
import org.objectweb.asm.commons.Remapper;

import java.util.Map;

/**
 * Reads a type as the one that took its place above others.
 *
 * <p>A chest boat was a boat until 1.21.2; both are an {@code AbstractBoat}
 * since, which has all that a boat had. A mod that keeps either in a {@code
 * Boat} does not verify now: The Aether's boat items could not be made. What
 * such a mod says of a {@code Boat} is meant of the wider type, other than
 * what it extends and what it makes.
 */
public final class WidenedTypes implements Transformer {
    private static final String BOATS = "net/minecraft/world/entity/vehicle/boat/";
    private static final Map<String, String> WIDENED = Map.of(BOATS + "Boat", BOATS + "AbstractBoat",
            BOATS + "ChestBoat", BOATS + "AbstractChestBoat");
    private static final ByteScan NAMED = new ByteScan(java.util.List.copyOf(WIDENED.keySet()));

    private final MemberIndex index;

    public WidenedTypes(MemberIndex index) {
        this.index = index;
    }

    /** The type a mixin into this one is meant for, which may be itself. */
    public static String of(String internalName) {
        return WIDENED.getOrDefault(internalName, internalName);
    }

    @Override
    public String name() {
        return "widened-types";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && context.mod().isFromAnotherVersion();
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        if (!NAMED.matches(bytes)) {
            return bytes;
        }

        Remapper widen = new Remapper(Opcodes.ASM9) {
            @Override
            public String map(String internalName) {
                String wider = WIDENED.get(internalName);
                return wider != null && index.exists(wider) ? wider : internalName;
            }
        };
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassRemapper(Opcodes.ASM9, writer, widen) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                    String[] interfaces) {
                // Extends what it does; its own methods' super calls go there.
                cv.visit(version, access, name, signature, superName, interfaces);
                this.className = name;
            }

            @Override
            public void visitInnerClass(String name, String outerName, String innerName, int access) {
                cv.visitInnerClass(name, outerName, innerName, access);
            }

            @Override
            protected MethodVisitor createMethodRemapper(MethodVisitor method) {
                return new MethodRemapper(Opcodes.ASM9, method, widen) {
                    @Override
                    public void visitTypeInsn(int opcode, String type) {
                        if (opcode == Opcodes.NEW) {
                            mv.visitTypeInsn(opcode, type);
                        } else {
                            super.visitTypeInsn(opcode, type);
                        }
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String descriptor,
                            boolean isInterface) {
                        // The game's own methods take what they take.
                        mv.visitMethodInsn(opcode, opcode == Opcodes.INVOKEVIRTUAL ? widen.mapType(owner) : owner, name,
                                isGame(owner) ? descriptor : widen.mapMethodDesc(descriptor), isInterface);
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        String wider = widen.mapType(owner);
                        boolean there = !wider.equals(owner) && opcode != Opcodes.GETSTATIC
                                && opcode != Opcodes.PUTSTATIC && index.hasField(wider, name, descriptor);
                        mv.visitFieldInsn(opcode, there ? wider : owner, name,
                                isGame(owner) ? descriptor : widen.mapDesc(descriptor));
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                            Object... arguments) {
                        Object[] mapped = arguments.clone();

                        for (int i = 0; i < mapped.length; i++) {
                            if (mapped[i] instanceof Handle handle) {
                                mapped[i] = handle(handle);
                            } else if (mapped[i] instanceof Type type) {
                                mapped[i] = widen.mapValue(type);
                            }
                        }

                        mv.visitInvokeDynamicInsn(name, widen.mapMethodDesc(descriptor), bootstrap, mapped);
                    }

                    private Handle handle(Handle handle) {
                        String owner = handle.getTag() == Opcodes.H_INVOKEVIRTUAL ? widen.mapType(handle.getOwner())
                                : handle.getOwner();
                        String descriptor = handle.getDesc();

                        if (!isGame(handle.getOwner())) {
                            descriptor = descriptor.charAt(0) == '(' ? widen.mapMethodDesc(descriptor)
                                    : widen.mapDesc(descriptor);
                        }

                        return new Handle(handle.getTag(), owner, handle.getName(), descriptor, handle.isInterface());
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    private static boolean isGame(String owner) {
        return owner.startsWith("net/minecraft/") || owner.startsWith("com/mojang/");
    }
}
