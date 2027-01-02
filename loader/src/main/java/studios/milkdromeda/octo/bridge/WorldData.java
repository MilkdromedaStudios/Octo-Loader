package studios.milkdromeda.octo.bridge;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * Loads the registries a world is made from with older mods' entries in them,
 * and leaves out what this game will not take rather than the world.
 *
 * <p>Each entry is rewritten for this game ({@link WorldDataMigration}). One
 * it still cannot read, or that names something that is not there, would have
 * the game refuse the whole load. The load is then made again without that
 * entry, and without the mention of it in others: a biome keeps the features
 * it has left. If that does not settle it, mods' world data is left out
 * altogether, which is where every world was before.
 */
public final class WorldData {
    private static final OctoLog LOG = OctoLog.of(WorldData.class);
    /** Enough for a feature, what places it, and the biome that had it, several times over. */
    private static final int ATTEMPTS = 12;
    private static final Pattern UNBOUND = Pattern.compile("^Unbound (?:values|tags) in registry .*?: \\[(.*)]$",
            Pattern.DOTALL);

    /** What was handed to the game, by its file's id. */
    private static final Map<String, String> SERVED = new ConcurrentHashMap<>();
    /** Files left out, and ids taken out of the others. */
    private static final Set<String> DROPPED = ConcurrentHashMap.newKeySet();
    private static final Set<String> GONE = ConcurrentHashMap.newKeySet();

    private static volatile boolean reads;
    private static volatile boolean hidden;
    private static volatile boolean again;

    private WorldData() {
    }

    /** Called by the launcher on a game whose world data older mods' can be rewritten for. */
    public static void read() {
        reads = true;
    }

    /** Whether translated mods' world data is rewritten and handed to the game at all. */
    static boolean isRead() {
        return reads && !hidden;
    }

    /**
     * An entry as the game is given it, or {@code null} when it is left out.
     *
     * @param file      the file's id, in the directory the game has it in
     * @param directory that directory
     */
    static JsonElement entry(String file, String directory, JsonElement json) {
        if (!isRead() || DROPPED.contains(file)) {
            return null;
        }

        int namespace = file.indexOf(':');
        String id = file.substring(0, namespace + 1) + file.substring(namespace + 1 + directory.length() + 1)
                .replaceFirst("\\.json$", "");
        JsonElement entry = WorldDataMigration.migrate(directory, id, json);

        for (String gone : GONE) {
            entry = entry == null ? null : WorldDataMigration.without(entry, gone);
        }

        if (entry != null) {
            SERVED.put(file, entry.toString());
        }

        return entry;
    }

    /**
     * {@code RegistryDataLoader.load}, which is {@code octo$load} now, made
     * again for as long as there is something of a mod's to leave out.
     */
    public static Object load(Class<?> owner, Object factory, Object context, Object registries, Object executor) {
        Object[] arguments = { factory, context, registries, executor };

        for (Method method : owner.getDeclaredMethods()) {
            if (method.getName().equals("octo$load")) {
                method.setAccessible(true);
                return attempt(method, arguments, 1);
            }
        }

        throw new IllegalStateException(owner.getName() + " has no octo$load");
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<Object> attempt(Method load, Object[] arguments, int count) {
        CompletableFuture<Object> made;

        try {
            again = false;
            made = (CompletableFuture<Object>) load.invoke(null, arguments);
        } catch (InvocationTargetException e) {
            return CompletableFuture.failedFuture(e.getCause());
        } catch (ReflectiveOperationException e) {
            return CompletableFuture.failedFuture(e);
        }

        return made.handle((result, error) -> {
            if (error == null || !again) {
                return error == null ? CompletableFuture.completedFuture(result)
                        : CompletableFuture.<Object>failedFuture(error);
            }

            if (count >= ATTEMPTS) {
                hide();
            }

            return attempt(load, arguments, count + 1);
        }).thenCompose(Function.identity());
    }

    private static void hide() {
        hidden = true;
        LOG.warn("older mods' world generation could not be made to fit this Minecraft; all of it is left out");
    }

    /**
     * Called with what went wrong in a load, before the game reports it.
     *
     * @return whether something was left out for it, so that the load is made again
     */
    public static boolean failed(Map<?, ?> errors) {
        if (!isRead() || SERVED.isEmpty()) {
            return false;
        }

        try {
            again = leaveOut(errors);

            if (!again) {
                // Nothing that can be pinned on one entry, with mods' in the load.
                errors.forEach((key, error) -> LOG.warn("{}: {}", key, error instanceof Throwable thrown
                        ? Failures.describe(thrown) : error));
                hide();
                again = true;
            }
        } catch (RuntimeException e) {
            LOG.warn("could not tell what to leave out of the world's data: {}", Failures.describe(e));
            OctoLog.detail(e);
            hide();
            again = true;
        }

        return again;
    }

    private static boolean leaveOut(Map<?, ?> errors) {
        Map<String, String> gone = new LinkedHashMap<>();
        Set<String> files = new TreeSet<>();

        for (Map.Entry<?, ?> one : errors.entrySet()) {
            String message = one.getValue() instanceof Throwable error ? String.valueOf(error.getMessage()) : "";
            String registry = path(call(one.getKey(), "registry"));
            String id = String.valueOf(call(one.getKey(), "identifier"));
            Matcher unbound = UNBOUND.matcher(message);

            if (unbound.find()) {
                for (String name : unbound.group(1).split(",\\s*")) {
                    gone.put(message.startsWith("Unbound tags") ? "#" + name : name, path(id));
                }

                continue;
            }

            String file = id.substring(0, id.indexOf(':') + 1) + registry + "/" + id.substring(id.indexOf(':') + 1)
                    + ".json";

            if (SERVED.containsKey(file) && DROPPED.add(file)) {
                files.add(file);
                LOG.warn("{} is left out of the world: {}", file, message);
            }
        }

        boolean found = !files.isEmpty();

        for (Map.Entry<String, String> missing : gone.entrySet()) {
            List<String> naming = new ArrayList<>();

            for (Map.Entry<String, String> served : SERVED.entrySet()) {
                if (!DROPPED.contains(served.getKey()) && served.getValue().contains('"' + missing.getKey() + '"')) {
                    naming.add(served.getKey());

                    if (WorldDataMigration.without(JsonParser.parseString(served.getValue()), missing.getKey()) == null) {
                        DROPPED.add(served.getKey());
                    }
                }
            }

            if (!naming.isEmpty() && GONE.add(missing.getKey())) {
                found = true;
                LOG.warn("{} is not in {}; taken out of {}", missing.getKey(), missing.getValue(), naming);
            }
        }

        return found;
    }

    private static String path(Object id) {
        String text = String.valueOf(id);
        return text.substring(text.indexOf(':') + 1);
    }

    private static Object call(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
