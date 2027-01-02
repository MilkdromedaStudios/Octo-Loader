package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.Method;
import studios.milkdromeda.octo.mod.version.Version;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * What the classes Octo carries for a game past the release it bridges from
 * ({@code src/bridge264}) answer for.
 *
 * <p>Those classes are compiled against the newer game itself, so what does
 * the work is ordinary code the compiler checked; this is only the table of
 * which method stands in for which dropped member, read from the marks on
 * them ({@link Instead}, {@link Converts}, {@link Supplies}).
 */
public final class GameBridges {
    private static final OctoLog LOG = OctoLog.of(GameBridges.class);

    public static final GameBridges NONE = new GameBridges();

    /** A static method of a bridge class. */
    public record Bridge(String owner, String name, String descriptor, boolean onInterface) {
        public Type result() {
            return Type.getReturnType(descriptor);
        }
    }

    /** A superclass older classes get, and the interface they gain with it, or "". */
    public record Super(String owner, String as) {
    }

    /**
     * The old form of a method mods override.
     *
     * @param owner    the game class it was of
     * @param iface    the interface that spells it
     * @param adapters the game's forms, each taking the interface first
     */
    public record OldForm(String owner, String iface, String name, String descriptor, List<Bridge> adapters) {
    }

    /**
     * Something a game method asks.
     *
     * @param after   once it is done, rather than before
     * @param changes the argument the answer is put in the place of, or -1
     */
    public record Ask(Bridge bridge, boolean after, int changes) {
    }

    private final Map<String, Bridge> calls = new HashMap<>();
    private final Map<String, Bridge> supers = new HashMap<>();
    private final Map<String, Map<String, Bridge>> callsByName = new HashMap<>();
    private final Map<String, Map<String, Bridge>> supersByName = new HashMap<>();
    private final Map<String, Super> superclasses = new HashMap<>();
    private final Map<String, List<OldForm>> oldForms = new HashMap<>();
    private final Map<String, Map<String, List<Ask>>> asked = new HashMap<>();
    private final Map<String, java.util.Set<String>> opened = new HashMap<>();
    private final Map<String, Map<String, Bridge>> wrapped = new HashMap<>();
    private final Map<String, Bridge> reads = new HashMap<>();
    /** The fields and calls whose names mean something else now. */
    private final java.util.Set<String> renamed = new java.util.HashSet<>();
    /** The calls answered only for mods from before some version. */
    private final Map<String, Dated> dated = new HashMap<>();
    private final Map<String, Bridge> writes = new HashMap<>();
    private final Map<String, List<Bridge>> conversions = new HashMap<>();
    private final Map<String, Bridge> supplies = new HashMap<>();

    private GameBridges() {
    }

    /**
     * @param names   the bridge classes, by internal name
     * @param classes the class file for one of them
     */
    public static GameBridges read(Iterable<String> names, Function<String, byte[]> classes) {
        GameBridges out = new GameBridges();

        for (String name : names) {
            byte[] bytes = classes.apply(name);

            if (bytes != null) {
                out.read(bytes);
            }
        }

        LOG.debug("bridging {} dropped call(s), {} field(s), {} type(s)", out.calls.size(),
                out.reads.size() + out.writes.size(), out.conversions.size());
        return out;
    }

    public boolean isEmpty() {
        return calls.isEmpty() && reads.isEmpty() && conversions.isEmpty();
    }

    /**
     * What answers for a call.
     *
     * @param descriptor the call's own descriptor, with the receiver's type
     *                   first when it has one
     */
    public Bridge call(String owner, String name, String descriptor) {
        return calls.get(owner + "." + name + descriptor);
    }

    /**
     * What answers for a call, or for an override's to what it overrides, that
     * names narrower types than the bridge does: a zombie renderer's is handed
     * a zombie where every other is handed an entity.
     *
     * @param isA whether the first of two types is the second, or one below it
     */
    public Bridge wider(boolean above, String owner, String name, String descriptor,
            java.util.function.BiPredicate<String, String> isA) {
        Type[] given = null;

        for (Map.Entry<String, Bridge> form : (above ? supersByName : callsByName)
                .getOrDefault(owner + "." + name, Map.of()).entrySet()) {
            if (given == null) {
                given = Type.getArgumentTypes(descriptor);
            }

            Type[] taken = Type.getArgumentTypes(form.getKey());
            boolean fits = taken.length == given.length;

            for (int i = 0; fits && i < taken.length; i++) {
                fits = taken[i].equals(given[i]) || taken[i].getSort() == Type.OBJECT
                        && given[i].getSort() == Type.OBJECT
                        && isA.test(given[i].getInternalName(), taken[i].getInternalName());
            }

            Type answered = Type.getReturnType(form.getKey());
            Type wanted = Type.getReturnType(descriptor);

            if (fits && (answered.equals(wanted) || answered.getSort() >= Type.ARRAY
                    && wanted.getSort() >= Type.ARRAY)) {
                return form.getValue();
            }
        }

        return null;
    }

