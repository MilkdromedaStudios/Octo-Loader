package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import studios.milkdromeda.octo.transform.MemberIndex;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Has the game reach the methods a mod overrides in a form the game has
 * changed since.
 *
 * <p>An override whose parameters changed is not one any more: the game calls
 * the method it has, and the mod's is never reached. Every screen and widget
 * drew nothing on 26.4 for it. The class is given the game's form of the
 * method, which calls the mod's.
 */
public final class ReleaseOverrides implements Transformer {
    private static final OctoLog LOG = OctoLog.of(ReleaseOverrides.class);

    private final MemberIndex before;
    private final MemberIndex game;
    private final Fit fit;
    private final GameBridges bridges;
    /** Packages outside any mod that are written for the bridged release too. */
    private final List<String> covered;

    /**
     * @param before  the game as it was in the release bridged from, which is what a mod's methods were written for
     * @param game    the game as it is
     * @param covered packages outside any mod written for that release as well: a loader's API
     */
    public ReleaseOverrides(MemberIndex before, MemberIndex game, GameBridges bridges, List<String> covered) {
        this.before = before;
        this.game = game;
        this.fit = new Fit(game, bridges);
        this.bridges = bridges;
        this.covered = List.copyOf(covered);
    }

    @Override
    public String name() {
        return "release-overrides";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null ? context.mod().isFromAnotherVersion()
                : LibraryNames.isIn(covered, className);
    }

    private record Method(String name, String descriptor, int access) {
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);

        if (reader.getSuperName() == null) {
            return bytes;
        }

        List<String> parents = new ArrayList<>();
        parents.add(reader.getSuperName());
        parents.addAll(List.of(reader.getInterfaces()));

        // Most of a mod's classes extend nothing of the game's.
        if (parents.stream().noneMatch(this::reachesGame)) {
            return bytes;
        }

        List<Method> declared = new ArrayList<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                declared.add(new Method(name, descriptor, access));
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        Set<String> taken = new LinkedHashSet<>();
        declared.forEach(method -> taken.add(method.name() + method.descriptor()));
        Map<Method, Target> missed = new LinkedHashMap<>();

