package studios.milkdromeda.octo.compat.mapping;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * The renames between two releases that no published table covers.
 *
 * <p>Every table Octo translates through ends at 1.21.11, the last release
 * Mojang obfuscated and so the last one anybody published mappings for. The
 * releases since ship their own names and nothing else, so what was renamed
 * between 1.21.11 and the game running now is in no file: the furnace's
 * {@code cookingProgress} became {@code cookingTimer}, and a mod translated
 * perfectly into 1.21.11's names still asks for a field that is not there.
 *
 * <p>The two jars say it, though. A class present in both, with a field gone
 * from one and a field of the same type and a related name new in the other,
 * renamed that field. This reads both, pairs what was removed with what was
 * added, class by class, and accepts a pair only when the names share a word —
 * {@code cooking}, {@code lit} — so that a member that was deleted is never
 * mistaken for an unrelated one that was added. What it cannot pair is left to
 * the bypass, as before.
 */
public final class VersionDiff {
    /** One class, as far as matching it against another release goes. */
    record Shape(String name, String superName, List<String> interfaces, List<Member> fields,
            List<Member> methods) {
    }

    record Member(String name, String descriptor, int access) {
        boolean isStatic() {
            return (access & Opcodes.ACC_STATIC) != 0;
        }

        boolean isMatchable() {
            return name.charAt(0) != '<' && !name.startsWith("lambda$")
                    && (access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) == 0;
        }
    }

    private static final Set<String> STOP_WORDS = Set.of("get", "set", "has", "can", "the", "and", "for", "with",
            "from", "into");

    private VersionDiff() {
    }

    /**
     * @param old     the older release's classes, in its own names
     * @param current the running game's classes
     * @return the renames, keyed by the older release's owner, name and
     *         descriptor
     */
    static MappingSet between(Map<String, Shape> old, Map<String, Shape> current, String name) {
        MappingSet.Builder builder = MappingSet.builder(name);

        for (Shape before : old.values()) {
            Shape after = current.get(before.name());

            if (after == null) {
                continue;
            }

            pair(before.fields(), after.fields(), (from, to) ->
                    builder.mapField(before.name(), from.name(), from.descriptor(), to.name()));
            pair(before.methods(), after.methods(), (from, to) ->
                    builder.mapMethod(before.name(), from.name(), from.descriptor(), to.name()));
        }

        return builder.build();
    }

    /**
     * Everything that changed name between two releases that both ship their
     * own names: the classes that moved to another package, and the members
     * renamed on any class, moved or not.
     *
     * <p>Year releases move classes as readily as they rename fields — 26.4
     * took {@code VertexFormat} and {@code RenderPipeline} back to the packages
     * they had before 26.3, and {@code CryptException} into one of its own.
     *
     * @return the renames, every one of them keyed in the older release's names
     */
    static MappingSet hop(Map<String, Shape> old, Map<String, Shape> current, String name) {
        Map<String, String> moves = moves(old, current);
        org.objectweb.asm.commons.Remapper moved = new org.objectweb.asm.commons.SimpleRemapper(moves);
        MappingSet.Builder builder = MappingSet.builder(name);
        moves.forEach(builder::mapClass);

        for (Shape before : old.values()) {
            Shape after = current.get(moves.getOrDefault(before.name(), before.name()));

            if (after == null) {
                continue;
            }

            // Compared as the newer release would spell them, so a method is
            // not taken for a new one because its argument's class moved.
            Map<Member, Member> originals = new java.util.IdentityHashMap<>();
            pair(respelled(before.fields(), moved, originals), after.fields(), (from, to) -> {
                Member was = originals.get(from);

                if (!sharesOnlyAPrefix(from.name(), to.name())) {
                    builder.mapField(before.name(), was.name(), was.descriptor(), to.name());
                }
            });
            pair(respelled(before.methods(), moved, originals), after.methods(), (from, to) -> {
                Member was = originals.get(from);

                if (!sharesOnlyAPrefix(from.name(), to.name())) {
                    builder.mapMethod(before.name(), was.name(), was.descriptor(), to.name());
                }
            });
        }

        return builder.build();
    }

    /** First words a whole family of unrelated members leads with, which say nothing about any two of them. */
    private static final Set<String> FAMILY_WORDS = Set.of("clientbound", "serverbound", "max", "min");

