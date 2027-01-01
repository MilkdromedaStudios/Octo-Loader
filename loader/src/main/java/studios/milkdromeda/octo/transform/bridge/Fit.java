package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import studios.milkdromeda.octo.transform.MemberIndex;

import java.util.ArrayList;
import java.util.List;

/**
 * How the values one form of a member takes are made from those the other
 * form is given.
 *
 * <p>The same alignment answers both directions: a mod calling a game method
 * in its old form (the mod's arguments made into what the game takes now), and
 * the game calling a method a mod declared in its old form (what the game
 * passes now made into what the mod takes). Values keep their order; each is
 * passed as it is, converted ({@link Converts}), left out, or supplied
 * ({@link Supplies}).
 *
 * <p>26.4 took the mouse position and the partial tick off every drawing
 * method: the graphics the method is given has them. That is one rule here
 * rather than a bridge per screen and widget.
 */
public final class Fit {
    private static final String GRAPHICS = "net/minecraft/client/gui/GuiGraphicsExtractor";
    private static final String HOLDER = "net/minecraft/core/Holder";
    private static final String OPTIONAL = "java/util/Optional";
    private static final String ARGUMENT_TYPE = "com/mojang/brigadier/arguments/ArgumentType";
    private static final Type OBJECT = Type.getObjectType("java/lang/Object");

    /** How one wanted value is come by. */
    public interface Piece {
        /** @param load puts the value given at a place on the stack */
        void write(MethodVisitor method, java.util.function.IntConsumer load);
    }

    /** A way of turning one type into another; what it writes takes the one off the stack and leaves the other. */
    public interface Conversion {
        void write(MethodVisitor method);
    }

    private static final Conversion NOTHING_TO_DO = method -> {
    };

    private final MemberIndex game;
    private final GameBridges bridges;

    public Fit(MemberIndex game, GameBridges bridges) {
        this.game = game;
        this.bridges = bridges;
    }

    /** An alignment, and how much had to be done to get it. */
    public record Alignment(List<Piece> pieces, int cost) {
    }

    /**
     * @param owner  the class the member is of
     * @param given  what there is, in order
     * @param wanted what is needed, in order
     * @return how to make the one of the other, or {@code null} when it cannot be
     */
    public Alignment align(String owner, Type[] given, Type[] wanted, boolean mayLeaveOut) {
        int graphics = -1;
        boolean wantsGraphics = false;

        for (int i = 0; i < given.length; i++) {
            if (isGraphics(given[i])) {
                graphics = i;
            }
        }

        for (Type type : wanted) {
            wantsGraphics |= isGraphics(type);
        }

        boolean drawing = graphics >= 0 && wantsGraphics;
        List<Piece> pieces = new ArrayList<>();
        int cost = 0;
        int next = 0;
        int taken = 0;
        int mouse = 0;

        for (Type want : wanted) {
            int at = next;
            Conversion conversion = null;
            int skipped = 0;

            while (at < given.length) {
                conversion = convert(given[at], want, false);

                if (conversion != null || !(mayLeaveOut || drawing && isPointer(given[at]))) {
                    break;
                }

                at++;
                skipped++;
            }

            // A pointer coordinate is asked of the graphics before anything
            // further along is skipped to reach a number that is not one.
            if (conversion != null && skipped > 0 && drawing && isPointer(want)) {
                conversion = null;
            }

            if (conversion != null) {
                int from = at;
                Conversion how = conversion;
                pieces.add((method, load) -> {
                    load.accept(from);
                    how.write(method);
                });
                cost += skipped + (conversion == NOTHING_TO_DO ? 0 : 1);
                next = at + 1;
                taken++;
                continue;
            }

            if (drawing && isPointer(want)) {
                String getter = want.getSort() == Type.FLOAT ? "partialTicks" : mouse++ % 2 == 0 ? "mouseX" : "mouseY";
                int from = graphics;
                pieces.add((method, load) -> {
                    load.accept(from);
                    method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, GRAPHICS, getter, "()" + want.getDescriptor(),
                            false);
                });
                cost++;
                continue;
            }

            GameBridges.Bridge supplier = bridges.supplier(owner, want.getDescriptor());

            if (supplier == null) {
                return null;
            }

            int[] from = suppliedFrom(given, Type.getArgumentTypes(supplier.descriptor()));

            if (from == null) {
                return null;
            }

            pieces.add((method, load) -> {
                for (int value : from) {
                    load.accept(value);
                }

                call(method, supplier);
            });
            cost += 2;
        }

        for (int i = next; i < given.length; i++) {
            if (!mayLeaveOut && !(drawing && isPointer(given[i]))) {
                return null;
            }

            cost++;
        }

