package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import studios.milkdromeda.octo.compat.Era;
import studios.milkdromeda.octo.rebuild.ModRebuilder;
import studios.milkdromeda.octo.transform.MemberIndex;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;
import studios.milkdromeda.octo.mod.version.Version;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Takes what is written for the release Octo bridges from to the one running.
 *
 * <p>Everything before this in the pipeline answers a mod in the shape of
 * {@code MappingProvider.BRIDGE}, where most of what Octo knows about old
 * mods was worked out. What that release had and the running one does not is
 * the last step, and the same step for all of them: a call, a field or a
 * method reference the game no longer has goes to the bridge written for it
 * ({@link GameBridges}), or to the form the game has now with its arguments
 * made over ({@link Fit}).
 */
public final class ReleaseCalls implements Transformer {
    private static final OctoLog LOG = OctoLog.of(ReleaseCalls.class);
    private static final String LAMBDA = "java/lang/invoke/LambdaMetafactory";

    private final MemberIndex game;
    private final GameBridges bridges;
    private final Fit fit;
    /** Packages outside any mod that are written for the bridged release too. */
    private final List<String> covered;
    /** Whether only what is gone for good is answered, ahead of what would answer it with a default. */
    private final boolean early;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    public ReleaseCalls(MemberIndex game, GameBridges bridges, List<String> covered) {
        this(game, bridges, covered, false);
    }

    private ReleaseCalls(MemberIndex game, GameBridges bridges, List<String> covered, boolean early) {
        this.game = game;
        this.bridges = bridges;
        this.fit = new Fit(game, bridges);
        this.covered = List.copyOf(covered);
        this.early = early;
    }

    /**
     * The same for what the bridged release lacked already, where a bridge
     * names it: a mod's from further back, which is answered with a default
     * otherwise. Nothing is made over to fit here; a bridge is for the member
     * it names or for none.
     *
     * @param bridged the bridged release's members
     */
    public static ReleaseCalls early(MemberIndex bridged, GameBridges bridges) {
        return new ReleaseCalls(bridged, bridges, List.of(), true);
    }

    @Override
    public String name() {
        return early ? "early-calls" : "release-calls";
    }

