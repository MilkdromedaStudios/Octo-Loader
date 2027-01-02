package studios.milkdromeda.octo.transform;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * What the classes in this launch actually declare, read from their bytes.
 *
 * <p>Answering "does {@code Entity.getX()} exist here" by loading {@code Entity}
 * is the wrong way round when the question is being asked from inside the load
 * of some other class: it drags half the game in early and can recurse into the
 * class being defined. So the hierarchy is read from class files instead —
 * {@code SKIP_CODE}, memoised per class — which is cheap enough to ask about
 * every reference a translated mod makes.
 *
 * <p>Members a mixin adds are not in any class file, so the interfaces mods'
 * mixins give their targets can be registered with {@link #addInterface}; a
 * call through Fabric API's injected {@code FabricItemStack} methods on
 * {@code ItemStack} is then a call to something that exists.
 */
public final class MemberIndex {
    /**
     * One class, as far as linking against it is concerned.
     *
     * @param access each member's access flags, a method's under {@code name(descriptor)} and a
     *               field's under {@code name:descriptor}
     */
    public record Shape(String name, String superName, List<String> interfaces, boolean isInterface,
            Set<String> methods, Set<String> fields, Set<String> staticMethods, Map<String, Integer> access,
            int classAccess) {
        /** Whether {@code new} can make one: neither an interface nor abstract. */
        public boolean isConcrete() {
            return (classAccess & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT)) == 0;
        }
    }

    private static final Shape ABSENT = new Shape("", null, List.of(), false, Set.of(), Set.of(), Set.of(),
            Map.of(), 0);

    private final Function<String, byte[]> classBytes;
    private final Map<String, Shape> shapes = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> addedInterfaces = new ConcurrentHashMap<>();

    /** The index this one is an older look at, or {@code null} when it is of the game as it is. */
    private final MemberIndex now;
    /** For an older look: what a class declared then, without what it declares now. */
    private final Map<String, Shape> then = new ConcurrentHashMap<>();
    /** The older looks at this index, which keep what they read through it. */
    private final List<MemberIndex> looks = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** @param classBytes the class file for an internal name, or {@code null} when nothing has it */
    public MemberIndex(Function<String, byte[]> classBytes) {
        this(classBytes, null);
    }

    private MemberIndex(Function<String, byte[]> classBytes, MemberIndex now) {
        this.classBytes = classBytes;
        this.now = now;
    }

    /**
     * This index with the game as an older release had it: its classes declare
     * what they did then as well as what they do now, and extend what they did
     * then. What is told apart by it is whether a member a mod names is one
     * the mod was right to expect of that release.
     *
     * @param older the class files of that release, in the names the game uses now
     */
    public MemberIndex asOf(Function<String, byte[]> older) {
        MemberIndex look = new MemberIndex(older, this);
        looks.add(look);
        return look;
    }

    /**
     * Whether the older release this is a look at had the method, whatever
     * the game has now. Of an index that is no such look: whether it is there.
     */
    public boolean hasMethodBefore(String owner, String name, String descriptor) {
        if (now == null) {
            return hasMethod(owner, name, descriptor);
        }

        java.util.ArrayDeque<String> pending = new java.util.ArrayDeque<>(List.of(owner));
        Set<String> seen = new HashSet<>();

        while (!pending.isEmpty()) {
            String type = pending.poll();

            if (!seen.add(type)) {
                continue;
            }

            Shape shape = shape(type);

            if (shape == null) {
                continue;
            }

            if (then.getOrDefault(type, shape).methods().contains(name + descriptor)) {
                return true;
            }

            if (shape.superName() != null) {
                pending.add(shape.superName());
            }

            pending.addAll(shape.interfaces());
        }

        return false;
    }

    /** Records that a mixin makes {@code target} implement {@code iface}. */
    public void addInterface(String target, String iface) {
        addedInterfaces.computeIfAbsent(target, ignored -> ConcurrentHashMap.newKeySet()).add(iface);
    }

    public boolean exists(String internalName) {
        return shape(internalName) != null;
    }

    /** @return whether the class is an interface, or {@code null} when it is not here */
    public Boolean isInterface(String internalName) {
        Shape shape = shape(internalName);
        return shape == null ? null : shape.isInterface();
    }

    /** Whether {@code owner} or anything it inherits from declares this method. */
    public boolean hasMethod(String owner, String name, String descriptor) {
        if (name.equals("<init>")) {
            // Constructors are the class's own; a superclass's do not count.
            Shape shape = shape(owner);
            return shape != null && shape.methods().contains(name + descriptor);
        }

        return findMethodOwner(owner, name + descriptor, new HashSet<>()) != null;
    }

    /** @return whether the method found is static, or {@code null} when it is not found */
    public Boolean isStaticMethod(String owner, String name, String descriptor) {
        Shape declaring = findMethodOwner(owner, name + descriptor, new HashSet<>());
        return declaring == null ? null : declaring.staticMethods().contains(name + descriptor);
    }

    public boolean hasField(String owner, String name, String descriptor) {
        return hasField(owner, name + ":" + descriptor, new HashSet<>());
    }

    /**
     * The access flags of the field a read or write would reach: the nearest
     * declaration up the hierarchy.
     *
     * @return the flags, or {@code null} when the field is not found
     */
    public Integer fieldAccess(String owner, String name, String descriptor) {
        String key = name + ":" + descriptor;

        for (String type = owner; type != null; ) {
            Shape shape = shape(type);

            if (shape == null) {
                return null;
            }

            if (shape.fields().contains(key)) {
                return shape.access().get(key);
            }

            type = shape.superName();
        }

        return null;
    }

    /** The types of the fields a class of this kind has under a name, its own first. */
    public List<String> fieldTypes(String owner, String name) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (String type = owner; type != null && seen.add(type); ) {
            Shape shape = shape(type);

            if (shape == null) {
                break;
            }

            for (String field : shape.fields()) {
                if (field.startsWith(name + ":")) {
                    out.add(field.substring(name.length() + 1));
                }
            }

            type = shape.superName();
        }

        return out;
    }

    /**
     * The descriptors {@code owner} answers {@code name} with: its own and
     * everything it inherits, except for constructors, which are never
     * inherited.
     */
    public List<String> methodDescriptors(String owner, String name) {
        Set<String> out = new LinkedHashSet<>();
        collectDescriptors(owner, name + "(", !name.equals("<init>"), out, new HashSet<>());
        return new ArrayList<>(out);
    }

    private void collectDescriptors(String owner, String prefix, boolean inherited, Set<String> out,
            Set<String> seen) {
        if (owner == null || !seen.add(owner)) {
            return;
        }

        Shape shape = shape(owner);

        if (shape == null) {
            return;
        }

        for (String method : shape.methods()) {
            if (method.startsWith(prefix)) {
                out.add(method.substring(prefix.length() - 1));
            }
        }

        if (inherited) {
            collectDescriptors(shape.superName(), prefix, true, out, seen);

            for (String iface : allInterfaces(shape)) {
                collectDescriptors(iface, prefix, true, out, seen);
            }
        }
    }

    /**
     * The access flags of the method a call would reach: the owner's own for a
     * constructor, otherwise the nearest declaration up the hierarchy.
     *
     * @return the flags, or {@code null} when the method is not found
     */
    public Integer methodAccess(String owner, String name, String descriptor) {
        String key = name + descriptor;
        Shape declaring = name.equals("<init>") ? shape(owner) : findMethodOwner(owner, key, new HashSet<>());
        return declaring == null ? null : declaring.access().get(key);
    }

    /**
     * Whether {@code type}, a class above it or an interface of any of them
     * that {@code declarer} accepts declares the method. Asked of a class's
     * supertypes, it says whether a method of the class overrides one of, say,
     * the game's.
     */
    public boolean isDeclaredFrom(String type, String name, String descriptor,
            java.util.function.Predicate<String> declarer) {
        return declaredIn(type, name + descriptor, declarer, new HashSet<>());
    }

    private boolean declaredIn(String type, String key, java.util.function.Predicate<String> declarer,
            Set<String> seen) {
        if (type == null || !seen.add(type)) {
            return false;
        }

        Shape shape = shape(type);

        if (shape == null) {
            return false;
        }

        if (shape.methods().contains(key) && declarer.test(type)) {
            return true;
        }

        if (declaredIn(shape.superName(), key, declarer, seen)) {
            return true;
        }

        for (String iface : shape.interfaces()) {
            if (declaredIn(iface, key, declarer, seen)) {
                return true;
            }
        }

        return false;
    }

    /** The owner's own public static methods returning it with these parameters, in declaration order. */
    public List<String> staticFactories(String owner, String parameters) {
        Shape shape = shape(owner);
        List<String> out = new ArrayList<>();

        if (shape == null) {
            return out;
        }

        String suffix = parameters + "L" + owner + ";";

        for (String method : shape.methods()) {
            Integer access = shape.access().get(method);

            if (access != null && (access & Opcodes.ACC_STATIC) != 0 && (access & Opcodes.ACC_PUBLIC) != 0
                    && method.endsWith(suffix) && method.indexOf('(') == method.length() - suffix.length()) {
                out.add(method.substring(0, method.indexOf('(')));
            }
        }

        return out;
    }

    /** Whether a value of {@code type} can be used where {@code ancestor} is expected. */
    public boolean isSubtype(String type, String ancestor) {
        if (type.equals(ancestor) || ancestor.equals("java/lang/Object")) {
            return true;
        }

        return isSubtype(type, ancestor, new HashSet<>());
    }

    private boolean isSubtype(String type, String ancestor, Set<String> seen) {
        if (type == null || !seen.add(type)) {
            return false;
        }

        if (type.equals(ancestor)) {
            return true;
        }

        Shape shape = shape(type);

        if (shape == null) {
            return false;
        }

        if (isSubtype(shape.superName(), ancestor, seen)) {
            return true;
        }

        for (String iface : allInterfaces(shape)) {
            if (isSubtype(iface, ancestor, seen)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Whether a type is unknowable rather than absent: an owner whose ancestry
     * leaves the classes this index can read (the JDK, say) may inherit
     * anything, so nothing about it is ever reported missing.
     */
    public boolean isFullyKnown(String owner) {
        return isFullyKnown(owner, new HashSet<>());
    }

    private boolean isFullyKnown(String owner, Set<String> seen) {
        if (owner == null || owner.equals("java/lang/Object") || !seen.add(owner)) {
            return true;
        }

        Shape shape = shape(owner);

        if (shape == null) {
            return false;
        }

        if (!isFullyKnown(shape.superName(), seen)) {
            return false;
        }

        for (String iface : allInterfaces(shape)) {
            if (!isFullyKnown(iface, seen)) {
                return false;
            }
        }

        return true;
    }

    private Shape findMethodOwner(String owner, String key, Set<String> seen) {
        if (owner == null || !seen.add(owner)) {
            return null;
        }

        Shape shape = shape(owner);

        if (shape == null) {
            return null;
        }

        if (shape.methods().contains(key)) {
            return shape;
        }

        Shape found = findMethodOwner(shape.superName(), key, seen);

        if (found != null) {
            return found;
        }

        for (String iface : allInterfaces(shape)) {
            found = findMethodOwner(iface, key, seen);

            if (found != null) {
                return found;
            }
        }

        // Every interface answers Object's methods.
        return shape.isInterface() ? findMethodOwner("java/lang/Object", key, seen) : null;
    }

    private boolean hasField(String owner, String key, Set<String> seen) {
        if (owner == null || !seen.add(owner)) {
            return false;
        }

        Shape shape = shape(owner);

        if (shape == null) {
            return false;
        }

        if (shape.fields().contains(key)) {
            return true;
        }

        if (hasField(shape.superName(), key, seen)) {
            return true;
        }

        for (String iface : allInterfaces(shape)) {
            if (hasField(iface, key, seen)) {
                return true;
            }
        }

        return false;
    }

    private List<String> allInterfaces(Shape shape) {
        Set<String> added = (now == null ? this : now).addedInterfaces.get(shape.name());

        if (added == null || added.isEmpty()) {
            return shape.interfaces();
        }

        List<String> out = new ArrayList<>(shape.interfaces());
        out.addAll(added);
        return out;
    }

    /**
     * Forgets the classes found missing, once something can supply them that
     * could not before: classes added back from an older release become
     * readable when the restorer is installed.
     */
    public void forgetAbsent() {
        shapes.values().removeIf(shape -> shape == ABSENT);
    }

    /**
     * The classes each thread is in the middle of reading. A thread's own, so
     * that what one thread is told never depends on what another happens to be
     * doing: two threads reading the same class each read it, and both get the
     * same answer.
     */
    private static final ThreadLocal<Set<String>> READING = ThreadLocal.withInitial(HashSet::new);

    /**
     * Whether this thread is reading a class's shape right now.
     *
     * <p>A shape is read from the class as the loader's transformers leave it,
     * since they add members, widen access and change supertypes. The
     * transformers that themselves ask this index ({@link Transformer#readsMemberIndex})
     * only rewrite what a class does with other classes' members, never what
     * it declares that anything else links against, so they are left out of
     * such a read. That is what keeps a read from setting off the reads of
     * everything the class mentions, and what makes a shape the same whichever
     * class happened to ask for it first.
     */
    public static boolean isReading() {
        return !READING.get().isEmpty();
    }

    /** @return the class's shape, or {@code null} when nothing has it */
    public Shape shape(String internalName) {
        if (internalName == null || internalName.isEmpty() || internalName.charAt(0) == '[') {
            return null;
        }

        if (now != null) {
            return olderShape(internalName);
        }

        Shape shape = shapes.get(internalName);

        if (shape == null) {
            Set<String> reading = READING.get();

            // Only something handed a class on its way to being read can ask
            // about that same class; it is told nothing is known rather than
            // going round again.
            if (!reading.add(internalName)) {
                return null;
            }

            try {
                shape = read(internalName);
            } finally {
                reading.remove(internalName);
            }

            Shape raced = shapes.putIfAbsent(internalName, shape);

            if (raced != null) {
                shape = raced;
            }
        }

        return shape == ABSENT ? null : shape;
    }

    /** A game class as it was and is at once; anything else as it is. */
    private Shape olderShape(String internalName) {
        Shape known = shapes.get(internalName);

        if (known != null) {
            return known;
        }

        Shape old = read(internalName);

        // A JDK class is read the same way by either.
        if (old == ABSENT || internalName.startsWith("java/")) {
            return now.shape(internalName);
        }

        Shape current = now.shape(internalName);
        then.put(internalName, old);

        if (current == null) {
            // Gone, or being read at this moment; only the first is for good.
            return old;
        }

        Set<String> interfaces = new LinkedHashSet<>(old.interfaces());
        interfaces.addAll(current.interfaces());
        Set<String> methods = new LinkedHashSet<>(old.methods());
        methods.addAll(current.methods());
        Set<String> fields = new LinkedHashSet<>(old.fields());
        fields.addAll(current.fields());
        Set<String> staticMethods = new LinkedHashSet<>(old.staticMethods());
        staticMethods.addAll(current.staticMethods());
        // What the access rules opened is open: the newer flags where both have it.
        Map<String, Integer> access = new java.util.HashMap<>(old.access());
        access.putAll(current.access());
        // A class the loader API's patches gave a superclass has it in every look.
        String above = "java/lang/Object".equals(old.superName()) ? current.superName() : old.superName();
        Shape both = new Shape(internalName, above, List.copyOf(interfaces), current.isInterface(),
                methods, fields, staticMethods, access, current.classAccess());
        shapes.put(internalName, both);
        return both;
    }

    /**
     * Forgets every shape read so far. For when the transformers a shape is
     * read through have changed: a class read before access rules were
     * installed would otherwise keep the access it had without them.
     */
    public void forgetAll() {
        shapes.clear();
        looks.forEach(MemberIndex::forgetAll);
    }

    private Shape read(String internalName) {
        byte[] bytes;

        try {
            bytes = classBytes.apply(internalName);
        } catch (RuntimeException e) {
            bytes = null;
        }

        if (bytes == null) {
            return internalName.startsWith("java/") ? jdkShape(internalName) : ABSENT;
        }

        try {
            Set<String> methods = new LinkedHashSet<>();
            Set<String> staticMethods = new LinkedHashSet<>();
            Set<String> fields = new LinkedHashSet<>();
            Map<String, Integer> memberAccess = new java.util.HashMap<>();
            String[] header = new String[1];
            List<String> interfaces = new ArrayList<>();
            boolean[] isInterface = new boolean[1];
            int[] classAccess = new int[1];

            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature, String superName,
                        String[] declared) {
                    header[0] = superName;
                    isInterface[0] = (access & Opcodes.ACC_INTERFACE) != 0;
                    classAccess[0] = access;

                    if (declared != null) {
                        interfaces.addAll(List.of(declared));
                    }
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                        String[] exceptions) {
                    methods.add(name + descriptor);
                    memberAccess.put(name + descriptor, access);

                    if ((access & Opcodes.ACC_STATIC) != 0) {
                        staticMethods.add(name + descriptor);
                    }

                    return null;
                }

                @Override
                public FieldVisitor visitField(int access, String name, String descriptor, String signature,
                        Object value) {
                    fields.add(name + ":" + descriptor);
                    memberAccess.put(name + ":" + descriptor, access);
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

            return new Shape(internalName, header[0], List.copyOf(interfaces), isInterface[0], methods, fields,
                    staticMethods, memberAccess, classAccess[0]);
        } catch (RuntimeException e) {
            return ABSENT;
        }
    }

    /**
     * The JDK's classes are not on the loader's path as files, but they are
     * there: their shape is read by reflection, which for {@code java.*} is
     * always safe.
     */
    private static Shape jdkShape(String internalName) {
        try {
            Class<?> type = Class.forName(internalName.replace('/', '.'), false, null);
            Set<String> methods = new LinkedHashSet<>();
            Set<String> staticMethods = new LinkedHashSet<>();
            Set<String> fields = new LinkedHashSet<>();
            Map<String, Integer> memberAccess = new java.util.HashMap<>();

            for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                String key = method.getName() + org.objectweb.asm.Type.getMethodDescriptor(method);
                methods.add(key);
                memberAccess.put(key, method.getModifiers());

                if (java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                    staticMethods.add(key);
                }
            }

            for (java.lang.reflect.Constructor<?> constructor : type.getDeclaredConstructors()) {
                String key = "<init>" + org.objectweb.asm.Type.getConstructorDescriptor(constructor);
                methods.add(key);
                memberAccess.put(key, constructor.getModifiers());
            }

            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                String key = field.getName() + ":" + org.objectweb.asm.Type.getDescriptor(field.getType());
                fields.add(key);
                memberAccess.put(key, field.getModifiers());
            }

            List<String> interfaces = new ArrayList<>();

            for (Class<?> iface : type.getInterfaces()) {
                interfaces.add(iface.getName().replace('.', '/'));
            }

            return new Shape(internalName, type.getSuperclass() == null ? null
                    : type.getSuperclass().getName().replace('.', '/'), interfaces, type.isInterface(), methods,
                    fields, staticMethods, memberAccess, type.getModifiers()
                            | (type.isInterface() ? Opcodes.ACC_INTERFACE : 0));
        } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            return ABSENT;
        }
    }
}
