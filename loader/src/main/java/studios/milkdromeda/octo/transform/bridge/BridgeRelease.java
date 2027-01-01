package studios.milkdromeda.octo.transform.bridge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import studios.milkdromeda.octo.compat.mapping.MappingSet;
import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The release Octo bridges from, as the running game would spell it.
 *
 * <p>What Octo carries for old mods is written in that release's names and
 * against its shape. On a later game the names are taken on by a table worked
 * out from the two jars, and the shape is what is read here.
 */
public final class BridgeRelease {
    private final ZipFile jar;
    private final MappingSet since;
    private final MappingSet back;
    private final Remapper forward;
    private final Map<String, List<String>> parents = new ConcurrentHashMap<>();
    /** What opened the release's classes for mods, which its jar alone does not show. */
    private volatile Transformer opened;

    /**
     * @param jar   the release's client jar
     * @param since what it is that moved and was renamed since
     */
    public BridgeRelease(Path jar, MappingSet since) throws IOException {
        this.jar = new ZipFile(jar.toFile());
        this.since = since;
        this.back = since.invert();
        this.forward = since.remapper(this::parentsOf);
    }

    /** What moved and was renamed since the release. */
    public MappingSet since() {
        return since;
    }

    /**
     * The access rules in force, which open what the release had as much as
     * what the game has: a mod, or the loader API, calls it all the same.
     */
    public void openedBy(Transformer rules) {
        opened = rules;
    }

    /** What the release called a class the game has under this name. */
    public String nameThen(String nameNow) {
        return back.mapClass(nameNow);
    }

    /** What the game calls a class the release had under this name. */
    public String nameNow(String nameThen) {
        return since.mapClass(nameThen);
    }

    /** A class of the release, in the running game's names; {@code null} when it had none such. */
    public byte[] classBytes(String nameNow) {
        byte[] then = read(nameThen(nameNow));

        if (then == null) {
            return null;
        }

        byte[] now = renamed(then);
        Transformer rules = opened;
        TransformContext context = TransformContext.of(null, ignored -> true);
        return rules == null || !rules.handles(nameNow, context) ? now : rules.transform(nameNow, now, context);
    }

    /** A class written in the release's names, in the game's. */
    public byte[] renamed(byte[] bytes) {
        ClassWriter writer = new ClassWriter(0);
        new ClassReader(bytes).accept(new ClassRemapper(writer, forward), 0);
        return writer.toByteArray();
    }

    /** The release's names in a descriptor or a member written with the game's. */
    public Optional<String> then(String text) {
        if (since.classes().isEmpty()) {
            return Optional.empty();
        }

        String out = text;

        for (Map.Entry<String, String> moved : since.classes().entrySet()) {
            if (out.contains(moved.getValue())) {
                out = replaced(out, moved.getValue(), moved.getKey());
            }
        }

        return out.equals(text) ? Optional.empty() : Optional.of(out);
    }

    /**
     * Whole class names only: {@code VertexFormat} is the beginning of {@code
     * VertexFormatElement}. A nested class moves with the one it is in if that
     * release had it there; {@code VertexFormat$Mode} was gone by then.
     */
    private String replaced(String text, String from, String to) {
        StringBuilder out = new StringBuilder();
        int at = 0;

        for (int found = text.indexOf(from); found >= 0; found = text.indexOf(from, at)) {
            int end = found + from.length();
            boolean whole = end == text.length() || !Character.isJavaIdentifierPart(text.charAt(end));

            if (!whole && text.charAt(end) == '$') {
                int last = end;

                while (last < text.length() && Character.isJavaIdentifierPart(text.charAt(last))) {
                    last++;
                }

                whole = jar.getEntry(to + text.substring(end, last) + ".class") != null;
            }

            out.append(text, at, found).append(whole ? to : from);
            at = end;
        }

        return out.append(text, at, text.length()).toString();
    }

    private synchronized byte[] read(String internalName) {
        ZipEntry entry = jar.getEntry(internalName + ".class");

        if (entry == null) {
            return null;
        }

        try (InputStream in = jar.getInputStream(entry)) {
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private List<String> parentsOf(String internalName) {
        List<String> known = parents.get(internalName);

        if (known != null) {
            return known;
        }

        List<String> out = new ArrayList<>();
        byte[] bytes = read(internalName);

        if (bytes != null) {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature, String superName,
                        String[] interfaces) {
                    if (superName != null) {
                        out.add(superName);
                    }

                    if (interfaces != null) {
                        out.addAll(List.of(interfaces));
                    }
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }

        parents.put(internalName, out);
        return out;
    }
}