    /** What answers for the call an override makes to the method it overrides. */
    public Bridge superCall(String owner, String name, String descriptor) {
        return supers.get(owner + "." + name + descriptor);
    }

    /** What a class that extends this one extends instead, or {@code null}. */
    public Super superclassFor(String superName) {
        return superclasses.get(superName);
    }

    /** The methods of this name whose old form has to be told apart by hand. */
    public List<OldForm> oldForms(String method) {
        return oldForms.getOrDefault(method, List.of());
    }

    /** What each method of a game class asks, by name and descriptor. */
    public Map<String, List<Ask>> asked(String className) {
        return asked.getOrDefault(className, Map.of());
    }

    /** The members of a game class to be made reachable, by name. */
    public java.util.Set<String> opened(String className) {
        return opened.getOrDefault(className, java.util.Set.of());
    }

    /** What each constant of a game class passes through as it is set, by the field's name. */
    public Map<String, Bridge> wrapped(String className) {
        return wrapped.getOrDefault(className, Map.of());
    }

    /** The game classes that are changed themselves. */
    public boolean changes(String className) {
        return asked.containsKey(className) || opened.containsKey(className) || wrapped.containsKey(className);
    }

    /** What answers a call for a mod made for {@code builtFor} whatever the game has, or {@code null}. */
    public Bridge before(Version builtFor, String owner, String name, String descriptor) {
        Dated bridge = dated.get(owner + "." + name + descriptor);
        return bridge != null && builtFor.compareTo(bridge.version()) < 0 ? bridge.bridge() : null;
    }

    private record Dated(Version version, Bridge bridge) {
    }

    /** Whether the game's member of this name is not the one an older mod means by it. */
    public boolean isSomethingElse(String owner, String name, String descriptor, boolean isField) {
        return renamed.contains(owner + "." + name + (isField ? ":" : "") + descriptor);
    }

    /** What answers for reading a field; a {@code *} bridge takes the field's name. */
    public Bridge read(String owner, String name, String descriptor) {
        Bridge exact = reads.get(owner + "." + name + ":" + descriptor);
        return exact != null ? exact : reads.get(owner + ".*");
    }

    public Bridge write(String owner, String name, String descriptor) {
        return writes.get(owner + "." + name + ":" + descriptor);
    }

    /** The conversions that make a {@code to}, whatever they make it of. */
    public List<Bridge> conversionsTo(String to) {
        return conversions.getOrDefault(to, List.of());
    }

    /** What to pass for a parameter of this type nothing is at hand for. */
    public Bridge supplier(String owner, String descriptor) {
        Bridge own = supplies.get(owner + "." + descriptor);
        return own != null ? own : supplies.get(descriptor);
    }

    private void read(byte[] bytes) {
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            private String className;
            private boolean isInterface;
            private String overridden;
            private Method oldForm;
            private final List<Bridge> adapters = new ArrayList<>();

            @Override
            public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                if (annotation.equals(Type.getDescriptor(InPlaceOf.class))) {
                    return new Values() {
                        @Override
                        public void visitEnd() {
                            String with = one("with").isEmpty() ? className : one("with");
                            superclasses.put(one("value"), new Super(with, one("as")));
                        }
                    };
                }

                if (annotation.equals(Type.getDescriptor(Opens.class))) {
                    return new Values() {
                        @Override
                        public void visitEnd() {
                            for (String member : all("value")) {
                                int dot = member.lastIndexOf('.');
                                opened.computeIfAbsent(member.substring(0, dot), key -> new java.util.HashSet<>())
                                        .add(member.substring(dot + 1));
                            }
                        }
                    };
                }

                if (annotation.equals(Type.getDescriptor(Overridden.class))) {
                    return new Values() {
                        @Override
                        public void visitEnd() {
                            overridden = one("value");
                        }
                    };
                }

                return null;
            }

