package studios.milkdromeda.octo.mixin;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Takes a shadow out of a mixin that its target has in another form, and has
 * the mixin reach for it on the target itself.
 *
 * <p>Mixin resolves a shadow to the same name and type or fails the whole
 * mixin. A plain reference to the target's member needs no resolving, and one
 * to a member the game has changed is what the rest of Octo's pipeline makes
 * over. Each use goes through a static method of the mixin's own, which takes
 * the receiver first: the stack at the use is the same either way.
 */
final class ShadowForwards {
    private ShadowForwards() {
    }

    static boolean method(ClassNode mixin, MethodNode shadow, String target, String name) {
        if ((mixin.access & Opcodes.ACC_INTERFACE) != 0) {
            return false;
        }

        boolean isStatic = (shadow.access & Opcodes.ACC_STATIC) != 0;
        String descriptor = isStatic ? shadow.desc : "(Ljava/lang/Object;" + shadow.desc.substring(1);
        MethodNode forward = forward(mixin, "call", descriptor);
        int slot = receiver(forward, isStatic, target);

        for (Type argument : Type.getArgumentTypes(shadow.desc)) {
            forward.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slot);
            slot += argument.getSize();
        }

        forward.visitMethodInsn(isStatic ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL, target, name, shadow.desc,
                false);
        forward.visitInsn(Type.getReturnType(shadow.desc).getOpcode(Opcodes.IRETURN));
        forward.visitMaxs(slot + 2, slot);

        for (MethodNode method : mixin.methods) {
            for (AbstractInsnNode insn = first(method); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(mixin.name)
                        && call.name.equals(shadow.name) && call.desc.equals(shadow.desc)) {
                    call.setOpcode(Opcodes.INVOKESTATIC);
                    call.name = forward.name;
                    call.desc = descriptor;
                    call.itf = false;
                } else if (insn instanceof InvokeDynamicInsnNode dynamic) {
                    for (int i = 0; i < dynamic.bsmArgs.length; i++) {
                        if (dynamic.bsmArgs[i] instanceof Handle handle && handle.getOwner().equals(mixin.name)
                                && handle.getName().equals(shadow.name) && handle.getDesc().equals(shadow.desc)) {
                            dynamic.bsmArgs[i] = new Handle(Opcodes.H_INVOKESTATIC, mixin.name, forward.name,
                                    descriptor, false);
                        }
                    }
                }
            }
        }

        mixin.methods.remove(shadow);
        mixin.methods.add(forward);
        return true;
    }

    static boolean field(ClassNode mixin, FieldNode shadow, String target, String name) {
        if ((mixin.access & Opcodes.ACC_INTERFACE) != 0) {
            return false;
        }

        boolean isStatic = (shadow.access & Opcodes.ACC_STATIC) != 0;
        Type type = Type.getType(shadow.desc);
        Map<Boolean, MethodNode> made = new HashMap<>();

        for (MethodNode method : List.copyOf(mixin.methods)) {
            for (AbstractInsnNode insn = first(method); insn != null; ) {
                AbstractInsnNode next = insn.getNext();

                if (insn instanceof FieldInsnNode field && field.owner.equals(mixin.name)
                        && field.name.equals(shadow.name) && field.desc.equals(shadow.desc)) {
                    boolean reading = field.getOpcode() == Opcodes.GETFIELD || field.getOpcode() == Opcodes.GETSTATIC;
                    MethodNode forward = made.computeIfAbsent(reading, key -> {
                        String receiver = isStatic ? "(" : "(Ljava/lang/Object;";
                        MethodNode out = forward(mixin, reading ? "get" : "set",
                                reading ? receiver + ")" + shadow.desc : receiver + shadow.desc + ")V");
                        int slot = receiver(out, isStatic, target);

                        if (!reading) {
                            out.visitVarInsn(type.getOpcode(Opcodes.ILOAD), slot);
                            slot += type.getSize();
                        }

                        out.visitFieldInsn(reading ? isStatic ? Opcodes.GETSTATIC : Opcodes.GETFIELD
                                : isStatic ? Opcodes.PUTSTATIC : Opcodes.PUTFIELD, target, name, shadow.desc);
                        out.visitInsn(reading ? type.getOpcode(Opcodes.IRETURN) : Opcodes.RETURN);
                        out.visitMaxs(slot + 2, slot);
                        mixin.methods.add(out);
                        return out;
                    });
                    method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, mixin.name, forward.name,
                            forward.desc, false));
                }

                insn = next;
            }
        }

        mixin.fields.remove(shadow);
        return true;
    }

    private static AbstractInsnNode first(MethodNode method) {
        return method.instructions == null ? null : method.instructions.getFirst();
    }

    /** Named after the mixin: two of them may forward to one target. */
    private static MethodNode forward(ClassNode mixin, String kind, String descriptor) {
        return new MethodNode(Opcodes.ASM9, Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "octo$" + kind + "$"
                + Integer.toHexString(mixin.name.hashCode()) + "$" + mixin.methods.size(), descriptor, null, null);
    }

    private static int receiver(MethodNode method, boolean isStatic, String target) {
        if (isStatic) {
            return 0;
        }

        method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitTypeInsn(Opcodes.CHECKCAST, target);
        return 1;
    }
}
