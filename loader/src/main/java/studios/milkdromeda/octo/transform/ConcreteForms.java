package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Makes the plain one where a class that could be made has become the
 * abstract half of two.
 *
 * <p>The game splits a class now and then: what was {@code MinecartRenderer}
 * is {@code AbstractMinecartRenderer}, with a {@code MinecartRenderer} beside
 * it that adds nothing. A mod that extends or holds one is right with the
 * first; one that makes one means the second, and Steam 'n' Rails' carts had
 * no renderer for making the first.
 */
public final class ConcreteForms implements Transformer {
    private static final String ABSTRACT = "/Abstract";

    private final MemberIndex index;

    public ConcreteForms(MemberIndex index) {
        this.index = index;
    }

    @Override
    public String name() {
        return "concrete-forms";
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
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;

        for (MethodNode method : node.methods) {
            Deque<TypeInsnNode> making = new ArrayDeque<>();

            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW) {
                    making.push(type);
                } else if (insn instanceof MethodInsnNode call && call.name.equals("<init>") && !making.isEmpty()
                        && making.peek().desc.equals(call.owner)) {
                    TypeInsnNode made = making.pop();
                    String concrete = concrete(call.owner, call.desc);

                    if (concrete != null) {
                        made.desc = concrete;
                        call.owner = concrete;
                        changed = true;
                    }
                } else if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC) {
                    String grown = grown(call.owner, call.name + call.desc);

                    if (grown != null) {
                        call.owner = grown;
                        changed = true;
                    }
                } else if (insn instanceof InvokeDynamicInsnNode dynamic) {
                    for (int i = 0; i < dynamic.bsmArgs.length; i++) {
                        if (dynamic.bsmArgs[i] instanceof Handle handle
                                && (handle.getTag() == Opcodes.H_NEWINVOKESPECIAL
                                || handle.getTag() == Opcodes.H_INVOKESTATIC)) {
                            String concrete = handle.getTag() == Opcodes.H_INVOKESTATIC
                                    ? grown(handle.getOwner(), handle.getName() + handle.getDesc())
                                    : concrete(handle.getOwner(), handle.getDesc());

                            if (concrete != null) {
                                dynamic.bsmArgs[i] = new Handle(handle.getTag(), concrete, handle.getName(),
                                        handle.getDesc(), false);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        if (!changed) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** The class to make instead, or {@code null} when this one can be made or has no plain form. */
    private String concrete(String owner, String constructor) {
        int at = owner.lastIndexOf(ABSTRACT);
        String grown = at < 0 ? grown(owner, "<init>" + constructor) : null;

        if (grown != null) {
            return grown;
        }

        if (!owner.startsWith("net/minecraft/") || at < 0 || owner.indexOf('/', at + 1) >= 0) {
            return null;
        }

        String plain = owner.substring(0, at + 1) + owner.substring(at + ABSTRACT.length());
        MemberIndex.Shape shape = index.shape(plain);
        return shape != null && shape.isConcrete() && !index.shape(owner).isConcrete()
                && index.isSubtype(plain, owner) && shape.methods().contains("<init>" + constructor) ? plain : null;
    }

    /**
     * The grown-up form of a model that became abstract when the young got
     * models of their own: {@code AdultBeeModel} is what {@code BeeModel} was.
     *
     * @param method what is called of it, which it has to have and the abstract one must not
     */
    private String grown(String owner, String method) {
        if (!owner.startsWith("net/minecraft/client/model/")) {
            return null;
        }

        MemberIndex.Shape was = index.shape(owner);

        if (was == null || was.isConcrete() || !method.startsWith("<init>") && was.methods().contains(method)) {
            return null;
        }

        int name = owner.lastIndexOf('/') + 1;
        String adult = owner.substring(0, name) + "Adult" + owner.substring(name);
        MemberIndex.Shape shape = index.shape(adult);
        return shape != null && shape.isConcrete() && index.isSubtype(adult, owner)
                && shape.methods().contains(method) ? adult : null;
    }
}
