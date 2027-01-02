package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import studios.milkdromeda.octo.compat.Era;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keys and mouse buttons as an older mod counts them.
 *
 * <p>The game numbers both SDL's way since 26.3, and GLFW's before; a mod's
 * numbers are constants the compiler wrote into it, so nothing but where they
 * are handed over says what they are. Create's wrench key was bound to
 * whatever key has its number now, and what it asked of the mouse was asked
 * of a library that is not there any more.
 *
 * <p>A key binding's category was a word as well, and is an object that has to
 * be known to the game since 1.21.9.
 */
public final class KeyNumbers implements Transformer {
    private static final String CONSTANTS = "com/mojang/blaze3d/platform/InputConstants";
    private static final String MAPPING = "net/minecraft/client/KeyMapping";
    private static final String KEY = "L" + CONSTANTS + "$Key;";
    private static final String TYPE = "L" + CONSTANTS + "$Type;";
    private static final String CATEGORY = "L" + MAPPING + "$Category;";
    private static final String STRING = "Ljava/lang/String;";
    private static final String GLFW = "org/lwjgl/glfw/GLFW";
    private static final String OLD = "octo/legacy/OldInput";

    private static final ByteScan USES = new ByteScan(List.of("InputConstants", "KeyMapping", "InputEvent",
            "org/lwjgl/glfw/", "hasShiftDown", "hasControlDown", "hasAltDown", "isCopy", "isPaste", "isCut",
            "isSelectAll"));

    /** What is done by a method of Octo's taking the same, the receiver first. */
    private static final Map<String, String> DONE = Map.ofEntries(
            Map.entry(CONSTANTS + ".isKeyDown(JI)Z", "isDown"),
            Map.entry(CONSTANTS + ".getKey(II)" + KEY, "key"),
            Map.entry(CONSTANTS + "$Type.getOrCreate(I)" + KEY, "key"),
            Map.entry(CONSTANTS + "$Key.getValue()I", "value"),
            Map.entry(MAPPING + ".matches(II)Z", "matches"),
            Map.entry(MAPPING + ".matchesMouse(I)Z", "matchesMouse"),
            Map.entry(GLFW + ".glfwGetMouseButton(JI)I", "mouseButton"),
            Map.entry(GLFW + ".glfwGetKey(JI)I", "keyState"),
            Map.entry(GLFW + ".glfwSetCursorPos(JDD)V", "moveCursor"),
            Map.entry(GLFW + ".glfwSetInputMode(JII)V", "inputMode"));

    /** What a screen of any kind was asked, by name and descriptor. */
    private static final Map<String, String> SCREEN = Map.of("hasShiftDown()Z", "shift", "hasControlDown()Z",
            "control", "hasAltDown()Z", "alt", "isCopy(I)Z", "isCopy", "isPaste(I)Z", "isPaste", "isCut(I)Z", "isCut",
            "isSelectAll(I)Z", "isSelectAll");

    /** What an event answers that has to be counted the old way after it has answered. */
    private static final Map<String, String> AFTER = Map.of("InputEvent$Key.getKey", "keyThen",
            "InputEvent$Key.getModifiers", "modifiersThen", "InputEvent$MouseButton.getButton", "buttonThen",
            "InputEvent$MouseButton.getModifiers", "modifiersThen");

    private static final Set<String> KEYBOARD = Set.of("KEYSYM", "SCANCODE");

    private final MemberIndex index;

    public KeyNumbers(MemberIndex index) {
        this.index = index;
    }

    @Override
    public String name() {
        return "key-numbers";
    }

