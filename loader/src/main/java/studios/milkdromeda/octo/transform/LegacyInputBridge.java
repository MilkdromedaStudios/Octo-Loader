package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets an older mod's screens and widgets hear the mouse and the keys.
 *
 * <p>Since 1.21.9 the game hands each an event: {@code mouseClicked} takes a
 * {@code MouseButtonEvent} where it took a place and a button, {@code
 * keyPressed} a {@code KeyEvent}. A mod from before overrides the old ones,
 * which nothing calls, so that every screen of Create's, and every widget in
 * one, was drawn and dead to the touch.
 *
 * <p>Joined as {@link LegacyScreenBridge} joins the drawing: the first class
 * of a mod's above the game's is given the old methods it used to inherit,
 * each doing what the game's new one does, and the new ones the game calls,
 * each calling the old. Whatever the mod overrides further down then answers,
 * and its super calls end where they did. A call to an old method of
 * something else's goes to its new one.
 */
public final class LegacyInputBridge implements Transformer {
    private static final String GUI = "net/minecraft/client/gui/components/";
    private static final String LISTENER = GUI + "events/GuiEventListener";
    private static final String WIDGET = GUI + "AbstractWidget";
    private static final String BUTTON = GUI + "AbstractButton";
    private static final String INPUT = "net/minecraft/client/input/";
    private static final String MOUSE = "L" + INPUT + "MouseButtonEvent;";
    private static final String KEY = "L" + INPUT + "KeyEvent;";
    private static final String CHARACTER = "L" + INPUT + "CharacterEvent;";
    private static final String PRESSED = "L" + INPUT + "InputWithModifiers;";
    private static final String INFO = "L" + INPUT + "MouseButtonInfo;";
    private static final String OLD = "octo/legacy/OldInput";

    /** What an argument of one form is made of: an argument of the other, or something read from them. */
    private record Made(String name, String descriptor, int... from) {
        static Made same(int argument) {
            return new Made(null, null, argument);
        }

        static Made zero() {
            return new Made(null, null);
        }
    }

    /**
     * @param of         the game's type that had it
     * @param toOld      the old method's arguments, from the new one's
     * @param toNew      the new method's arguments, from the old one's
     */
    private record Pair(String of, String name, String old, String now, List<Made> toOld, List<Made> toNew) {
    }

    private static final Made X = new Made("x", "(" + MOUSE + ")D", 0);
    private static final Made Y = new Made("y", "(" + MOUSE + ")D", 0);
    private static final Made WHICH = new Made("button", "(" + MOUSE + ")I", 0);
    private static final Made CLICKED_X = new Made("x", "(" + MOUSE + "Z)D", 0, 1);
    private static final Made DOUBLED = new Made("doubled", "()Z");
    private static final Made AT = new Made("mouse", "(DD)" + MOUSE, 0, 1);
    private static final Made AT_WITH = new Made("mouse", "(DDI)" + MOUSE, 0, 1, 2);
    private static final List<Made> KEY_OLD = List.of(new Made("key", "(" + KEY + ")I", 0),
            new Made("scan", "(" + KEY + ")I", 0), new Made("modifiers", "(" + KEY + ")I", 0));
    private static final List<Made> KEY_NEW = List.of(new Made("key", "(III)" + KEY, 0, 1, 2));

    /** The ones NeoForge told the button come before the game's own, which theirs called. */
    private static final List<Pair> PAIRS = List.of(
            new Pair(LISTENER, "mouseClicked", "(DDI)Z", "(" + MOUSE + "Z)Z", List.of(CLICKED_X, Y, WHICH),
                    List.of(AT_WITH, DOUBLED)),
            new Pair(LISTENER, "mouseReleased", "(DDI)Z", "(" + MOUSE + ")Z", List.of(X, Y, WHICH), List.of(AT_WITH)),
            new Pair(LISTENER, "mouseDragged", "(DDIDD)Z", "(" + MOUSE + "DD)Z",
                    List.of(X, Y, WHICH, Made.same(1), Made.same(2)),
                    List.of(AT_WITH, Made.same(3), Made.same(4))),
            new Pair(LISTENER, "mouseScrolled", "(DDD)Z", "(DDDD)Z",
                    List.of(Made.same(0), Made.same(1), Made.same(3)),
                    List.of(Made.same(0), Made.same(1), Made.zero(), Made.same(2))),
            new Pair(LISTENER, "keyPressed", "(III)Z", "(" + KEY + ")Z", KEY_OLD, KEY_NEW),
            new Pair(LISTENER, "keyReleased", "(III)Z", "(" + KEY + ")Z", KEY_OLD, KEY_NEW),
            new Pair(LISTENER, "charTyped", "(CI)Z", "(" + CHARACTER + ")Z",
                    List.of(new Made("typed", "(" + CHARACTER + ")C", 0),
                            new Made("typedModifiers", "(" + CHARACTER + ")I", 0)),
                    List.of(new Made("typed", "(CI)" + CHARACTER, 0, 1))),
            new Pair(WIDGET, "onClick", "(DDI)V", "(" + MOUSE + "Z)V", List.of(CLICKED_X, Y, WHICH),
                    List.of(AT_WITH, DOUBLED)),
            new Pair(WIDGET, "onClick", "(DD)V", "(" + MOUSE + "Z)V", List.of(CLICKED_X, Y), List.of(AT, DOUBLED)),
            new Pair(WIDGET, "onRelease", "(DD)V", "(" + MOUSE + ")V", List.of(X, Y), List.of(AT)),
            new Pair(WIDGET, "onDrag", "(DDDD)V", "(" + MOUSE + "DD)V", List.of(X, Y, Made.same(1), Made.same(2)),
                    List.of(AT, Made.same(2), Made.same(3))),
            new Pair(WIDGET, "isValidClickButton", "(I)Z", "(" + INFO + ")Z",
                    List.of(new Made("button", "(" + INFO + ")I", 0)),
                    List.of(new Made("button", "(I)" + INFO, 0))),
            new Pair(BUTTON, "onPress", "()V", "(" + PRESSED + ")V", List.of(),
                    List.of(new Made("pressed", "()" + PRESSED))));

