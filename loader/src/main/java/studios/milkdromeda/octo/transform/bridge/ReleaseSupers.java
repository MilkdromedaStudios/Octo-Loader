package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import studios.milkdromeda.octo.transform.MemberIndex;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;

import java.util.Arrays;
import java.util.List;

/**
 * Gives older classes the superclass that does for them what the one they
 * name did in the release they were written for ({@link InPlaceOf}).
 */
public final class ReleaseSupers implements Transformer {
    private final GameBridges bridges;
    /** Packages outside any mod that are written for the bridged release too. */
    private final List<String> covered;
    /** The bridged release's members, when only what that release had lost is answered for; or {@code null}. */
    private final MemberIndex lost;

    public ReleaseSupers(GameBridges bridges, List<String> covered) {
        this(bridges, covered, null);
    }

    private ReleaseSupers(GameBridges bridges, List<String> covered, MemberIndex lost) {
        this.bridges = bridges;
        this.covered = List.copyOf(covered);
        this.lost = lost;
    }

    /**
     * The same for a class from further back, whose superclass had no longer
     * the constructor it calls by the bridged release: before that call is
     * made over to the constructor there is, with nothing to give it.
     */
    public static ReleaseSupers early(MemberIndex bridged, GameBridges bridges) {
        return new ReleaseSupers(bridges, List.of(), bridged);
    }

    @Override
    public String name() {
        return lost != null ? "early-supers" : "release-supers";
    }

    /** Whether the class calls a constructor of its superclass that the bridged release has not got. */
    private boolean callsLostConstructor(ClassReader reader, String superName) {
        boolean[] found = { false };
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return !name.equals("<init>") ? null : new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String form, boolean itf) {
                        found[0] |= method.equals("<init>") && owner.equals(superName)
                                && lost.exists(owner) && !lost.hasMethod(owner, method, form);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0];
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null ? context.mod().isFromAnotherVersion()
                : LibraryNames.isIn(covered, className);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);
        String was = reader.getSuperName();
        GameBridges.Super now = was == null ? null : bridges.superclassFor(was);

        if (now == null || now.owner().equals(className) || (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0
                || lost != null && !callsLostConstructor(reader, was)) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                    String[] interfaces) {
                String[] all = interfaces;

                if (!now.as().isEmpty() && !List.of(interfaces).contains(now.as())) {
                    all = Arrays.copyOf(interfaces, interfaces.length + 1);
                    all[interfaces.length] = now.as();
                }

                super.visit(version, access, name, null, now.owner(), all);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature,
                        exceptions)) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String form, boolean itf) {
                        super.visitMethodInsn(opcode, opcode == Opcodes.INVOKESPECIAL && owner.equals(was)
                                ? now.owner() : owner, method, form, itf);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }
}