    @Override
    public boolean readsMemberIndex() {
        return true;
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null ? context.mod().isFromAnotherVersion()
                : LibraryNames.isIn(covered, className);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        ClassNode node = new ClassNode();
        reader.accept(node, 0);
        boolean old = early && context.mod() != null && context.mod().era().isOlderThan(Era.UNOBFUSCATED);
        String builtFor = old ? ModRebuilder.builtFor(context.mod()) : null;
        Rewrite rewrite = new Rewrite(node, old, builtFor == null ? null : Version.parse(builtFor));

        // The methods added while rewriting are appended and come round too.
        for (int i = 0; i < node.methods.size(); i++) {
            rewrite.method(node.methods.get(i));
        }

        if (!rewrite.changed) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** What a call, in the form the game has now, is made of. */
    private record Target(String owner, String descriptor, boolean onInterface, Fit.Alignment arguments,
            Fit.Conversion result) {
    }

    private final class Rewrite {
        private final ClassNode node;
        private final boolean isInterface;
        private final Map<String, Handle> adapters = new HashMap<>();
        /** Whether the mod is from before the names some of the game's members have were given to them. */
        private final boolean old;
        /** The Minecraft the mod was made for, or {@code null} when it does not say or is not old. */
        private final Version builtFor;
        private int lambdas;
        boolean changed;

        Rewrite(ClassNode node, boolean old, Version builtFor) {
            this.node = node;
            this.old = old;
            this.builtFor = builtFor;
            this.isInterface = (node.access & Opcodes.ACC_INTERFACE) != 0;
        }

        void method(MethodNode method) {
            if (method.instructions == null || method.instructions.size() == 0) {
                return;
            }

            // The NEWs whose constructor is not called yet, innermost first.
            Deque<TypeInsnNode> making = new ArrayDeque<>();

            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();

                if (insn instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW) {
                    making.push(type);
                } else if (insn instanceof MethodInsnNode call) {
                    if (call.name.equals("<init>")) {
                        TypeInsnNode made = making.peek() != null && making.peek().desc.equals(call.owner)
                                ? making.pop() : null;
                        constructor(method, call, made);
                    } else {
                        call(method, call);
                    }
                } else if (insn instanceof FieldInsnNode field) {
                    field(method, field);
                } else if (insn instanceof InvokeDynamicInsnNode dynamic) {
                    dynamic(dynamic);
                } else if (insn instanceof LdcInsnNode constant && constant.cst instanceof Handle handle) {
                    constant.cst = handle(handle);
                }

                insn = next;
            }
        }

        private boolean mayLack(String owner) {
            return owner.charAt(0) != '[' && !owner.startsWith("java/") && !owner.equals(node.name);
        }

        private void call(MethodNode method, MethodInsnNode call) {
            if (call.owner.charAt(0) == '[' || call.owner.startsWith("java/")) {
                return;
            }

            MemberIndex.Shape shape = game.shape(call.owner);

            if (shape == null || !reachesGame(call.owner)) {
                return;
            }

            // A class that is an interface now, or the other way round.
            if (!early && call.itf != shape.isInterface()) {
                call.itf = shape.isInterface();
                changed = true;

                if (call.getOpcode() == Opcodes.INVOKEVIRTUAL && call.itf) {
                    call.setOpcode(Opcodes.INVOKEINTERFACE);
                } else if (call.getOpcode() == Opcodes.INVOKEINTERFACE && !call.itf) {
                    call.setOpcode(Opcodes.INVOKEVIRTUAL);
                }
            }

            boolean isStatic = call.getOpcode() == Opcodes.INVOKESTATIC;
            boolean isSuper = call.getOpcode() == Opcodes.INVOKESPECIAL;
            GameBridges.Bridge dated = isSuper || builtFor == null ? null
                    : dated(call.owner, call.name, call.desc, isStatic);

            if (dated == null && game.hasMethod(call.owner, call.name, call.desc)
                    && !(old && bridges.isSomethingElse(call.owner, call.name, isStatic ? call.desc
                            : "(L" + call.owner + ";" + call.desc.substring(1), false))) {
                return;
            }

            GameBridges.Bridge bridge = dated != null ? dated
                    : isSuper ? superBridge(call.owner, call.name, call.desc)
                    : bridge(call.owner, call.name, call.desc, isStatic);

            if (bridge != null) {
                InsnList code = new InsnList();
                MethodNode out = new MethodNode();
                Fit.call(out, bridge);
                restoreResult(out, bridge.result(), Type.getReturnType(call.desc));
                code.add(out.instructions);
                replace(method, call, code);
                report(call.owner, call.name + call.desc, "is done by " + bridge.name());
                return;
            }

            Target target = target(call.owner, call.name, call.desc, isStatic, isSuper);

            if (target != null) {
                rewritten(method, call, target);
            }
        }

        private GameBridges.Bridge dated(String owner, String name, String descriptor, boolean isStatic) {
            for (String type : lineage(owner)) {
                GameBridges.Bridge bridge = bridges.before(builtFor, type, name,
                        isStatic ? descriptor : "(L" + type + ";" + descriptor.substring(1));

                if (bridge != null) {
                    return bridge;
                }
            }

            return null;
        }

        private void rewritten(MethodNode method, MethodInsnNode call, Target target) {
            MethodNode out = new MethodNode();
            Type[] given = Type.getArgumentTypes(call.desc);
            int[] slots = putAway(out, method, given);
            makeArguments(out, target.arguments(), given, slots);
            out.visitMethodInsn(call.getOpcode(), call.owner, call.name, target.descriptor(), call.itf);
            target.result().write(out);
            replace(method, call, out.instructions);
            report(call.owner, call.name + call.desc, "is " + call.name + target.descriptor() + " now");
        }

        private int[] putAway(MethodVisitor out, MethodNode method, Type[] given) {
            int[] slots = new int[given.length];
            int slot = method.maxLocals;

            for (int i = 0; i < given.length; i++) {
                slots[i] = slot;
                slot += given[i].getSize();
            }

            method.maxLocals = slot;

            for (int i = given.length - 1; i >= 0; i--) {
                out.visitVarInsn(given[i].getOpcode(Opcodes.ISTORE), slots[i]);
            }

            return slots;
        }

        private void makeArguments(MethodVisitor out, Fit.Alignment arguments, Type[] given, int[] slots) {
            for (Fit.Piece piece : arguments.pieces()) {
                piece.write(out, i -> out.visitVarInsn(given[i].getOpcode(Opcodes.ILOAD), slots[i]));
            }
        }

        private void constructor(MethodNode method, MethodInsnNode call, TypeInsnNode made) {
            if (!mayLack(call.owner) || !(early ? isCovered(call.owner) : Fit.isGame(call.owner))
                    || game.shape(call.owner) == null
                    || game.hasMethod(call.owner, "<init>", call.desc)) {
                return;
            }

            if (made != null) {
                GameBridges.Bridge bridge = bridges.call(call.owner, "<init>",
                        call.desc.substring(0, call.desc.length() - 1) + "L" + call.owner + ";");

                if (bridge != null) {
                    MethodNode out = new MethodNode();
                    Fit.call(out, bridge);
                    boolean duplicated = nextReal(made) != null && nextReal(made).getOpcode() == Opcodes.DUP;
                    int slot = method.maxLocals++;
                    out.visitVarInsn(Opcodes.ASTORE, slot);
                    out.visitInsn(duplicated ? Opcodes.POP2 : Opcodes.POP);

                    if (duplicated) {
                        out.visitVarInsn(Opcodes.ALOAD, slot);
                    }

                    replace(method, call, out.instructions);
                    unmake(method, made);
                    report(call.owner, "<init>" + call.desc, "is made by " + bridge.name());
                    return;
                }
            }

            Target target = target(call.owner, "<init>", call.desc, false, false);

            if (target != null) {
                rewritten(method, call, target);
            }
        }

        /**
         * Puts nothing where an object was begun that something else makes:
         * what was a class may be an interface now, which cannot be begun.
         */
        private void unmake(MethodNode method, TypeInsnNode made) {
            InsnNode nothing = new InsnNode(Opcodes.ACONST_NULL);
            method.instructions.set(made, nothing);

            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FrameNode frame) {
                    frame.local = begun(frame.local, nothing, made.desc);
                    frame.stack = begun(frame.stack, nothing, made.desc);
                }
            }
        }

        private List<Object> begun(List<Object> held, InsnNode nothing, String type) {
            if (held == null) {
                return null;
            }

            List<Object> out = new ArrayList<>(held);
            out.replaceAll(one -> one instanceof LabelNode label && nextReal(label) == nothing ? type : one);
            return out;
        }

        private void field(MethodNode method, FieldInsnNode field) {
            if (field.owner.startsWith("java/") || game.shape(field.owner) == null
                    || game.hasField(field.owner, field.name, field.desc)
                            && !(old && bridges.isSomethingElse(field.owner, field.name, field.desc, true))
                    || !reachesGame(field.owner)) {
                return;
            }

            boolean reading = field.getOpcode() == Opcodes.GETFIELD || field.getOpcode() == Opcodes.GETSTATIC;
            Type wanted = Type.getType(field.desc);

            for (String owner : lineage(field.owner)) {
                GameBridges.Bridge bridge = reading ? bridges.read(owner, field.name, field.desc)
                        : bridges.write(owner, field.name, field.desc);

                if (bridge == null) {
                    continue;
                }

                MethodNode out = new MethodNode();

                // One method for every field a class lost is told which.
                if (bridge.descriptor().startsWith("(Ljava/lang/String;")) {
                    out.visitLdcInsn(field.name);

                    if (bridge.descriptor().startsWith("(Ljava/lang/String;Ljava/lang/String;)")) {
                        out.visitLdcInsn(field.desc);
                    }
                }

                Fit.call(out, bridge);

                if (reading) {
                    restoreResult(out, bridge.result(), wanted);
                }

                replace(method, field, out.instructions);
                report(field.owner, field.name, "is answered by " + bridge.name());
                return;
            }

            if (early) {
                return;
            }

            // The same field, holding something else now.
            for (String owner : lineage(field.owner)) {
                MemberIndex.Shape shape = game.shape(owner);

                if (shape == null) {
                    continue;
                }

                for (String candidate : shape.fields()) {
                    if (!candidate.startsWith(field.name + ":")) {
                        continue;
                    }

                    Type holds = Type.getType(candidate.substring(field.name.length() + 1));
                    Fit.Conversion conversion = reading ? fit.convert(holds, wanted, true)
                            : fit.convert(wanted, holds, false);

                    if (conversion == null) {
                        continue;
                    }

                    MethodNode out = new MethodNode();

                    if (!reading) {
                        conversion.write(out);
                    }

                    out.visitFieldInsn(field.getOpcode(), field.owner, field.name, holds.getDescriptor());

                    if (reading) {
                        conversion.write(out);
                    }

                    replace(method, field, out.instructions);
                    report(field.owner, field.name, "holds " + holds.getClassName() + " now");
                    return;
                }
            }
        }

        private void dynamic(InvokeDynamicInsnNode dynamic) {
            if (!early && dynamic.bsm.getOwner().equals(LAMBDA) && dynamic.bsmArgs.length >= 3) {
                samForm(dynamic);
            }

            for (int i = 0; i < dynamic.bsmArgs.length; i++) {
                if (dynamic.bsmArgs[i] instanceof Handle handle) {
                    dynamic.bsmArgs[i] = handle(handle);
                }
            }
        }

        /** A reference to a member the game no longer has, through a method of the class's own that is a call to it. */
        private Handle handle(Handle handle) {
            int tag = handle.getTag();

            if (tag < Opcodes.H_INVOKEVIRTUAL || handle.getOwner().startsWith("java/")
                    || handle.getOwner().charAt(0) == '[' || handle.getOwner().equals(node.name)
                    || tag == Opcodes.H_INVOKESPECIAL || game.shape(handle.getOwner()) == null
                    || game.hasMethod(handle.getOwner(), handle.getName(), handle.getDesc())
                    || !reachesGame(handle.getOwner())) {
                return handle;
            }

            return adapters.computeIfAbsent(handle.toString(), key -> {
                boolean isConstructor = tag == Opcodes.H_NEWINVOKESPECIAL;
                boolean isStatic = tag == Opcodes.H_INVOKESTATIC;
                String owner = handle.getOwner();

                // Nothing knows it: left for what comes after this to answer.
                if (isConstructor
                        ? bridges.call(owner, "<init>", handle.getDesc().substring(0, handle.getDesc().length() - 1)
                                + "L" + owner + ";") == null && target(owner, "<init>", handle.getDesc(), false, false) == null
                        : bridge(owner, handle.getName(), handle.getDesc(), isStatic) == null
                                && target(owner, handle.getName(), handle.getDesc(), isStatic, false) == null) {
                    return handle;
                }

                String descriptor = isStatic ? handle.getDesc()
                        : isConstructor ? handle.getDesc().substring(0, handle.getDesc().length() - 1) + "L" + owner + ";"
                                : "(L" + owner + ";" + handle.getDesc().substring(1);
                MethodNode out = adapter("octo$to$" + (early ? "then$" : "") + adapters.size(), descriptor);

                if (isConstructor) {
                    out.visitTypeInsn(Opcodes.NEW, owner);
                    out.visitInsn(Opcodes.DUP);
                }

                int slot = 0;

                for (Type argument : Type.getArgumentTypes(descriptor)) {
                    out.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slot);
                    slot += argument.getSize();
                }

                out.maxLocals = slot;
                out.visitMethodInsn(isConstructor ? Opcodes.INVOKESPECIAL : isStatic ? Opcodes.INVOKESTATIC
                        : handle.isInterface() ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL, owner,
                        handle.getName(), handle.getDesc(), handle.isInterface());
                out.visitInsn(Type.getReturnType(descriptor).getOpcode(Opcodes.IRETURN));
                node.methods.add(out);
                changed = true;
                return new Handle(Opcodes.H_INVOKESTATIC, node.name, out.name, descriptor, isInterface);
            });
        }

        private MethodNode adapter(String name, String descriptor) {
            return new MethodNode(Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC
                    | (isInterface ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PRIVATE), name, descriptor, null, null);
        }

        /**
         * A lambda made into a game interface whose method has another form
         * now: made with the new form, through a method that hands the body
         * what it was written for.
         */
        private void samForm(InvokeDynamicInsnNode dynamic) {
            Type iface = Type.getReturnType(dynamic.desc);
            Type samType = (Type) dynamic.bsmArgs[0];

            if (iface.getSort() != Type.OBJECT || !Fit.isGame(iface.getInternalName())
                    || game.shape(iface.getInternalName()) == null
                    || game.hasMethod(iface.getInternalName(), dynamic.name, samType.getDescriptor())
                    || !(dynamic.bsmArgs[1] instanceof Handle body)) {
                return;
            }

            Type instantiated = (Type) dynamic.bsmArgs[2];
            Target target = null;
            String sam = dynamic.name;

            for (String candidate : game.methodDescriptors(iface.getInternalName(), sam)) {
                Integer access = game.methodAccess(iface.getInternalName(), sam, candidate);

                if (access == null || (access & Opcodes.ACC_ABSTRACT) == 0) {
                    continue;
                }

                Fit.Alignment alignment = fit.align(iface.getInternalName(), Type.getArgumentTypes(candidate), samType.getArgumentTypes(), true);
                Fit.Conversion result = fit.convert(instantiated.getReturnType(), Type.getReturnType(candidate), false);

                if (alignment != null && result != null) {
                    target = new Target(iface.getInternalName(), candidate, true, alignment, result);
                    break;
                }
            }

            if (target == null) {
                return;
            }

            // The new form's parameters after what the lambda captured; the
            // body gets the old form's, each as the type it was compiled for.
            Type[] captured = Type.getArgumentTypes(dynamic.desc);
            Type[] given = Type.getArgumentTypes(target.descriptor());
            Type[] all = new Type[captured.length + given.length];
            System.arraycopy(captured, 0, all, 0, captured.length);
            System.arraycopy(given, 0, all, captured.length, given.length);
            MethodNode out = adapter("octo$sam$" + lambdas++,
                    Type.getMethodDescriptor(Type.getReturnType(target.descriptor()), all));
            boolean isConstructor = body.getTag() == Opcodes.H_NEWINVOKESPECIAL;

            if (isConstructor) {
                out.visitTypeInsn(Opcodes.NEW, body.getOwner());
                out.visitInsn(Opcodes.DUP);
            }

            int slot = 0;

            for (Type type : captured) {
                out.visitVarInsn(type.getOpcode(Opcodes.ILOAD), slot);
                slot += type.getSize();
            }

            int[] slots = new int[given.length];

            for (int i = 0; i < given.length; i++) {
                slots[i] = slot;
                slot += given[i].getSize();
            }

            out.maxLocals = slot;
            Type[] erased = samType.getArgumentTypes();
            Type[] exact = instantiated.getArgumentTypes();
            int at = 0;

            for (Fit.Piece piece : target.arguments().pieces()) {
                piece.write(out, i -> out.visitVarInsn(given[i].getOpcode(Opcodes.ILOAD), slots[i]));

                if (!erased[at].equals(exact[at]) && exact[at].getSort() >= Type.ARRAY) {
                    out.visitTypeInsn(Opcodes.CHECKCAST, exact[at].getInternalName());
                }

                at++;
            }

            int opcode = switch (body.getTag()) {
                case Opcodes.H_INVOKESTATIC -> Opcodes.INVOKESTATIC;
                case Opcodes.H_INVOKEINTERFACE -> Opcodes.INVOKEINTERFACE;
                case Opcodes.H_INVOKESPECIAL, Opcodes.H_NEWINVOKESPECIAL -> Opcodes.INVOKESPECIAL;
                default -> Opcodes.INVOKEVIRTUAL;
            };
            out.visitMethodInsn(opcode, body.getOwner(), body.getName(), body.getDesc(), body.isInterface());
            Type answered = isConstructor ? Type.getObjectType(body.getOwner()) : Type.getReturnType(body.getDesc());

            if (Type.getReturnType(target.descriptor()).getSort() == Type.VOID && answered.getSort() != Type.VOID) {
                out.visitInsn(answered.getSize() == 2 ? Opcodes.POP2 : Opcodes.POP);
            } else {
                target.result().write(out);
            }

            out.visitInsn(Type.getReturnType(target.descriptor()).getOpcode(Opcodes.IRETURN));
            node.methods.add(out);
            Type now = Type.getMethodType(target.descriptor());
            dynamic.bsmArgs = dynamic.bsmArgs.clone();
            dynamic.bsmArgs[0] = now;
            dynamic.bsmArgs[1] = new Handle(Opcodes.H_INVOKESTATIC, node.name, out.name, out.desc, isInterface);
            dynamic.bsmArgs[2] = now;
            changed = true;
            report(iface.getInternalName(), sam + samType.getDescriptor(), "is " + sam + target.descriptor() + " now");
        }

        private void replace(MethodNode method, AbstractInsnNode old, InsnList code) {
            method.instructions.insert(old, code);
            method.instructions.remove(old);
            changed = true;
        }
    }

    /** What a bridge answers, as the caller knows it. */
    private static void restoreResult(MethodVisitor out, Type answered, Type wanted) {
        if (!answered.equals(wanted) && wanted.getSort() >= Type.ARRAY) {
            out.visitTypeInsn(Opcodes.CHECKCAST, wanted.getInternalName());
        }
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode insn) {
        AbstractInsnNode next = insn.getNext();

        while (next != null && next.getOpcode() < 0) {
            next = next.getNext();
        }

        return next;
    }

    private boolean reachesGame(String owner) {
        for (String type : lineage(owner)) {
            if (early ? isCovered(type) : Fit.isGame(type)) {
                return true;
            }
        }

        return false;
    }

    /** The game's own, or a loader's on top of it, which a mod from further back lost as much of. */
    private static boolean isCovered(String type) {
        return Fit.isGame(type) || isLoaderApi(type);
    }

    private static boolean isLoaderApi(String type) {
        return type.startsWith("net/neoforged/") || type.startsWith("net/minecraftforge/");
    }

    /** A class and everything it inherits from, nearest first. */
    private Set<String> lineage(String owner) {
        Set<String> out = new LinkedHashSet<>();
        Deque<String> pending = new ArrayDeque<>(List.of(owner));

        while (!pending.isEmpty()) {
            String type = pending.poll();

            if (type.startsWith("java/") || !out.add(type)) {
                continue;
            }

            MemberIndex.Shape shape = game.shape(type);

            if (shape != null) {
                if (shape.superName() != null) {
                    pending.addFirst(shape.superName());
                }

                pending.addAll(shape.interfaces());
            }
        }

        return out;
    }

    private GameBridges.Bridge bridge(String owner, String name, String descriptor, boolean isStatic) {
        for (String type : lineage(owner)) {
            GameBridges.Bridge bridge = bridges.call(type, name,
                    isStatic ? descriptor : "(L" + type + ";" + descriptor.substring(1));

            if (bridge != null) {
                return bridge;
            }
        }

        return wider(false, owner, name, descriptor, isStatic);
    }

    private GameBridges.Bridge wider(boolean above, String owner, String name, String descriptor, boolean isStatic) {
        for (String type : lineage(owner)) {
            GameBridges.Bridge bridge = bridges.wider(above, type, name,
                    isStatic ? descriptor : "(L" + type + ";" + descriptor.substring(1), game::isSubtype);

            if (bridge != null) {
                return bridge;
            }
        }

        return null;
    }

    private GameBridges.Bridge superBridge(String owner, String name, String descriptor) {
        for (String type : lineage(owner)) {
            GameBridges.Bridge bridge = bridges.superCall(type, name, "(L" + type + ";" + descriptor.substring(1));

            if (bridge != null) {
                return bridge;
            }
        }

        return wider(true, owner, name, descriptor, false);
    }

    /** The form of a method the game has now that an old call's arguments can be made into. */
    private Target target(String owner, String name, String descriptor, boolean isStatic, boolean mayLeaveOut) {
        // A loader's constructors are made over early too: a bridge cannot be
        // the call a mod's class makes to the one it extends.
        if (early && !(name.equals("<init>") && isLoaderApi(owner))) {
            return null;
        }

        Target best = null;
        int cost = Integer.MAX_VALUE;
        boolean tied = false;
        List<String> forms = new ArrayList<>(game.methodDescriptors(owner, name));

        for (String candidate : forms) {
            boolean candidateStatic = Boolean.TRUE.equals(game.isStaticMethod(owner, name, candidate));

            if (!name.equals("<init>") && candidateStatic != isStatic) {
                continue;
            }

            Integer access = game.methodAccess(owner, name, candidate);

            if (access != null && (access & Opcodes.ACC_PRIVATE) != 0) {
                continue;
            }

            Fit.Alignment arguments = fit.align(owner, Type.getArgumentTypes(descriptor), Type.getArgumentTypes(candidate),
                    mayLeaveOut);
            Fit.Conversion result = fit.convert(Type.getReturnType(candidate), Type.getReturnType(descriptor), true);

            if (arguments == null || result == null || arguments.cost() > cost) {
                continue;
            }

            tied = arguments.cost() == cost;
            cost = arguments.cost();
            best = new Target(owner, candidate, false, arguments, result);
        }

        return tied ? null : best;
    }

    private void report(String owner, String member, String how) {
        if (reported.add(owner + "." + member)) {
            LOG.debug("{}.{} {}", owner.replace('/', '.'), member, how);
        }
    }
}