    private static final Map<String, Pair> BY_OLD = new HashMap<>();

    static {
        for (Pair pair : PAIRS) {
            BY_OLD.put(pair.name() + pair.old(), pair);
        }
    }

    private final MemberIndex index;

    public LegacyInputBridge(MemberIndex index) {
        this.index = index;
    }

    @Override
    public String name() {
        return "legacy-input-bridge";
    }

    @Override
    public boolean readsMemberIndex() {
        return true;
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && context.mod().isFromAnotherVersion();
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        if (!index.exists(INPUT + "MouseButtonEvent")) {
            return bytes;
        }

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        // Asked of its supertypes, never of itself: the index may be reading it.
        String above = above(node);
        boolean first = above != null && (node.access & Opcodes.ACC_INTERFACE) == 0;
        boolean changed = calls(node, first ? above : null);

        if (first) {
            changed |= join(node, above);
        }

        if (!changed) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** The game's type a class has these methods from, when it is the first of a mod's under it. */
    private String above(ClassNode node) {
        if (node.superName == null) {
            return null;
        }

        if (index.isSubtype(node.superName, LISTENER)) {
            return isGame(node.superName) ? node.superName : null;
        }

        for (String type : node.interfaces) {
            if (isGame(type) && index.isSubtype(type, LISTENER)) {
                return type;
            }
        }

        return null;
    }

    /** Gives the class the old methods it inherited, and the new ones that call them. */
    private boolean join(ClassNode node, String above) {
        boolean onInterface = !above.equals(node.superName);
        List<MethodNode> made = new ArrayList<>();
        List<String> joined = new ArrayList<>();

        for (Pair pair : PAIRS) {
            Integer access = index.isSubtype(above, pair.of())
                    ? index.methodAccess(above, pair.name(), pair.now()) : null;

            if (access == null || (access & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) {
                continue;
            }

            boolean nothingAbove = (access & Opcodes.ACC_ABSTRACT) != 0;
            int seen = access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED);
            boolean declaresOld = find(node, pair.name(), pair.old()) != null;
            boolean declaresNew = find(node, pair.name(), pair.now()) != null;

            if (!declaresOld && !(nothingAbove && declaresNew)) {
                MethodNode old = new MethodNode(seen | (nothingAbove && (node.access & Opcodes.ACC_ABSTRACT) != 0
                        ? Opcodes.ACC_ABSTRACT : 0), pair.name(), pair.old(), null, null);
                // The form that was told the button called the one that was not.
                Pair plain = pair.old().equals("(DDI)V") ? BY_OLD.get(pair.name() + "(DD)V") : null;

                if ((old.access & Opcodes.ACC_ABSTRACT) == 0) {
                    if (plain != null) {
                        old.visitVarInsn(Opcodes.ALOAD, 0);
                        old.visitVarInsn(Opcodes.DLOAD, 1);
                        old.visitVarInsn(Opcodes.DLOAD, 3);
                        old.visitMethodInsn(Opcodes.INVOKEVIRTUAL, node.name, pair.name(), plain.old(), false);
                    } else if (nothingAbove) {
                        zero(old, Type.getReturnType(pair.old()));
                    } else {
                        pass(old, pair.old(), pair.now(), pair.toNew(), Opcodes.INVOKESPECIAL, above, pair.name(),
                                onInterface);
                    }

                    old.visitInsn(Type.getReturnType(pair.old()).getOpcode(Opcodes.IRETURN));
                }

                made.add(old);
            }

            if (!declaresNew && !joined.contains(pair.name() + pair.now())) {
                MethodNode now = new MethodNode(seen, pair.name(), pair.now(), null, null);

                if (pair.name().equals("onPress")) {
                    now.visitVarInsn(Opcodes.ALOAD, 1);
                    now.visitMethodInsn(Opcodes.INVOKESTATIC, OLD, "pressedBy", "(" + PRESSED + ")V", false);
                }

                pass(now, pair.now(), pair.old(), pair.toOld(), Opcodes.INVOKEVIRTUAL, node.name, pair.name(), false);
                now.visitInsn(Type.getReturnType(pair.now()).getOpcode(Opcodes.IRETURN));
                made.add(now);
                joined.add(pair.name() + pair.now());
            }
        }

        node.methods.addAll(made);
        return !made.isEmpty();
    }

    /** {@code this.name(arguments...)}, each made from this method's own. */
    private static void pass(MethodNode method, String from, String to, List<Made> arguments, int opcode, String owner,
            String name, boolean onInterface) {
        method.visitVarInsn(Opcodes.ALOAD, 0);
        load(method, from, to, arguments, 1);
        method.visitMethodInsn(opcode, owner, name, to, onInterface);
    }

    private static void load(MethodNode method, String from, String to, List<Made> arguments, int firstSlot) {
        Type[] given = Type.getArgumentTypes(from);
        Type[] wanted = Type.getArgumentTypes(to);
        int[] slots = new int[given.length];

        for (int i = 0, slot = firstSlot; i < given.length; i++) {
            slots[i] = slot;
            slot += given[i].getSize();
        }

        for (int i = 0; i < arguments.size(); i++) {
            Made argument = arguments.get(i);

            for (int source : argument.from()) {
                method.visitVarInsn(given[source].getOpcode(Opcodes.ILOAD), slots[source]);
            }

            if (argument.name() != null) {
                method.visitMethodInsn(Opcodes.INVOKESTATIC, OLD, argument.name(), argument.descriptor(), false);
            } else if (argument.from().length == 0) {
                zero(method, wanted[i]);
            }
        }
    }

    private static void zero(MethodNode method, Type type) {
        switch (type.getSort()) {
            case Type.VOID -> {
            }
            case Type.DOUBLE -> method.visitInsn(Opcodes.DCONST_0);
            case Type.BOOLEAN, Type.INT, Type.CHAR -> method.visitInsn(Opcodes.ICONST_0);
            default -> method.visitInsn(Opcodes.ACONST_NULL);
        }
    }

    private static MethodNode find(ClassNode node, String name, String descriptor) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }

