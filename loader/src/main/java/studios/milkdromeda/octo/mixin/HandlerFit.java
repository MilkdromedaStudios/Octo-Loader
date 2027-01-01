package studios.milkdromeda.octo.mixin;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.bridge.Fit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Hands an injector's handler the arguments its target was given when the mod
 * was written.
 *
 * <p>Mixin gives a callback every argument of its target or none, and one
 * whose target takes something else now fails the whole mixin after it has
 * been half applied: the chunks Steam 'n' Rails sends to its conductors'
 * cameras, over a chunk holder the method takes besides. The injection moves
 * to a method that takes what the target does and hands the handler what it
 * was written for. Where that cannot be made of what there is, the injector
 * alone is left out.
 */
final class HandlerFit {
    private static final String CALLBACK = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";

    private HandlerFit() {
    }

    static boolean fit(MixinTargets owner, ClassNode mixin, List<MethodNode> adapters, String className,
            MethodNode handler, AnnotationNode annotation, List<String> specs, List<String> original,
            List<?> targets, TransformContext context) {
        if (context.mod() == null || !context.mod().isFromAnotherVersion()) {
            return false;
        }

        Type[] takes = Type.getArgumentTypes(handler.desc);
        int given = 0;

        while (given < takes.length && !takes[given].getInternalName().startsWith(CALLBACK)) {
            given++;
        }

        if (given == takes.length) {
            return false;
        }

        List<MixinTargets.Found> found = new ArrayList<>();
        String before = null;

        for (int i = 0; i < specs.size(); i++) {
            found.addAll(MixinTargets.found(targets, specs.get(i)));
            before = before == null ? MixinTargets.descriptorOf(original.get(i)) : before;
        }

        if (found.isEmpty()) {
            return false;
        }

        Type[] wanted = Arrays.copyOf(takes, given);
        boolean returns = !takes[given].getInternalName().equals(CALLBACK);
        boolean handlerStatic = (handler.access & Opcodes.ACC_STATIC) != 0;
        List<String> fits = new ArrayList<>();
        MixinTargets.Found off = null;

        for (MixinTargets.Found method : found) {
            Type result = Type.getReturnType(method.descriptor());
            boolean answers = before == null || Type.getReturnType(before).equals(result)
                    || Type.getReturnType(before).getSort() == Type.VOID;

            if (method.isStatic() == handlerStatic && (result.getSort() != Type.VOID) == returns && answers
                    && (given == 0 || Arrays.equals(wanted, Type.getArgumentTypes(method.descriptor())))) {
                fits.add(method.name() + method.descriptor());
            } else {
                off = method;
            }
        }

        if (off == null) {
            return false;
        }

        // Some do: aimed at those alone.
        if (!fits.isEmpty()) {
            set(annotation, fits);
            owner.note(context, className, handler.name + ": injected only into " + String.join(", ", fits));
            return true;
        }

        Type result = Type.getReturnType(off.descriptor());

        if (found.size() == 1 && given == takes.length - 1 && off.isStatic() == handlerStatic
                && (result.getSort() != Type.VOID) == returns
                && (before == null || Type.getReturnType(before).equals(result))) {
            MethodNode adapter = adapter(owner.conversions(), mixin, handler, off, wanted, takes[given]);

            if (adapter != null && move(handler, adapter, annotation)) {
                set(annotation, List.of(off.name() + off.descriptor()));
                adapters.add(adapter);
                owner.note(context, className, handler.name + ": " + off.name() + " takes " + off.descriptor()
                        + " now, so the handler is given what it took of that");
                return true;
            }
        }

        drop(handler, annotation);
        owner.note(context, className, handler.name + ": " + off.name() + off.descriptor() + " has nothing of what "
                + "the handler takes, so that injection is skipped rather than failing the mixin");
        return true;
    }

    private static MethodNode adapter(Fit fit, ClassNode mixin, MethodNode handler, MixinTargets.Found target,
            Type[] wanted, Type callback) {
        Type[] offered = Type.getArgumentTypes(target.descriptor());
        List<Fit.Piece> pieces = fit == null ? inOrder(offered, wanted) : pieces(fit, target, offered, wanted);

        if (pieces == null) {
            return null;
        }

        boolean isStatic = (handler.access & Opcodes.ACC_STATIC) != 0;
        Type[] arguments = Arrays.copyOf(offered, offered.length + 1);
        arguments[offered.length] = callback;
        MethodNode out = new MethodNode(Opcodes.ASM9, Opcodes.ACC_PRIVATE | (isStatic ? Opcodes.ACC_STATIC : 0),
                handler.name + "$octo$fit", Type.getMethodDescriptor(Type.VOID_TYPE, arguments), null, null);
        int[] slots = new int[arguments.length];
        int slot = isStatic ? 0 : 1;

        for (int i = 0; i < arguments.length; i++) {
            slots[i] = slot;
            slot += arguments[i].getSize();
        }

        if (!isStatic) {
            out.visitVarInsn(Opcodes.ALOAD, 0);
        }

        for (Fit.Piece piece : pieces) {
            piece.write(out, i -> out.visitVarInsn(offered[i].getOpcode(Opcodes.ILOAD), slots[i]));
        }

        out.visitVarInsn(Opcodes.ALOAD, slots[offered.length]);
        out.visitMethodInsn(isStatic ? Opcodes.INVOKESTATIC
                : (handler.access & Opcodes.ACC_PRIVATE) != 0 ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL,
                mixin.name, handler.name, handler.desc, false);
        out.visitInsn(Opcodes.RETURN);
        out.visitMaxs(slot + wanted.length * 2 + 6, slot);
        return out;
    }

    private static List<Fit.Piece> pieces(Fit fit, MixinTargets.Found target, Type[] offered, Type[] wanted) {
        Fit.Alignment alignment = fit.align(target.target(), offered, wanted, true);
        return alignment == null ? null : alignment.pieces();
    }

    /** Each of what is wanted, as it is, in the order it is offered. */
    private static List<Fit.Piece> inOrder(Type[] offered, Type[] wanted) {
        List<Fit.Piece> out = new ArrayList<>();
        int next = 0;

        for (Type want : wanted) {
            while (next < offered.length && !offered[next].equals(want)) {
                next++;
            }

            if (next == offered.length) {
                return null;
            }

            int at = next++;
            out.add((method, load) -> load.accept(at));
        }

        return out;
    }

    private static boolean move(MethodNode from, MethodNode to, AnnotationNode annotation) {
        if (from.visibleAnnotations != null && from.visibleAnnotations.remove(annotation)) {
            to.visibleAnnotations = new ArrayList<>(List.of(annotation));
            return true;
        }

        if (from.invisibleAnnotations != null && from.invisibleAnnotations.remove(annotation)) {
            to.invisibleAnnotations = new ArrayList<>(List.of(annotation));
            return true;
        }

        return false;
    }

    private static void drop(MethodNode handler, AnnotationNode annotation) {
        if (handler.visibleAnnotations != null) {
            handler.visibleAnnotations.remove(annotation);
        }

        if (handler.invisibleAnnotations != null) {
            handler.invisibleAnnotations.remove(annotation);
        }
    }

    private static void set(AnnotationNode annotation, List<String> specs) {
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (annotation.values.get(i).equals("method")) {
                annotation.values.set(i + 1, new ArrayList<>(specs));
            }
        }
    }
}
