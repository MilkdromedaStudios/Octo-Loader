package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The places in the running game that ask what older mods brought before they
 * do their own work ({@link Asks}), and the members opened for them
 * ({@link Opens}).
 */
public final class ReleaseHooks implements Transformer {
    private static final OctoLog LOG = OctoLog.of(ReleaseHooks.class);
    private static final int CLOSED = Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED;

    private final GameBridges bridges;

    public ReleaseHooks(GameBridges bridges) {
        this.bridges = bridges;
    }

    @Override
    public String name() {
        return "release-hooks";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() == null && bridges.changes(className);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        Map<String, List<GameBridges.Ask>> asked = bridges.asked(className);
        Set<String> opened = bridges.opened(className);
        Map<String, GameBridges.Bridge> wrapped = bridges.wrapped(className);
        Set<String> missing = new LinkedHashSet<>(asked.keySet());
        missing.addAll(opened);
        missing.addAll(wrapped.keySet());

        for (MethodNode method : node.methods) {
            if (method.instructions.size() > 0) {
                List<GameBridges.Ask> asks = new ArrayList<>(asked.getOrDefault(method.name + method.desc, List.of()));
                // Each is put before what is already there, so what may answer
                // for the whole method goes last and is asked first.
                asks.sort(Comparator.comparingInt(ask -> ask.after() ? 0 : ask.changes() >= 0 ? 1 : 2));

                for (GameBridges.Ask ask : asks) {
                    if (ask.after()) {
                        askAfter(method, ask.bridge());
                    } else if (ask.changes() >= 0) {
                        change(method, ask.bridge(), ask.changes());
                    } else {
                        ask(method, ask.bridge());
                    }

                    missing.remove(method.name + method.desc);
                }
            }

            if (method.name.equals("<clinit>") && !wrapped.isEmpty()) {
                wrap(method, className, wrapped, missing);
            }

            if (opened.contains(method.name)) {
                method.access = method.access & ~CLOSED | Opcodes.ACC_PUBLIC;
                missing.remove(method.name);
            }
        }

        for (FieldNode field : node.fields) {
            if (opened.contains(field.name)) {
                field.access = field.access & ~(CLOSED | Opcodes.ACC_FINAL) | Opcodes.ACC_PUBLIC;
                missing.remove(field.name);
            }
        }

        if (!missing.isEmpty()) {
            LOG.warn("{} has no {} to change for older mods", className.replace('/', '.'), missing);
        }

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** {@code FIELD = bridge(value)}, where the game says {@code FIELD = value}. */
    private static void wrap(MethodNode method, String className, Map<String, GameBridges.Bridge> wrapped,
            Set<String> missing) {
        for (AbstractInsnNode at : method.instructions.toArray()) {
            if (at instanceof org.objectweb.asm.tree.FieldInsnNode field && at.getOpcode() == Opcodes.PUTSTATIC
                    && field.owner.equals(className) && wrapped.containsKey(field.name)) {
                GameBridges.Bridge bridge = wrapped.get(field.name);
                method.instructions.insertBefore(at, new MethodInsnNode(Opcodes.INVOKESTATIC, bridge.owner(),
                        bridge.name(), bridge.descriptor(), bridge.onInterface()));
                missing.remove(field.name);
            }
        }
    }

    /** {@code argument = bridge(arguments...)}, first thing. */
    private static void change(MethodNode method, GameBridges.Bridge bridge, int changed) {
        InsnList code = new InsnList();
        Type[] taken = Type.getArgumentTypes(bridge.descriptor());
        int slot = 0;
        int target = 0;

        for (int i = 0; i < taken.length; i++) {
            if (i == changed) {
                target = slot;
            }

            code.add(new VarInsnNode(taken[i].getOpcode(Opcodes.ILOAD), slot));
            slot += taken[i].getSize();
        }

        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, bridge.owner(), bridge.name(), bridge.descriptor(),
                bridge.onInterface()));
        code.add(new VarInsnNode(taken[changed].getOpcode(Opcodes.ISTORE), target));
        method.instructions.insert(code);
    }

    private static void ask(MethodNode method, GameBridges.Bridge bridge) {
        InsnList code = new InsnList();
        int slot = 0;

        for (Type argument : Type.getArgumentTypes(bridge.descriptor())) {
            code.add(new VarInsnNode(argument.getOpcode(Opcodes.ILOAD), slot));
            slot += argument.getSize();
        }

        int answer = method.maxLocals++;
        LabelNode unanswered = new LabelNode();
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, bridge.owner(), bridge.name(), bridge.descriptor(),
                bridge.onInterface()));
        code.add(new VarInsnNode(Opcodes.ASTORE, answer));
        code.add(new VarInsnNode(Opcodes.ALOAD, answer));
        code.add(new JumpInsnNode(Opcodes.IFNULL, unanswered));
        Type result = Type.getReturnType(method.desc);

        if (result.getSort() != Type.VOID) {
            code.add(new VarInsnNode(Opcodes.ALOAD, answer));
            unbox(code, bridge.result(), result);
        }

        code.add(new InsnNode(result.getOpcode(Opcodes.IRETURN)));
        code.add(unanswered);
        code.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        code.add(new InsnNode(Opcodes.NOP));
        method.instructions.insert(code);
    }

    private static void askAfter(MethodNode method, GameBridges.Bridge bridge) {
        Type result = Type.getReturnType(method.desc);
        Type[] taken = Type.getArgumentTypes(bridge.descriptor());
        int wanted = result.getSort() == Type.VOID ? taken.length : taken.length - 1;

        for (AbstractInsnNode at : method.instructions.toArray()) {
            if (at.getOpcode() != result.getOpcode(Opcodes.IRETURN)) {
                continue;
            }

            InsnList code = new InsnList();
            int slot = 0;
            int answer = method.maxLocals;

            if (wanted < taken.length) {
                code.add(new VarInsnNode(result.getOpcode(Opcodes.ISTORE), answer));
            }

            for (int i = 0; i < wanted; i++) {
                code.add(new VarInsnNode(taken[i].getOpcode(Opcodes.ILOAD), slot));
                slot += taken[i].getSize();
            }

            if (wanted < taken.length) {
                code.add(new VarInsnNode(result.getOpcode(Opcodes.ILOAD), answer));
            }

            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, bridge.owner(), bridge.name(), bridge.descriptor(),
                    bridge.onInterface()));
            method.instructions.insertBefore(at, code);
        }

        method.maxLocals += result.getSize();
    }

    private static void unbox(InsnList code, Type answered, Type wanted) {
        if (wanted.getSort() >= Type.ARRAY) {
            if (!answered.equals(wanted)) {
                code.add(new TypeInsnNode(Opcodes.CHECKCAST, wanted.getInternalName()));
            }

            return;
        }

        String boxed = answered.getInternalName();
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, boxed, wanted.getClassName() + "Value",
                "()" + wanted.getDescriptor(), false));
    }
}