        return null;
    }

    /** Sends calls to an old method the thing called no longer has to its new one. */
    private boolean calls(ClassNode node, String above) {
        boolean onInterface = (node.access & Opcodes.ACC_INTERFACE) != 0;
        Map<String, MethodNode> helpers = new HashMap<>();

        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode call) || call.getOpcode() == Opcodes.INVOKESTATIC
                        || call.owner.equals(node.name)) {
                    continue;
                }

                Pair pair = BY_OLD.get(call.name + call.desc);

                if (pair == null || !index.isSubtype(call.owner, pair.of())
                        || index.hasMethod(call.owner, pair.name(), pair.old())
                        || !index.hasMethod(call.owner, pair.name(), pair.now())) {
                    continue;
                }

                boolean upward = call.getOpcode() == Opcodes.INVOKESPECIAL;

                if (upward && above == null) {
                    continue;
                }

                String name = (upward ? "octo$above$" : "octo$input$") + call.name + "$"
                        + Integer.toHexString((call.owner + call.desc).hashCode());
                String receiver = upward ? "" : "L" + call.owner + ";";
                helpers.computeIfAbsent(name, ignored -> {
                    Integer access = index.methodAccess(call.owner, pair.name(), pair.now());
                    MethodNode helper = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC
                            | (upward ? 0 : Opcodes.ACC_STATIC), name, "(" + receiver + call.desc.substring(1), null,
                            null);

                    if (upward && access != null && (access & Opcodes.ACC_ABSTRACT) != 0) {
                        zero(helper, Type.getReturnType(call.desc));
                    } else {
                        pass(helper, pair.old(), pair.now(), pair.toNew(), call.getOpcode(), call.owner, pair.name(),
                                call.itf);
                    }

                    helper.visitInsn(Type.getReturnType(call.desc).getOpcode(Opcodes.IRETURN));
                    return helper;
                });
                call.setOpcode(upward ? Opcodes.INVOKESPECIAL : Opcodes.INVOKESTATIC);
                call.owner = node.name;
                call.name = name;
                call.desc = "(" + receiver + call.desc.substring(1);
                call.itf = onInterface;
            }
        }

        node.methods.addAll(helpers.values());
        return !helpers.isEmpty();
    }

    private static boolean isGame(String type) {
        return type.startsWith("net/minecraft/") || type.startsWith("com/mojang/");
    }
}