    /**
     * Whether all two names share is the family they belong to: {@code
     * CLIENTBOUND_COMMANDS} leaving the packet types and {@code
     * CLIENTBOUND_ADD_ENTITY_MOTION} arriving is no packet renamed.
     */
    private static boolean sharesOnlyAPrefix(String before, String after) {
        List<String> first = new ArrayList<>(words(before));
        List<String> second = new ArrayList<>(words(after));

        if (first.isEmpty() || !FAMILY_WORDS.contains(first.get(0))) {
            return false;
        }

        first.remove(0);
        return first.stream().noneMatch(second::contains);
    }

    private static List<Member> respelled(List<Member> members, org.objectweb.asm.commons.Remapper names,
            Map<Member, Member> originals) {
        List<Member> out = new ArrayList<>(members.size());

        for (Member member : members) {
            Member mapped = new Member(member.name(), member.descriptor().startsWith("(")
                    ? names.mapMethodDesc(member.descriptor()) : names.mapDesc(member.descriptor()), member.access());
            originals.put(mapped, member);
            out.add(mapped);
        }

        return out;
    }

    /** Classes that changed their name along with their place, which nothing short of knowing it pairs. */
    private static final Map<String, String> RENAMED = Map.of(
            "net/minecraft/commands/SharedSuggestionProvider",
            "net/minecraft/commands/suggestions/SuggestionContext");

    /**
     * The classes that moved: gone from where they were, and the one class of
     * the same simple name to have appeared. An inner class goes with its
     * outer one. One of a name on each side is required, and that the two
     * have something in common, so that a new class that merely shares a
     * removed one's name is not taken for it.
     */
    static Map<String, String> moves(Map<String, Shape> old, Map<String, Shape> current) {
        Map<String, List<String>> gone = new LinkedHashMap<>();
        Map<String, List<String>> added = new LinkedHashMap<>();
        old.keySet().stream().filter(name -> name.indexOf('$') < 0 && !current.containsKey(name)).sorted()
                .forEach(name -> gone.computeIfAbsent(simpleName(name), ignored -> new ArrayList<>()).add(name));
        current.keySet().stream().filter(name -> name.indexOf('$') < 0 && !old.containsKey(name)).sorted()
                .forEach(name -> added.computeIfAbsent(simpleName(name), ignored -> new ArrayList<>()).add(name));
        Map<String, String> out = new LinkedHashMap<>();

        gone.forEach((simple, from) -> {
            List<String> to = added.getOrDefault(simple, List.of());

            if (from.size() == 1 && to.size() == 1 && alike(old.get(from.get(0)), current.get(to.get(0)))) {
                out.put(from.get(0), to.get(0));
            }
        });

        RENAMED.forEach((from, to) -> {
            if (gone.getOrDefault(simpleName(from), List.of()).contains(from) && current.containsKey(to)) {
                out.put(from, to);
            }
        });

        for (String name : old.keySet()) {
            int dollar = name.indexOf('$');

            if (dollar > 0 && out.containsKey(name.substring(0, dollar))) {
                String moved = out.get(name.substring(0, dollar)) + name.substring(dollar);

                if (current.containsKey(moved)) {
                    out.put(name, moved);
                }
            }
        }

        return out;
    }

    /** Whether at least half of what the smaller of two classes declares, by name, the other declares too. */
    private static boolean alike(Shape before, Shape after) {
        Set<String> first = memberNames(before);
        Set<String> second = memberNames(after);
        int smaller = Math.min(first.size(), second.size());

        if (smaller == 0) {
            return true;
        }

        first.retainAll(second);
        return first.size() * 2 >= smaller;
    }

    private static Set<String> memberNames(Shape shape) {
        Set<String> out = new HashSet<>();

        for (List<Member> members : List.of(shape.fields(), shape.methods())) {
            for (Member member : members) {
                if (member.isMatchable()) {
                    out.add(member.name());
                }
            }
        }

        return out;
    }

    private static String simpleName(String internalName) {
        return internalName.substring(internalName.lastIndexOf('/') + 1);
    }

    private interface Renamed {
        void accept(Member from, Member to);
    }