        for (Method method : declared) {
            if ((method.access() & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0
                    || method.name().charAt(0) == '<') {
                continue;
            }

            Target target = target(parents, method);

            if (target != null && taken.add(method.name() + target.descriptor())) {
                missed.put(method, target);
            }
        }

        boolean isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
        Map<Method, GameBridges.OldForm> spelled = new LinkedHashMap<>();

        // The old forms a method of this class spells with narrower types.
        Map<GameBridges.OldForm, Method> narrowed = new LinkedHashMap<>();

        for (Method method : isInterface ? List.<Method>of() : declared) {
            if ((method.access() & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) {
                continue;
            }

            for (GameBridges.OldForm form : bridges.oldForms(method.name())) {
                if (parents.stream().noneMatch(parent -> game.isSubtype(parent, form.owner()))) {
                    continue;
                }

                if (form.descriptor().equals(method.descriptor())) {
                    spelled.put(method, form);
                    missed.remove(method);
                } else if (isNarrower(method.descriptor(), form.descriptor())) {
                    narrowed.put(form, method);
                }
            }
        }

        // Overriding the narrower method of a class of the game's between, a
        // mod's had no need of the form itself: that class called the one from
        // the other, and does not any more.
        narrowed.keySet().removeIf(form -> taken.contains(form.name() + form.descriptor()));

        for (Map.Entry<GameBridges.OldForm, Method> one : narrowed.entrySet()) {
            spelled.put(new Method(one.getKey().name(), one.getKey().descriptor(), Opcodes.ACC_PUBLIC), one.getKey());
            taken.add(one.getKey().name() + one.getKey().descriptor());
            missed.remove(one.getValue());
        }

        if (missed.isEmpty() && spelled.isEmpty()) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                    String[] interfaces) {
                Set<String> all = new LinkedHashSet<>(List.of(interfaces));
                spelled.values().forEach(form -> all.add(form.iface()));
                super.visit(version, access, name, all.size() == interfaces.length ? signature : null, superName,
                        all.toArray(String[]::new));
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                boolean asked = spelled.containsKey(new Method(name, descriptor, access));
                return super.visitMethod(asked ? access & ~Opcodes.ACC_PROTECTED | Opcodes.ACC_PUBLIC : access, name,
                        descriptor, signature, exceptions);
            }

            @Override
            public void visitEnd() {
                narrowed.forEach((form, method) -> widen(cv, className, form, method));
                spelled.values().forEach(form -> form.adapters().stream()
                        .filter(adapter -> taken.add(adapter.name() + withoutReceiver(adapter.descriptor())))
                        .forEach(adapter -> write(cv, adapter)));
                missed.forEach((method, target) -> write(cv, className, isInterface, method, target));
                super.visitEnd();
            }
        }, 0);
        LOG.debug("{} is called through this Minecraft's form of {}", className.replace('/', '.'),
                java.util.stream.Stream.concat(missed.keySet().stream(), spelled.keySet().stream())
                        .map(Method::name).toList());
        return writer.toByteArray();
    }

    /** Whether a method takes and answers what another does, each the same or a kind of it. */
    private boolean isNarrower(String descriptor, String form) {
        Type[] own = Type.getArgumentTypes(descriptor);
        Type[] wider = Type.getArgumentTypes(form);

        if (own.length != wider.length || !isKindOf(Type.getReturnType(descriptor), Type.getReturnType(form))) {
            return false;
        }

        for (int i = 0; i < own.length; i++) {
            if (!isKindOf(own[i], wider[i])) {
                return false;
            }
        }

        return true;
    }

    private boolean isKindOf(Type own, Type wider) {
        return own.equals(wider) || own.getSort() == Type.OBJECT && wider.getSort() == Type.OBJECT
                && game.isSubtype(own.getInternalName(), wider.getInternalName());
    }

    /** The form itself, which calls the narrower method with what it is given. */
    private static void widen(ClassVisitor writer, String className, GameBridges.OldForm form, Method method) {
        MethodVisitor out = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE,
                form.name(), form.descriptor(), null, null);
        out.visitCode();
        out.visitVarInsn(Opcodes.ALOAD, 0);
        Type[] given = Type.getArgumentTypes(form.descriptor());
        Type[] taken = Type.getArgumentTypes(method.descriptor());
        int slot = 1;

        for (int i = 0; i < given.length; i++) {
            out.visitVarInsn(given[i].getOpcode(Opcodes.ILOAD), slot);
            slot += given[i].getSize();

            if (!given[i].equals(taken[i])) {
                out.visitTypeInsn(Opcodes.CHECKCAST, taken[i].getInternalName());
            }
        }

        out.visitMethodInsn(Opcodes.INVOKEVIRTUAL, className, method.name(), method.descriptor(), false);
        out.visitInsn(Type.getReturnType(form.descriptor()).getOpcode(Opcodes.IRETURN));
        out.visitMaxs(0, 0);
        out.visitEnd();
    }

    private boolean reachesGame(String type) {
        for (String at = type; at != null && !at.startsWith("java/"); ) {
            if (Fit.isGame(at)) {
                return true;
            }

            MemberIndex.Shape shape = game.shape(at);

            if (shape == null) {
                return false;
            }

            for (String iface : shape.interfaces()) {
                if (reachesGame(iface)) {
                    return true;
                }
            }

            at = shape.superName();
        }

        return false;
    }

    /** The game's form of a method, and how its parameters make the mod's. */
    private record Target(String descriptor, List<Fit.Piece> pieces, Fit.Conversion result) {
    }

    private Target target(List<String> parents, Method method) {
        // A method the game has as it is, or that a class of the mod's above
        // this one declares, is reached already.
        String was = null;

        for (String parent : parents) {
            if (game.hasMethod(parent, method.name(), method.descriptor())) {
                return null;
            }

            if (was == null && before.hasMethod(parent, method.name(), method.descriptor())) {
                was = parent;
            }
        }

        if (was == null) {
            return null;
        }

        Target best = null;
        int cost = Integer.MAX_VALUE;

        for (String candidate : game.methodDescriptors(was, method.name())) {
            Integer access = game.methodAccess(was, method.name(), candidate);

            if (access == null || (access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_PRIVATE)) != 0
                    || before.hasMethodBefore(was, method.name(), candidate)) {
                continue;
            }

            Fit.Alignment alignment = fit.align(was, Type.getArgumentTypes(candidate),
                    Type.getArgumentTypes(method.descriptor()), true);
            Fit.Conversion result = fit.convert(Type.getReturnType(method.descriptor()),
                    Type.getReturnType(candidate), false);

            if (alignment != null && result != null && alignment.cost() < cost) {
                best = new Target(candidate, alignment.pieces(), result);
                cost = alignment.cost();
            }
        }

        return best;
    }

    private static String withoutReceiver(String descriptor) {
        return "(" + descriptor.substring(descriptor.indexOf(';') + 1);
    }

    /** The game's form of a method, done by the interface that spells the mod's. */
    private static void write(ClassVisitor writer, GameBridges.Bridge adapter) {
        String descriptor = withoutReceiver(adapter.descriptor());
        MethodVisitor out = writer.visitMethod(Opcodes.ACC_PUBLIC, adapter.name(), descriptor, null, null);
        out.visitCode();
        out.visitVarInsn(Opcodes.ALOAD, 0);
        int slot = 1;

        for (Type argument : Type.getArgumentTypes(descriptor)) {
            out.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slot);
            slot += argument.getSize();
        }

        Fit.call(out, adapter);
        out.visitInsn(Type.getReturnType(descriptor).getOpcode(Opcodes.IRETURN));
        out.visitMaxs(0, 0);
        out.visitEnd();
    }

    private static void write(ClassVisitor writer, String className, boolean isInterface, Method method,
            Target target) {
        Type[] given = Type.getArgumentTypes(target.descriptor());
        int[] slots = new int[given.length];
        int slot = 1;

        for (int i = 0; i < given.length; i++) {
            slots[i] = slot;
            slot += given[i].getSize();
        }

        MethodVisitor out = writer.visitMethod((method.access()
                & ~(Opcodes.ACC_ABSTRACT | Opcodes.ACC_FINAL | Opcodes.ACC_SYNCHRONIZED | Opcodes.ACC_NATIVE
                        | Opcodes.ACC_BRIDGE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC,
                method.name(), target.descriptor(), null, null);
        out.visitCode();
        out.visitVarInsn(Opcodes.ALOAD, 0);

        for (Fit.Piece piece : target.pieces()) {
            piece.write(out, i -> out.visitVarInsn(given[i].getOpcode(Opcodes.ILOAD), slots[i]));
        }

        out.visitMethodInsn(isInterface ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL, className, method.name(),
                method.descriptor(), isInterface);
        target.result().write(out);
        out.visitInsn(Type.getReturnType(target.descriptor()).getOpcode(Opcodes.IRETURN));
        out.visitMaxs(0, 0);
        out.visitEnd();
    }
}