    @Override
    public boolean readsMemberIndex() {
        return true;
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && context.mod().isFromAnotherVersion()
                && context.mod().era().isOlderThan(Era.UNOBFUSCATED);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        if (!USES.matches(bytes) || !index.hasField(CONSTANTS + "$Type", "KEYBOARD", TYPE)) {
            return bytes;
        }

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;

        for (MethodNode method : node.methods) {
            for (AbstractInsnNode at : method.instructions.toArray()) {
                if (at instanceof MethodInsnNode call) {
                    changed |= call(node, method, call);
                } else if (at instanceof FieldInsnNode field && field.owner.equals(CONSTANTS + "$Type")
                        && KEYBOARD.contains(field.name)) {
                    field.name = "KEYBOARD";
                    changed = true;
                } else if (at instanceof InvokeDynamicInsnNode dynamic) {
                    changed |= handles(node, dynamic);
                }
            }
        }

        if (!changed) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** The same where a mod hands the method on rather than calling it: {@code Screen::hasShiftDown}. */
    private boolean handles(ClassNode node, InvokeDynamicInsnNode dynamic) {
        boolean changed = false;

        for (int i = 0; i < dynamic.bsmArgs.length; i++) {
            if (dynamic.bsmArgs[i] instanceof Handle handle && handle.getTag() >= Opcodes.H_INVOKEVIRTUAL
                    && handle.getTag() != Opcodes.H_NEWINVOKESPECIAL) {
                boolean isStatic = handle.getTag() == Opcodes.H_INVOKESTATIC;
                String done = done(node, handle.getOwner(), handle.getName(), handle.getDesc(), isStatic);

                if (done != null) {
                    dynamic.bsmArgs[i] = new Handle(Opcodes.H_INVOKESTATIC, OLD, done, isStatic ? handle.getDesc()
                            : "(L" + handle.getOwner() + ";" + handle.getDesc().substring(1), false);
                    changed = true;
                }
            }
        }

        return changed;
    }

    private String done(ClassNode node, String owner, String name, String descriptor, boolean isStatic) {
        String done = DONE.get(owner + "." + name + descriptor);
        return done == null && isStatic && !owner.equals(node.name) && SCREEN.containsKey(name + descriptor)
                && isScreen(owner) ? SCREEN.get(name + descriptor) : done;
    }

    private boolean call(ClassNode node, MethodNode method, MethodInsnNode call) {
        boolean isStatic = call.getOpcode() == Opcodes.INVOKESTATIC;
        String done = done(node, call.owner, call.name, call.desc, isStatic);

        if (done != null) {
            call.desc = isStatic ? call.desc : "(L" + call.owner + ";" + call.desc.substring(1);
            call.owner = OLD;
            call.name = done;
            call.itf = false;
            call.setOpcode(Opcodes.INVOKESTATIC);
            return true;
        }

        int event = call.owner.indexOf("/client/event/InputEvent$");

        // Only an event from the game's own numbers: one of the API the mod was
        // built against is made with the numbers of its time.
        if (event >= 0 && call.desc.equals("()I") && index.hasMethod(call.owner.substring(0, event)
                + "/client/event/InputEvent$Key", "getKeyEvent", "()Lnet/minecraft/client/input/KeyEvent;")) {
            String type = call.owner.substring(event + "/client/event/".length());
            type = type.startsWith("InputEvent$MouseButton") ? "InputEvent$MouseButton" : type;

            if (call.name.equals("getScanCode")) {
                call.name = "getKeycode";
                return true;
            }

            String after = AFTER.get(type + "." + call.name);

            if (after != null) {
                method.instructions.insert(call, new MethodInsnNode(Opcodes.INVOKESTATIC, OLD, after, "(I)I", false));
                return true;
            }
        }

        return call.owner.equals(MAPPING) && call.name.equals("<init>") && binding(method, call);
    }

    private boolean isScreen(String owner) {
        String screen = "net/minecraft/client/gui/screens/Screen";
        return owner.equals(screen) || index.isSubtype(owner, screen);
    }

    /**
     * A key binding, whose number and category are made today's. What a loader
     * added between them, when the key counts and with what other key held,
     * has no place in the game's own.
     */
    private static boolean binding(MethodNode method, MethodInsnNode call) {
        Type[] given = Type.getArgumentTypes(call.desc);

        if (given.length < 3 || !given[0].getDescriptor().equals(STRING)
                || !given[given.length - 1].getDescriptor().equals(STRING)) {
            return false;
        }

        int type = -1;
        int key = -1;
        int number = -1;

        for (int i = 1; i < given.length - 1; i++) {
            switch (given[i].getDescriptor()) {
                case TYPE -> type = i;
                case KEY -> key = i;
                case "I" -> number = i;
                default -> {
                }
            }
        }

        if (key < 0 && number < 0) {
            return false;
        }

        List<Integer> slots = new ArrayList<>();
        int slot = method.maxLocals;

        for (Type argument : given) {
            slots.add(slot);
            slot += argument.getSize();
        }

        method.maxLocals = slot;
        InsnList code = new InsnList();

        for (int i = given.length - 1; i >= 0; i--) {
            code.add(new VarInsnNode(given[i].getOpcode(Opcodes.ISTORE), slots.get(i)));
        }

        code.add(new VarInsnNode(Opcodes.ALOAD, slots.get(0)));

        if (key >= 0) {
            code.add(new VarInsnNode(Opcodes.ALOAD, slots.get(key)));
            code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CONSTANTS + "$Key", "getType", "()" + TYPE, false));
            code.add(new VarInsnNode(Opcodes.ALOAD, slots.get(key)));
            code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CONSTANTS + "$Key", "getValue", "()I", false));
        } else {
            type(code, type < 0 ? -1 : slots.get(type));
            type(code, type < 0 ? -1 : slots.get(type));
            code.add(new VarInsnNode(Opcodes.ILOAD, slots.get(number)));
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OLD, "number", "(" + TYPE + "I)I", false));
        }

        code.add(new VarInsnNode(Opcodes.ALOAD, slots.get(given.length - 1)));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OLD, "category", "(" + STRING + ")" + CATEGORY, false));
        method.instructions.insertBefore(call, code);
        call.desc = "(" + STRING + TYPE + "I" + CATEGORY + ")V";
        return true;
    }

    private static void type(InsnList code, int slot) {
        code.add(slot < 0 ? new FieldInsnNode(Opcodes.GETSTATIC, CONSTANTS + "$Type", "KEYBOARD", TYPE)
                : new VarInsnNode(Opcodes.ALOAD, slot));
    }
}
