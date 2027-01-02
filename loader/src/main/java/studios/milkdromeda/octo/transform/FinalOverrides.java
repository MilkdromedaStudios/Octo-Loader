package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import studios.milkdromeda.octo.util.OctoLog;

/**
 * Steps a translated mod's method out of the way of one the game has made final.
 *
 * <p>Mojang finalises methods that mods used to override: {@code Item.getDescriptionId()}
 * is final in 26.x, its answer coming from the item's components, and Create's
 * {@code BlazeBurnerBlockItem} overriding it is a class the JVM refuses to
 * define, which took every block Create registers down with it. The mod's
 * method is renamed, so it no longer overrides anything: the class loads, the
 * game's own method answers, and only that one customisation is lost.
 */
public final class FinalOverrides implements Transformer {
    private static final OctoLog LOG = OctoLog.of(FinalOverrides.class);
    static final String PREFIX = "octo$final$";

    /**
     * The interfaces a class gains with a method moved aside that the game's
     * own asks for first: a model's way of drawing itself.
     */
    private static final java.util.Map<String, String> ASKED = java.util.Map.of(
            "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            "octo/game/client/OldModels$Drawn",
            "root()Lnet/minecraft/client/model/geom/ModelPart;", "octo/game/client/OldModels$Rooted");

    private final MemberIndex index;

    public FinalOverrides(MemberIndex index) {
        this.index = index;
    }

    @Override
    public String name() {
        return "final-overrides";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && context.mod().isFromAnotherVersion();
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        String superName = reader.getSuperName();

        if (superName == null || superName.equals("java/lang/Object")
                || (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, 0);
        boolean[] changed = { false };
        java.util.Set<String> moved = new java.util.HashSet<>();
        java.util.Set<String> gained = new java.util.LinkedHashSet<>();

        // What an earlier pass over the class, as it was rebuilt, moved already.
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                if (name.startsWith(PREFIX)) {
                    moved.add(name.substring(PREFIX.length()) + descriptor);
                } else if (ASKED.containsKey(name + descriptor)
                        && (access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0
                        && overridesFinal(superName, name, descriptor)
                        && index.shape(ASKED.get(name + descriptor)) != null) {
                    gained.add(ASKED.get(name + descriptor));
                }

                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String parent,
                    String[] interfaces) {
                java.util.Set<String> all = new java.util.LinkedHashSet<>(java.util.List.of(interfaces));
                all.addAll(gained);
                super.visit(version, access, name, all.size() == interfaces.length ? signature : null, parent,
                        all.toArray(String[]::new));
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                if ((access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0 && !name.startsWith("<")
                        && overridesFinal(superName, name, descriptor)) {
                    changed[0] = true;

                    // The method and the bridge the compiler wrote for it,
                    // or two names the game has since made one: both would
                    // land on the same new name, and a class cannot have
                    // that. The first keeps it; the other goes.
                    if (!moved.add(name + descriptor)) {
                        return null;
                    }

                    LOG.info("{}.{} overrides a method this Minecraft has made final; it is kept under another "
                            + "name and the game's own answers", className.replace('/', '.'), name);
                    return calls(super.visitMethod(access & ~Opcodes.ACC_PROTECTED | Opcodes.ACC_PUBLIC, PREFIX + name,
                            descriptor, signature, exceptions));
                }

                return calls(super.visitMethod(access, name, descriptor, signature, exceptions));
            }

            /** A call to the same method of a mod's class above this one: it was moved there as well. */
            private MethodVisitor calls(MethodVisitor out) {
                return new MethodVisitor(Opcodes.ASM9, out) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String descriptor,
                            boolean isInterface) {
                        if (opcode == Opcodes.INVOKESPECIAL && !name.startsWith("<") && !owner.equals(className)
                                && isMoved(owner, name, descriptor)) {
                            changed[0] = true;
                            super.visitMethodInsn(opcode, owner, PREFIX + name, descriptor, isInterface);
                            return;
                        }

                        super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    }
                };
            }
        }, 0);

        return changed[0] ? writer.toByteArray() : bytes;
    }

    /** Whether the nearest declaration of a method from a class up is a mod's that overrides the game's final one. */
    private boolean isMoved(String owner, String name, String descriptor) {
        for (String type = owner; type != null; ) {
            MemberIndex.Shape shape = index.shape(type);

            if (shape == null) {
                return false;
            }

            if (shape.methods().contains(PREFIX + name + descriptor)) {
                return true;
            }

            if (shape.methods().contains(name + descriptor)) {
                return shape.superName() != null && overridesFinal(shape.superName(), name, descriptor);
            }

            type = shape.superName();
        }

        return false;
    }

    private boolean overridesFinal(String superName, String name, String descriptor) {
        Integer access = index.methodAccess(superName, name, descriptor);
        return access != null && (access & Opcodes.ACC_FINAL) != 0 && (access & Opcodes.ACC_PRIVATE) == 0;
    }
}