        // Two methods of a name with nothing in common are two methods.
        return taken == 0 && given.length > 0 && wanted.length > 0 ? null : new Alignment(pieces, cost);
    }

    /** Which of the values given a supplier's own parameters are, or {@code null} when one is none of them. */
    private int[] suppliedFrom(Type[] given, Type[] wanted) {
        int[] out = new int[wanted.length];
        java.util.BitSet used = new java.util.BitSet();

        for (int i = 0; i < wanted.length; i++) {
            out[i] = -1;

            for (int j = 0; j < given.length && out[i] < 0; j++) {
                if (!used.get(j) && (given[j].equals(wanted[i]) || isSubtype(given[j], wanted[i]))) {
                    out[i] = j;
                    used.set(j);
                }
            }

            if (out[i] < 0) {
                return null;
            }
        }

        return out;
    }

    private static boolean isGraphics(Type type) {
        return type.getSort() == Type.OBJECT && type.getInternalName().equals(GRAPHICS);
    }

    private static boolean isPointer(Type type) {
        return type.getSort() == Type.INT || type.getSort() == Type.FLOAT;
    }

    /**
     * @param result whether it is a result being handed back, which may be
     *               told to be what the caller knew it as
     */
    Conversion convert(Type from, Type to, boolean result) {
        if (from.equals(to)) {
            return NOTHING_TO_DO;
        }

        if (to.getSort() == Type.VOID) {
            return method -> method.visitInsn(from.getSize() == 2 ? Opcodes.POP2 : Opcodes.POP);
        }

        if (from.getSort() < Type.ARRAY || to.getSort() < Type.ARRAY) {
            return null;
        }

        GameBridges.Bridge nearest = null;

        for (GameBridges.Bridge bridge : bridges.conversionsTo(to.getDescriptor())) {
            Type takes = Type.getArgumentTypes(bridge.descriptor())[0];

            if (takes.equals(from)) {
                nearest = bridge;
                break;
            }

            if (isSubtype(from, takes)) {
                nearest = bridge;
            }
        }

        if (nearest != null) {
            GameBridges.Bridge bridge = nearest;
            return method -> call(method, bridge);
        }

        if (from.getSort() != Type.OBJECT || to.getSort() != Type.OBJECT) {
            return to.equals(OBJECT) ? NOTHING_TO_DO : null;
        }

        if (isSubtype(from, to)) {
            return NOTHING_TO_DO;
        }

        // The argument types of commands are made behind Brigadier's interface
        // now, which is all anything wants of what the factories answer.
        if (result && from.getInternalName().equals(ARGUMENT_TYPE) && isGame(to.getInternalName())) {
            return NOTHING_TO_DO;
        }

        String held = from.getInternalName();
        String wanted = to.getInternalName();

        if (wanted.equals(HOLDER) && isGame(held)) {
            return method -> {
                method.visitMethodInsn(Opcodes.INVOKESTATIC, "studios/milkdromeda/octo/bridge/Holders", "of",
                        "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                method.visitTypeInsn(Opcodes.CHECKCAST, HOLDER);
            };
        }

        if (wanted.equals(OPTIONAL)) {
            return method -> method.visitMethodInsn(Opcodes.INVOKESTATIC, OPTIONAL, "ofNullable",
                    "(Ljava/lang/Object;)Ljava/util/Optional;", false);
        }

        if (!result) {
            return null;
        }

        if (held.equals(HOLDER) && isGame(wanted) && !isSubtype(to, from)) {
            return method -> {
                method.visitMethodInsn(Opcodes.INVOKEINTERFACE, HOLDER, "value", "()Ljava/lang/Object;", true);
                method.visitTypeInsn(Opcodes.CHECKCAST, wanted);
            };
        }

        if (held.equals(OPTIONAL)) {
            return method -> {
                method.visitInsn(Opcodes.ACONST_NULL);
                method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, OPTIONAL, "orElse",
                        "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                method.visitTypeInsn(Opcodes.CHECKCAST, wanted);
            };
        }

        return isSubtype(to, from) ? method -> method.visitTypeInsn(Opcodes.CHECKCAST, wanted) : null;
    }

    private boolean isSubtype(Type type, Type ancestor) {
        return type.getSort() == Type.OBJECT && ancestor.getSort() == Type.OBJECT
                && game.isSubtype(type.getInternalName(), ancestor.getInternalName());
    }

    static void call(MethodVisitor method, GameBridges.Bridge bridge) {
        method.visitMethodInsn(Opcodes.INVOKESTATIC, bridge.owner(), bridge.name(), bridge.descriptor(),
                bridge.onInterface());
    }

    static boolean isGame(String type) {
        return type.startsWith("net/minecraft/") || type.startsWith("com/mojang/");
    }
}
