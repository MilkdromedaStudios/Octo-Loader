package studios.milkdromeda.octo.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import studios.milkdromeda.octo.common.WorldContent;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * What the things in a world were called when it was last played, and what
 * they are called now.
 *
 * <p>A world names every block, item and mob in it. After an update of the
 * game or a mod some of those names are gone, and all the game does is leave
 * out what had them. So each world keeps, in a folder of its own, the names
 * there were: what has gone since is paired with what has come since
 * ({@link NameMatcher}), once, when the world is first opened after the
 * change, and the same way ever after. The pairs are in
 * {@code octo/renamed.json}, where they can be corrected by hand; a name
 * paired with nothing at all is taken out.
 */
public final class WorldNames {
    private static final OctoLog LOG = OctoLog.of(WorldNames.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile WorldNames current;

    private final Path world;
    private final Path folder;
    private final String minecraft;
    private final Map<String, String> mods;
    private final String minecraftBefore;
    private final Map<String, String> modsBefore;
    private final boolean first;
    /** The names there were, by registry; with those of things that are gone for good. */
    private final Map<String, Set<String>> before = new HashMap<>();
    private final Map<String, Set<String>> now = new ConcurrentHashMap<>();
    private final Map<String, Map<String, String>> renamed = new ConcurrentHashMap<>();
    private final Map<String, Optional<String>> answers = new ConcurrentHashMap<>();
    private final Set<String> told = ConcurrentHashMap.newKeySet();
    private final Set<String> letGo;

    private WorldNames(Path world, String minecraft, Map<String, String> mods) {
        this.world = world.toAbsolutePath().normalize();
        this.folder = this.world.resolve("octo");
        this.minecraft = minecraft;
        this.mods = new TreeMap<>(mods);
        this.letGo = WorldContent.accepted(this.world);
        JsonObject known = read(folder.resolve("names.json"));
        this.first = known.size() == 0;
        this.minecraftBefore = known.has("minecraft") ? known.get("minecraft").getAsString() : null;
        this.modsBefore = new TreeMap<>();

        if (known.get("mods") instanceof JsonObject were) {
            were.entrySet().forEach(mod -> modsBefore.put(mod.getKey(), mod.getValue().getAsString()));
        }

        if (known.get("names") instanceof JsonObject names) {
            names.entrySet().forEach(registry -> {
                Set<String> all = before.computeIfAbsent(registry.getKey(), key -> new HashSet<>());
                registry.getValue().getAsJsonArray().forEach(name -> all.add(name.getAsString()));
            });
        }

        read(folder.resolve("renamed.json")).entrySet().forEach(registry -> {
            if (registry.getValue() instanceof JsonObject pairs) {
                Map<String, String> all = pairs(registry.getKey());
                pairs.entrySet().forEach(pair -> all.put(pair.getKey(), pair.getValue().getAsString()));
            }
        });
    }

    /** The world that is open here, or {@code null}. */
    public static WorldNames current() {
        return current;
    }

    /**
     * Called before a world's files are read.
     *
     * @param mods each mod's version, by its id
     */
    public static synchronized WorldNames open(Path world, String minecraft, Map<String, String> mods) {
        WorldNames open = current;

        if (open != null && open.world.equals(world.toAbsolutePath().normalize())) {
            return open;
        }

        open = new WorldNames(world, minecraft, mods);
        current = open;
        return open;
    }

    /** Called once a world has been left. */
    public static synchronized void close() {
        current = null;
    }

    public Path folder() {
        return folder;
    }

    /** Whether the game or any mod is another than when this world was last opened. */
    public boolean isChanged() {
        return !minecraft.equals(minecraftBefore) || !mods.equals(modsBefore);
    }

    /** The Minecraft this world was last opened with when it was another, or {@code null}. */
    public String otherMinecraft() {
        return minecraft.equals(minecraftBefore) ? null : minecraftBefore;
    }

    /** Whether what this is named after was taken out of the world on purpose, and is not to be kept. */
    public boolean isLetGo(String name) {
        return letGo.contains(NameMatcher.namespace(name));
    }

    /**
     * Tells what there is now in a registry, and pairs what has gone from it
     * with what has come.
     */
    public void settle(String registry, Collection<String> names) {
        Set<String> there = Set.copyOf(names);
        now.put(registry, there);
        Set<String> were = before.getOrDefault(registry, Set.of());
        Map<String, String> pairs = pairs(registry);
        Set<String> gone = new TreeSet<>();

        for (String name : were) {
            if (!there.contains(name) && !pairs.containsKey(name)) {
                gone.add(name);
            }
        }

        if (!gone.isEmpty()) {
            NameMatcher.pair(gone, there, name -> !were.contains(name)).forEach((from, to) -> {
                pairs.put(from, to);
                tell(registry + " " + from + " is " + to + " now");
            });
        }

        answers.clear();
    }

    /** Writes down the names there are, for the next time the game or a mod changes. */
    public void save() {
        JsonObject out = new JsonObject();
        out.addProperty("about", "What everything in this world was called when it was last opened. Octo Loader"
                + " uses it to find things again when a mod or Minecraft renames them.");
        out.addProperty("minecraft", minecraft);
        out.add("mods", GSON.toJsonTree(mods));
        Map<String, Set<String>> all = new TreeMap<>();
        before.forEach((registry, names) -> all.computeIfAbsent(registry, key -> new TreeSet<>()).addAll(names));
        now.forEach((registry, names) -> all.computeIfAbsent(registry, key -> new TreeSet<>()).addAll(names));
        out.add("names", GSON.toJsonTree(all));
        write(folder.resolve("names.json"), out);
        Map<String, Map<String, String>> pairs = new TreeMap<>();
        renamed.forEach((registry, names) -> {
            if (!names.isEmpty()) {
                pairs.put(registry, new TreeMap<>(names));
            }
        });

        if (!pairs.isEmpty()) {
            write(folder.resolve("renamed.json"), GSON.toJsonTree(pairs));
        }
    }

    /**
     * What something in this world is called now.
     *
     * @return the name there is for it, or {@code null} when there is none
     */
    public String now(String registry, String name) {
        Set<String> names = now.get(registry);

        if (names == null) {
            return null;
        }

        String full = name.indexOf(':') < 0 ? "minecraft:" + name : name;

        if (names.contains(full)) {
            return full;
        }

        return answers.computeIfAbsent(registry + " " + full, key -> {
            String paired = pairs(registry).get(full);

            if (paired == null) {
                Set<String> were = before.getOrDefault(registry, Set.of());
                // One this world was never known to have: from before Octo kept
                // its names, or from a structure or a world of another's.
                NameMatcher.Match match = NameMatcher.find(full, names,
                        fresh -> !first && !were.contains(fresh) && !were.contains(full));
                paired = match == null ? null : match.name();

                if (paired != null) {
                    tell(registry + " " + full + " is taken to be " + paired);
                }
            }

            return Optional.ofNullable(paired != null && names.contains(paired) ? paired : null);
        }).orElse(null);
    }

    /** Whether what there is now has been told yet. */
    public boolean isSettled() {
        return !now.isEmpty();
    }

    /** Whether something is still called what this world calls it. */
    public boolean has(String registry, String name) {
        Set<String> names = now.get(registry);
        return names == null || names.contains(name.indexOf(':') < 0 ? "minecraft:" + name : name);
    }

    /** What was renamed in a registry, old names to new. */
    public Map<String, String> renamed(String registry) {
        return Map.copyOf(pairs(registry));
    }

    private Map<String, String> pairs(String registry) {
        return renamed.computeIfAbsent(registry, key -> new ConcurrentHashMap<>());
    }

    /** Says, once, what was done to the world: in the log, and in {@code octo/changes.txt}. */
    public void tell(String what) {
        if (!told.add(what)) {
            return;
        }

        LOG.info("{}", what);

        synchronized (told) {
            try {
                Files.createDirectories(folder);
                Files.writeString(folder.resolve("changes.txt"), java.time.LocalDate.now() + " [" + minecraft + "] "
                        + what + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (IOException e) {
                LOG.debug("changes.txt: {}", e.toString());
            }
        }
    }

    private static JsonObject read(Path file) {
        if (!Files.isRegularFile(file)) {
            return new JsonObject();
        }

        try {
            return JsonParser.parseString(Files.readString(file)) instanceof JsonObject object ? object
                    : new JsonObject();
        } catch (IOException | RuntimeException e) {
            LOG.warn("{} cannot be read and is not used: {}", file, Failures.describe(e));
            return new JsonObject();
        }
    }

    private static void write(Path file, JsonElement json) {
        try {
            Files.createDirectories(file.getParent());
            Path unfinished = file.resolveSibling(file.getFileName() + ".part");
            Files.writeString(unfinished, GSON.toJson(json));
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("{} could not be written: {}", file, e.toString());
        }
    }
}