    /**
     * Pairs the members only one side has, by type and staticness, in the
     * order they are declared, keeping each pair whose names are related.
     */
    private static void pair(List<Member> before, List<Member> after, Renamed renamed) {
        Set<String> namesAfter = new HashSet<>();
        Set<String> signaturesBefore = new HashSet<>();
        Set<String> signaturesAfter = new HashSet<>();
        after.forEach(member -> namesAfter.add(member.name()));
        after.forEach(member -> signaturesAfter.add(member.name() + member.descriptor()));
        before.forEach(member -> signaturesBefore.add(member.name() + member.descriptor()));

        Map<String, List<Member>> gone = new LinkedHashMap<>();
        Map<String, List<Member>> added = new LinkedHashMap<>();

        for (Member member : before) {
            if (member.isMatchable() && !signaturesAfter.contains(member.name() + member.descriptor())
                    && (!namesAfter.contains(member.name()) || isReturnReused(member, after))) {
                gone.computeIfAbsent(key(member), ignored -> new ArrayList<>()).add(member);
            }
        }

        // New by signature, not by name: 1.21's Registry already had a
        // getValue, for a ResourceKey, so getValue(Identifier) arriving beside
        // it is as new as anything.
        for (Member member : after) {
            if (member.isMatchable() && !signaturesBefore.contains(member.name() + member.descriptor())) {
                added.computeIfAbsent(key(member), ignored -> new ArrayList<>()).add(member);
            }
        }

        gone.forEach((key, from) -> {
            List<Member> to = added.get(key);

            // Equal numbers on both sides, and few of them: more than that is a
            // class rewritten rather than renamed, and pairing by position
            // would be guessing.
            if (to == null || to.size() != from.size() || from.size() > 4) {
                return;
            }

            for (int i = 0; i < from.size(); i++) {
                if (related(from.get(i).name(), to.get(i).name())) {
                    renamed.accept(from.get(i), to.get(i));
                }
            }
        });
    }

    /**
     * Whether a method's name went on to something else with the same
     * arguments: {@code Registry.get(Identifier)} answered the value until
     * 1.21.2, answers an {@code Optional} of a holder since, and the value is
     * {@code getValue(Identifier)}. A mod calling the old {@code get} wants the
     * value, so the old method is gone and paired like any renamed one. A name
     * kept with other arguments is an overload, not this, and is left alone.
     */
    private static boolean isReturnReused(Member member, List<Member> after) {
        if (!member.descriptor().startsWith("(")) {
            return false;
        }

        String arguments = member.descriptor().substring(0, member.descriptor().indexOf(')') + 1);

        for (Member candidate : after) {
            if (candidate.isMatchable() && candidate.name().equals(member.name())
                    && candidate.isStatic() == member.isStatic()
                    && candidate.descriptor().startsWith(arguments)
                    && !candidate.descriptor().equals(member.descriptor())) {
                return true;
            }
        }

        return false;
    }

    private static String key(Member member) {
        return (member.isStatic() ? "static " : "") + member.descriptor();
    }

    /**
     * Whether two names are the same thing renamed: one contains the other
     * ({@code CODEC} and {@code MAP_CODEC}), or they lead with the same word
     * ({@code cookingProgress} and {@code cookingTimer}). Sharing some other
     * word is not enough: {@code LONG_JUMPING_DIMENSIONS} going and
     * {@code BABY_DIMENSIONS} arriving is a field removed and an unrelated one
     * added.
     */
    static boolean related(String before, String after) {
        String a = before.toLowerCase(Locale.ROOT).replace("_", "");
        String b = after.toLowerCase(Locale.ROOT).replace("_", "");

        if (a.length() >= 3 && b.length() >= 3 && (a.contains(b) || b.contains(a))) {
            return true;
        }

        List<String> first = new ArrayList<>(words(before));
        List<String> second = new ArrayList<>(words(after));
        return !first.isEmpty() && !second.isEmpty() && first.get(0).equals(second.get(0));
    }

    private static Set<String> words(String name) {
        Set<String> out = new LinkedHashSet<>();

        for (String word : name.split("(?<=[a-z0-9])(?=[A-Z])|_|\\$")) {
            String lower = word.toLowerCase(Locale.ROOT);

            if (lower.length() >= 3 && !STOP_WORDS.contains(lower)) {
                out.add(lower);
            }
        }

        return out;
    }

    // ----------------------------------------------------------------- reading

