package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import studios.milkdromeda.octo.mod.Side;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Takes out of a mod's class what it says is for the other side alone, as its
 * own loader does: {@code @OnlyIn(Dist.CLIENT)} on Forge and NeoForge,
 * {@code @Environment(EnvType.CLIENT)} on Fabric.
 *
 * <p>Such a member names classes the other side does not have. Left in, the
 * whole class may be refused when it is checked: Create's display link is an
 * item with one method for the client, which treats the client's player as the
 * player it is, and a server that has only a stand-in for that class had no
 * display links at all.
 */
public final class SideOnly implements Transformer {
    private static final Set<String> MARKS = Set.of("Lnet/neoforged/api/distmarker/OnlyIn;",
            "Lnet/minecraftforge/api/distmarker/OnlyIn;", "Lnet/fabricmc/api/Environment;");

    private final Side side;

    public SideOnly(Side side) {
        this.side = side;
    }

    @Override
    public String name() {
        return "side-only";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null;
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        // Most classes have no such mark, and the name of one is in the pool
        // of those that do.
        if (!mentions(bytes, "distmarker/OnlyIn;") && !mentions(bytes, "fabricmc/api/Environment;")) {
            return bytes;
        }

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        Set<String> gone = new HashSet<>();

        for (MethodNode method : node.methods) {
            if (isForTheOther(method.visibleAnnotations) || isForTheOther(method.invisibleAnnotations)) {
                gone.add(method.name + method.desc);
            }
        }

        boolean fields = node.fields.removeIf(field -> isForTheOther(field.visibleAnnotations)
                || isForTheOther(field.invisibleAnnotations));

        if (gone.isEmpty() && !fields) {
            return bytes;
        }

        // The bodies of their lambdas are methods of their own, and name the
        // same classes.
        while (true) {
            Set<String> used = new HashSet<>();
            node.methods.stream().filter(method -> !gone.contains(method.name + method.desc))
                    .forEach(method -> used(node.name, method, used));
            Set<String> orphans = new HashSet<>();
            node.methods.stream().filter(method -> gone.contains(method.name + method.desc))
                    .forEach(method -> used(node.name, method, orphans));
            orphans.removeAll(used);
            orphans.removeIf(name -> !name.startsWith("lambda$"));

            if (!gone.addAll(orphans)) {
                break;
            }
        }

        node.methods.removeIf(method -> gone.contains(method.name + method.desc));
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** The methods of this class another of its methods names. */
    private static void used(String owner, MethodNode method, Set<String> out) {
        for (AbstractInsnNode at : method.instructions) {
            if (at instanceof MethodInsnNode call && call.owner.equals(owner)) {
                out.add(call.name + call.desc);
            } else if (at instanceof InvokeDynamicInsnNode dynamic) {
                for (Object argument : dynamic.bsmArgs) {
                    if (argument instanceof Handle handle && handle.getOwner().equals(owner)) {
                        out.add(handle.getName() + handle.getDesc());
                    }
                }
            }
        }
    }

    private boolean isForTheOther(List<AnnotationNode> annotations) {
        if (annotations == null) {
            return false;
        }

        for (AnnotationNode annotation : annotations) {
            if (MARKS.contains(annotation.desc) && annotation.values != null) {
                int at = annotation.values.indexOf("value");

                if (at >= 0 && annotation.values.get(at + 1) instanceof String[] side) {
                    return side[1].equals("CLIENT") != (this.side == Side.CLIENT);
                }
            }
        }

        return false;
    }

    private static boolean mentions(byte[] bytes, String text) {
        byte[] wanted = text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        outer:
        for (int i = 0; i <= bytes.length - wanted.length; i++) {
            for (int j = 0; j < wanted.length; j++) {
                if (bytes[i + j] != wanted[j]) {
                    continue outer;
                }
            }

            return true;
        }

        return false;
    }
}
