package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/**
 * An entity with no renderer is not drawn, rather than ending the game.
 *
 * <p>The game takes for granted that every entity type has a renderer, and
 * asks the one it gets whether to draw before checking there is one: an
 * entity a mod registered and never gave a renderer — or whose renderer
 * could not be made here — was a {@code NullPointerException} in the middle
 * of a frame, and the client crashed the moment one came into view. It is
 * named once in the log ({@code studios.milkdromeda.octo.bridge.client.MissingRenderers})
 * and skipped.
 *
 * <p>A mod's renderer that fails on a mob ended the game the same way. It is
 * given up on, and something else draws the mob
 * ({@code studios.milkdromeda.octo.bridge.client.RendererProviders#failed}).
 */
public final class EntityRendererGuard implements Transformer {
    private static final String DISPATCHER = "net/minecraft/client/renderer/entity/EntityRenderDispatcher";
    private static final String POSE_STACK = "com/mojang/blaze3d/vertex/PoseStack";
    private static final String PROVIDERS = "studios/milkdromeda/octo/bridge/client/RendererProviders";
    private static final String DRAWING = "studios/milkdromeda/octo/bridge/client/LegacyRenderers";
    private static final String SHOULD_RENDER = "(Lnet/minecraft/world/entity/Entity;"
            + "Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z";

    @Override
    public String name() {
        return "entity-renderer-guard";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.equals(DISPATCHER);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);

        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                MethodVisitor delegate = super.visitMethod(access, name, descriptor, signature, exceptions);

                if (!name.equals("shouldRender") || !descriptor.equals(SHOULD_RENDER)) {
                    return delegate;
                }

                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        Label known = new Label();
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitVarInsn(Opcodes.ALOAD, 1);
                        super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, DISPATCHER, "getRenderer",
                                "(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
                                false);
                        super.visitJumpInsn(Opcodes.IFNONNULL, known);
                        super.visitVarInsn(Opcodes.ALOAD, 1);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                "studios/milkdromeda/octo/bridge/client/MissingRenderers", "report",
                                "(Ljava/lang/Object;)V", false);
                        super.visitInsn(Opcodes.ICONST_0);
                        super.visitInsn(Opcodes.IRETURN);
                        super.visitLabel(known);
                        super.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                    }
                };
            }
        }, 0);

        return surviving(writer.toByteArray());
    }

    /** In {@code submit}, before what it caught is made into a crash report: whether the game can go on. */
    private static byte[] surviving(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        boolean changed = false;

        for (MethodNode method : node.methods) {
            Type[] taken = Type.getArgumentTypes(method.desc);

            if (!method.name.equals("submit") || (method.access & Opcodes.ACC_STATIC) != 0 || taken.length < 2
                    || taken[0].getSort() != Type.OBJECT) {
                continue;
            }

            int pose = -1;
            int slot = 1;

            for (Type one : taken) {
                if (one.getSort() == Type.OBJECT && one.getInternalName().equals(POSE_STACK)) {
                    pose = slot;
                }

                slot += one.getSize();
            }

            for (TryCatchBlockNode caught : method.tryCatchBlocks) {
                if (pose < 0 || !"java/lang/Throwable".equals(caught.type)) {
                    continue;
                }

                AbstractInsnNode at = caught.handler;

                while (at != null && !(at instanceof FrameNode)) {
                    at = at.getNext();
                }

                if (!(at instanceof FrameNode frame) || !(nextReal(at) instanceof VarInsnNode kept)
                        || kept.getOpcode() != Opcodes.ASTORE) {
                    continue;
                }

                // How deep the poses were, to leave them as they came.
                int depth = method.maxLocals;
                method.maxLocals += 1;
                InsnList before = new InsnList();
                before.add(new VarInsnNode(Opcodes.ALOAD, pose));
                before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, DRAWING, "depth", "(Ljava/lang/Object;)I", false));
                before.add(new VarInsnNode(Opcodes.ISTORE, depth));
                method.instructions.insert(before);

                InsnList asked = new InsnList();
                LabelNode goOn = new LabelNode();
                asked.add(new VarInsnNode(Opcodes.ALOAD, 1));
                asked.add(new VarInsnNode(Opcodes.ALOAD, pose));
                asked.add(new VarInsnNode(Opcodes.ILOAD, depth));
                asked.add(new VarInsnNode(Opcodes.ALOAD, 0));
                asked.add(new VarInsnNode(Opcodes.ALOAD, kept.var));
                asked.add(new MethodInsnNode(Opcodes.INVOKESTATIC, PROVIDERS, "failed",
                        "(Ljava/lang/Object;Ljava/lang/Object;ILjava/lang/Object;Ljava/lang/Throwable;)Z", false));
                asked.add(new JumpInsnNode(Opcodes.IFEQ, goOn));
                asked.add(new InsnNode(Opcodes.RETURN));
                asked.add(goOn);
                List<Object> locals = with(frame.local, kept.var, "java/lang/Throwable");
                asked.add(new FrameNode(Opcodes.F_NEW, locals.size(), locals.toArray(), 0, new Object[0]));
                method.instructions.insert(kept, asked);

                // Kept in a slot of its own, which every frame then says.
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn instanceof FrameNode one) {
                        one.local = with(one.local, depth, Opcodes.INTEGER);
                    }
                }

                changed = true;
                break;
            }
        }

        if (!changed) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode from) {
        AbstractInsnNode at = from.getNext();

        while (at != null && at.getOpcode() < 0) {
            at = at.getNext();
        }

        return at;
    }

    /** A frame's locals with one more, in the slot it is kept in. */
    private static List<Object> with(List<Object> locals, int slot, Object type) {
        List<Object> out = new ArrayList<>();
        int at = 0;

        for (Object local : locals == null ? List.of() : locals) {
            if (at == slot) {
                break;
            }

            out.add(local);
            at += local == Opcodes.LONG || local == Opcodes.DOUBLE ? 2 : 1;
        }

        while (at++ < slot) {
            out.add(Opcodes.TOP);
        }

        out.add(type);
        return out;
    }
}
