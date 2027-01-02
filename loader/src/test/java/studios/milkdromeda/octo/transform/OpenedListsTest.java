package studios.milkdromeda.octo.transform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;

/** A list the game closes, which a mod's mixin adds to. */
class OpenedListsTest {
    /** As the game's splashes are. */
    public static class Splashes {
        List<String> lines = List.of();
        List<String> others = List.of();

        public void apply(List<String> read) {
            lines = List.copyOf(read);
            others = List.copyOf(read);
        }

        public boolean add(String line) {
            return lines.add(line);
        }

        public boolean addOther(String line) {
            return others.add(line);
        }

        public int size() {
            return lines.size();
        }
    }

    private static Object woven() throws Exception {
        String name = Type.getInternalName(Splashes.class);
        ClassReader reader = new ClassReader(name);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(writer, 0);
        byte[] woven = OpenedLists.weave(name, writer.toByteArray());
        return new ClassLoader(OpenedListsTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(Splashes.class.getName(), woven, 0, woven.length);
            }
        }.define().getConstructor().newInstance();
    }

    @Test
    @DisplayName("A list field a mixin shadows can be added to, and the others are left as they are")
    void shadowedListIsOpen() throws Exception {
        OpenedLists.shadowed(Type.getInternalName(Splashes.class), "lines", "Ljava/util/List;");
        Object splashes = woven();
        splashes.getClass().getMethod("apply", List.class).invoke(splashes, List.of("one", "two"));
        splashes.getClass().getMethod("add", String.class).invoke(splashes, "a mod's");
        assertEquals(3, splashes.getClass().getMethod("size").invoke(splashes));
        assertThrows(ReflectiveOperationException.class,
                () -> splashes.getClass().getMethod("addOther", String.class).invoke(splashes, "a mod's"));
    }

    @Test
    @DisplayName("What can be added to already is handed on as it is")
    void openOnesAreKept() {
        List<String> open = new ArrayList<>(List.of("one"));
        assertSame(open, OpenedLists.open(open));
        assertEquals(List.of("one"), OpenedLists.open(List.of("one")));
        assertEquals(Map.of("a", 1), OpenedLists.open(Map.of("a", 1)));
        assertEquals(Set.of("a"), OpenedLists.open(Set.of("a")));
        assertSame(null, OpenedLists.open(null));
    }
}