            @Override
            public void visitEnd() {
                if (overridden != null && oldForm != null) {
                    oldForms.computeIfAbsent(oldForm.getName(), key -> new ArrayList<>()).add(new OldForm(overridden,
                            className, oldForm.getName(), oldForm.getDescriptor(), List.copyOf(adapters)));
                }
            }

            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                    String[] interfaces) {
                className = name;
                isInterface = (access & Opcodes.ACC_INTERFACE) != 0;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                if ((access & Opcodes.ACC_STATIC) == 0) {
                    if ((access & Opcodes.ACC_ABSTRACT) != 0) {
                        oldForm = new Method(name, descriptor);
                    }

                    return null;
                }

                Bridge bridge = new Bridge(className, name, descriptor, isInterface);

                if (isInterface && (access & Opcodes.ACC_PUBLIC) != 0
                        && descriptor.startsWith("(L" + className + ";")) {
                    adapters.add(bridge);
                }

                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
                        if (annotation.equals(Type.getDescriptor(Converts.class))) {
                            conversions.computeIfAbsent(bridge.result().getDescriptor(), key -> new ArrayList<>())
                                    .add(bridge);
                        } else if (annotation.equals(Type.getDescriptor(Supplies.class))) {
                            return new Values() {
                                @Override
                                public void visitEnd() {
                                    supplies.put(one("value").isEmpty() ? bridge.result().getDescriptor()
                                            : one("value") + "." + bridge.result().getDescriptor(), bridge);
                                }
                            };
                        } else if (annotation.equals(Type.getDescriptor(Instead.class))) {
                            return instead(bridge);
                        } else if (annotation.equals(Type.getDescriptor(Wraps.class))) {
                            return new Values() {
                                @Override
                                public void visitEnd() {
                                    String field = one("value");
                                    int dot = field.lastIndexOf('.');
                                    wrapped.computeIfAbsent(field.substring(0, dot), key -> new HashMap<>())
                                            .put(field.substring(dot + 1), bridge);
                                }
                            };
                        } else if (annotation.equals(Type.getDescriptor(Asks.class))) {
                            return new Values() {
                                @Override
                                public void visitEnd() {
                                    String method = one("value");
                                    int dot = method.lastIndexOf('.', method.indexOf('('));
                                    asked.computeIfAbsent(method.substring(0, dot), key -> new HashMap<>())
                                            .computeIfAbsent(method.substring(dot + 1), key -> new ArrayList<>())
                                            .add(new Ask(bridge, one("after").equals("true"),
                                                    one("changes").isEmpty() ? -1 : Integer.parseInt(one("changes"))));
                                }
                            };
                        }

                        return null;
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    /** An annotation's strings, by the name they are given under. */
    private abstract static class Values extends AnnotationVisitor {
        private final Map<String, List<String>> values = new HashMap<>();

        Values() {
            super(Opcodes.ASM9);
        }

        final String one(String name) {
            return all(name).isEmpty() ? "" : all(name).get(0);
        }

        final List<String> all(String name) {
            return values.getOrDefault(name, List.of());
        }

        @Override
        public void visit(String name, Object value) {
            values.computeIfAbsent(name, key -> new ArrayList<>()).add(value.toString());
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            return new AnnotationVisitor(Opcodes.ASM9) {
                @Override
                public void visit(String ignored, Object value) {
                    Values.this.visit(name, value);
                }
            };
        }
    }

    private AnnotationVisitor instead(Bridge bridge) {
        return new AnnotationVisitor(Opcodes.ASM9) {
            private final List<String> members = new ArrayList<>();
            private String kind = Instead.Kind.CALL.name();
            private String descriptor = "";
            private boolean always;
            private String before = "";

            @Override
            public void visit(String name, Object value) {
                if (name.equals("descriptor")) {
                    descriptor = value.toString();
                } else if (name.equals("always")) {
                    always = Boolean.TRUE.equals(value);
                } else if (name.equals("before")) {
                    before = value.toString();
                }
            }

            @Override
            public void visitEnum(String name, String type, String value) {
                kind = value;
            }

            @Override
            public AnnotationVisitor visitArray(String name) {
                return new AnnotationVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(String ignored, Object value) {
                        members.add(value.toString());
                    }
                };
            }

            @Override
            public void visitEnd() {
                for (String member : members) {
                    if (!before.isEmpty()) {
                        dated.put(member + (descriptor.isEmpty() ? bridge.descriptor() : descriptor),
                                new Dated(Version.parse(before), bridge));
                        continue;
                    }

                    record(bridge, member, Instead.Kind.valueOf(kind), descriptor);

                    if (always) {
                        boolean isField = kind.equals(Instead.Kind.READ.name());
                        renamed.add(member + (isField ? ":" : "") + (!descriptor.isEmpty() ? descriptor
                                : isField ? bridge.result().getDescriptor() : bridge.descriptor()));
                    }
                }
            }
        };
    }

    private void record(Bridge bridge, String member, Instead.Kind kind, String told) {
        String declared = told.startsWith("(*")
                ? "(L" + member.substring(0, member.lastIndexOf('.')) + ";" + told.substring(2) : told;

        switch (kind) {
            case CALL -> {
                // A constructor answers the object; the call it stands for answers nothing.
                String descriptor = declared.isEmpty() ? bridge.descriptor() : declared;
                calls.put(member + descriptor, bridge);
                callsByName.computeIfAbsent(member, name -> new java.util.LinkedHashMap<>()).put(descriptor, bridge);
            }
            case SUPER -> {
                String descriptor = declared.isEmpty() ? bridge.descriptor() : declared;
                supers.put(member + descriptor, bridge);
                supersByName.computeIfAbsent(member, name -> new java.util.LinkedHashMap<>()).put(descriptor, bridge);
            }
            case READ -> reads.put(member.endsWith(".*") ? member
                    : member + ":" + (declared.isEmpty() ? bridge.result().getDescriptor() : declared), bridge);
            case WRITE -> {
                Type[] parameters = Type.getArgumentTypes(bridge.descriptor());
                writes.put(member + ":" + (declared.isEmpty() ? parameters[parameters.length - 1].getDescriptor()
                        : declared), bridge);
            }
        }
    }
}
