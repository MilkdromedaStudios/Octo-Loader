package studios.milkdromeda.octo.world;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studios.milkdromeda.octo.common.WorldContent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("A world finds its things again after an update")
class WorldNamesTest {
    @TempDir
    Path world;

    @AfterEach
    void leave() {
        WorldNames.close();
    }

    private static String found(String missing, String... names) {
        NameMatcher.Match match = NameMatcher.find(missing, List.of(names), name -> false);
        return match == null ? null : match.name();
    }

    @Test
    @DisplayName("the same name spelled another way is the same thing")
    void spelling() {
        assertEquals("a:vertical_oak_plank", found("a:oak_planks_vertical", "a:vertical_oak_plank", "a:oak_plank"));
        assertEquals("a:cobblestone_wall", found("a:cobble_stone_wall", "a:cobblestone_wall", "a:stone_wall"));
        assertEquals("a:iron_ingot", found("a:irn_ingot", "a:iron_ingot", "a:gold_ingot"));
    }

    @Test
    @DisplayName("another thing that was there all along is not taken for it")
    void others() {
        assertNull(found("a:red_sail", "a:green_sail", "a:sail", "a:red_seat"));
        assertNull(found("a:polished_deepslate_brick_stairs", "a:polished_deepslate_tile_stairs"));
        assertNull(found("a:wrench", "b:wrench"));
        assertNull(found("a:pipe_2", "a:pipe_3"));
    }

    @Test
    @DisplayName("what vanished is paired with what appeared, each once")
    void pairs() {
        Set<String> were = Set.of("a:gear", "a:big_gear", "a:belt");
        Map<String, String> pairs = NameMatcher.pair(List.of("a:gear", "a:big_gear"),
                List.of("a:cog_gear", "a:large_big_gear", "a:belt"), name -> !were.contains(name));
        assertEquals(Map.of("a:gear", "a:cog_gear", "a:big_gear", "a:large_big_gear"), pairs);
    }

    @Test
    @DisplayName("a mod that changed its id keeps its things")
    void namespace() {
        Map<String, String> pairs = NameMatcher.pair(List.of("old:one", "old:two", "old:three"),
                List.of("fresh:one", "fresh:two", "fresh:four", "minecraft:one"), name -> name.startsWith("fresh"));
        assertEquals("fresh:one", pairs.get("old:one"));
        assertEquals("fresh:two", pairs.get("old:two"));
        assertNull(pairs.get("old:three"));
    }

    @Test
    @DisplayName("what an update renamed is found, this time and the next")
    void update() {
        WorldNames names = WorldNames.open(world, "26.4", Map.of("gears", "1"));
        names.settle("block", List.of("gears:cog", "gears:shaft", "minecraft:stone"));
        names.save();
        assertEquals("gears:cog", names.now("block", "gears:cog"));
        assertEquals("minecraft:stone", names.now("block", "stone"));
        WorldNames.close();

        for (int time = 0; time < 2; time++) {
            names = WorldNames.open(world, "26.4.1", Map.of("gears", "2"));
            assertEquals(time == 0, names.isChanged());
            names.settle("block", List.of("gears:small_cog", "gears:shaft", "minecraft:stone"));
            names.save();
            assertEquals("gears:small_cog", names.now("block", "gears:cog"));
            WorldNames.close();
        }

        assertTrue(Files.exists(world.resolve("octo/changes.txt")));
    }

    @Test
    @DisplayName("a mod that is taken out and put back has its things again")
    void back() {
        WorldNames names = WorldNames.open(world, "26.4", Map.of("gears", "1"));
        names.settle("item", List.of("gears:cog", "minecraft:stone"));
        names.save();
        WorldNames.close();
        names = WorldNames.open(world, "26.4", Map.of());
        names.settle("item", List.of("minecraft:stone"));
        names.save();
        assertNull(names.now("item", "gears:cog"));
        WorldNames.close();
        names = WorldNames.open(world, "26.4", Map.of("gears", "1"));
        names.settle("item", List.of("gears:cog", "minecraft:stone"));
        assertEquals("gears:cog", names.now("item", "gears:cog"));
    }

    @Test
    @DisplayName("a pair corrected by hand is kept to")
    void byHand() throws Exception {
        Files.createDirectories(world.resolve("octo"));
        Files.writeString(world.resolve("octo/renamed.json"),
                "{\"block\":{\"a:cog\":\"a:wheel\",\"a:cogs\":\"\"}}");
        WorldNames names = WorldNames.open(world, "26.4", Map.of());
        names.settle("block", List.of("a:wheel", "a:cog_"));
        assertEquals("a:wheel", names.now("block", "a:cog"));
        assertNull(names.now("block", "a:cogs"));
    }

    @Test
    @DisplayName("what was taken out on purpose is let go, and another Minecraft is noticed")
    void letGo() throws Exception {
        WorldContent.accept(world, List.of("gears"));
        WorldNames names = WorldNames.open(world, "26.4", Map.of());
        assertTrue(names.isLetGo("gears:cog"));
        assertFalse(names.isLetGo("other:cog"));
        assertNull(names.otherMinecraft());
        names.save();
        WorldNames.close();
        assertEquals("26.4", WorldNames.open(world, "26.4.1", Map.of()).otherMinecraft());
    }

    @Test
    @DisplayName("a broken list of names does not keep the world shut")
    void broken() throws Exception {
        Files.createDirectories(world.resolve("octo"));
        Files.writeString(world.resolve("octo/names.json"), "{ not json");
        WorldNames names = WorldNames.open(world, "26.4", Map.of());
        names.settle("block", List.of("a:cog"));
        assertEquals("a:cog", names.now("block", "a:cog"));
        assertFalse(names.folder().toString().isEmpty());
    }
}