    /** The game's own classes from jars that already carry their real names. */
    static Map<String, Shape> readNamed(List<Path> jars) throws IOException {
        Map<String, Shape> out = new HashMap<>();

        for (Path jar : jars) {
            read(jar, Function.identity(), (owner, name, descriptor) -> name, descriptor -> descriptor, out);
        }

        return out;
    }

    /** An obfuscated release's classes, named through that release's Mojang table. */
    static Map<String, Shape> readObfuscated(Path jar, NameTable names) throws IOException {
        Map<String, Shape> out = new HashMap<>();
        read(jar, obf -> names.classes.get(obf), (owner, name, descriptor) -> {
            String named = descriptor.startsWith("(")
                    ? names.methods.get(NameTable.methodKey(owner, name, descriptor))
                    : names.fields.get(NameTable.fieldKey(owner, name));
            return named != null ? named : name;
        }, names::mapDescriptor, out);
        return out;
    }

    /**
     * An obfuscated release's classes in the names a mod from it is
     * translated into: today's where intermediary links them, its own where
     * not. Renames found this way are keyed the way the translated mod
     * already names things, so {@code Registry.get(Identifier)} is looked
     * up as that, not as 1.21.1's {@code get(ResourceLocation)}.
     */
    static Map<String, Shape> readThrough(Path jar, org.objectweb.asm.commons.Remapper names) throws IOException {
        Map<String, Shape> out = new HashMap<>();
        read(jar, names::map, (owner, name, descriptor) -> descriptor.startsWith("(")
                ? names.mapMethodName(owner, name, descriptor) : names.mapFieldName(owner, name, descriptor),
                descriptor -> descriptor.startsWith("(") ? names.mapMethodDesc(descriptor) : names.mapDesc(descriptor),
                out);
        return out;
    }

    private interface MemberNames {
        String name(String owner, String name, String descriptor);
    }

    private static void read(Path jar, Function<String, String> className, MemberNames memberName,
            Function<String, String> descriptor, Map<String, Shape> into) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String path = entry.getName();

                if (!path.endsWith(".class") || path.startsWith("META-INF/")) {
                    continue;
                }

                try (InputStream in = zip.getInputStream(entry)) {
                    Shape shape = shape(in.readAllBytes(), className, memberName, descriptor);

                    if (shape != null && isGame(shape.name())) {
                        into.putIfAbsent(shape.name(), shape);
                    }
                } catch (RuntimeException e) {
                    // One class that will not read is one class not compared.
                }
            }
        }
    }

    private static boolean isGame(String name) {
        return name.startsWith("net/minecraft/") || name.startsWith("com/mojang/");
    }

    private static Shape shape(byte[] bytes, Function<String, String> className, MemberNames memberName,
            Function<String, String> descriptor) {
        String[] header = new String[2];
        List<String> interfaces = new ArrayList<>();
        List<Member> fields = new ArrayList<>();
        List<Member> methods = new ArrayList<>();

        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            private String owner;

            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                    String[] declared) {
                owner = name;
                header[0] = className.apply(name);
                header[1] = superName == null ? null : named(superName);

                if (declared != null) {
                    for (String iface : declared) {
                        interfaces.add(named(iface));
                    }
                }
            }

            private String named(String name) {
                String mapped = className.apply(name);
                return mapped != null ? mapped : name;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String fieldDescriptor, String signature,
                    Object value) {
                fields.add(new Member(memberName.name(owner, name, fieldDescriptor),
                        descriptor.apply(fieldDescriptor), access));
                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String methodDescriptor, String signature,
                    String[] exceptions) {
                methods.add(new Member(memberName.name(owner, name, methodDescriptor),
                        descriptor.apply(methodDescriptor), access));
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        return header[0] == null ? null : new Shape(header[0], header[1], List.copyOf(interfaces), fields, methods);
    }

    /**
     * The running game's class hierarchy, superclass then interfaces, for
     * finding a renamed member that a mod reaches through a subclass.
     */
    public static Map<String, List<String>> hierarchy(List<Path> jars) {
        Map<String, List<String>> out = new HashMap<>();

        try {
            readNamed(jars).forEach((name, shape) -> {
                List<String> parents = new ArrayList<>();

                if (shape.superName() != null) {
                    parents.add(shape.superName());
                }

                parents.addAll(shape.interfaces());
                out.put(name, parents);
            });
        } catch (IOException e) {
            // Without it, renames are found on the owner a mod names and no higher.
        }

        return out;
    }
}
