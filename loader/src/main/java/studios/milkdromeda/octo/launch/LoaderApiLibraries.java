package studios.milkdromeda.octo.launch;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import studios.milkdromeda.octo.compat.mapping.MappingProvider;
import studios.milkdromeda.octo.mod.ModFormat;
import studios.milkdromeda.octo.mod.version.Version;
import studios.milkdromeda.octo.runtime.LoadedMod;
import studios.milkdromeda.octo.util.OctoLog;

/**
 * Fetches the game-side API of NeoForge and Forge, for the mods that link
 * against it.
 *
 * <p>Fabric mods depend on Fabric API, which is a mod like any other and sits in
 * the mods folder. NeoForge and Forge mods depend on the equivalent half of
 * their loader — {@code NeoForge.EVENT_BUS}, {@code ModConfigSpec}, the
 * capability types, every game event — and that half ships inside the loader,
 * not as a mod. Octo implements the loader half itself; this fetches the other
 * half, the real {@code universal} jar for the running game version from the
 * project's own Maven repository, and puts it on the class path behind Octo's
 * own classes. A mod constructing against it then gets the real types, with the
 * real hierarchy and the real config spec, instead of stand-ins.
 *
 * <p>Those jars are written for a game their installer has patched, and this
 * one has not been, so the calls they make into patched-in game methods are
 * covered by the same bypass translated mods get. What they need from the
 * patches mostly fires events; what nothing fires, nothing waits on.
 *
 * <p>Downloaded once per version and kept in {@code .octo/cache/libraries}.
 * {@code -Docto.offline=true} uses only what is cached, and
 * {@code -Docto.noApiLibraries=true} turns this off.
 */
public final class LoaderApiLibraries {
    private static final OctoLog LOG = OctoLog.of(LoaderApiLibraries.class);

    private static final String NEOFORGE = "https://maven.neoforged.net/releases/net/neoforged/neoforge/";
    private static final String FORGE = "https://maven.minecraftforge.net/net/minecraftforge/forge/";

    /** Packages those jars put their game-side API in; the game-gap bypass covers them. */
    public static final List<String> PACKAGES = List.of(
            "net/neoforged/neoforge/",
            "net/minecraftforge/common/", "net/minecraftforge/event/", "net/minecraftforge/client/",
            "net/minecraftforge/registries/", "net/minecraftforge/network/", "net/minecraftforge/items/",
            "net/minecraftforge/fluids/", "net/minecraftforge/energy/", "net/minecraftforge/server/",
            "net/minecraftforge/data/", "net/minecraftforge/entity/", "net/minecraftforge/resource/",
            "net/minecraftforge/internal/", "net/minecraftforge/versions/", "net/minecraftforge/gametest/");

    private LoaderApiLibraries() {
    }

    /**
     * The Minecraft release whose loader API these mods are given.
     *
     * <p>The running one's, unless the game is past the release Octo bridges
     * from and every mod of these loaders is older than it: theirs is then
     * that release's API, taken to this game the way the mods are. NeoForge
     * for 26.4 dropped the events a mod registers its menus, renderers, HUD
     * layers and particles with, {@code FluidType} and some forty classes
     * more, for registries of the game's; its 26.3 has them all. One mod
     * written for the running game's API decides for all of them, since there
     * can only be one.
     */
    public static String releaseFor(LaunchContext context, List<LoadedMod> mods) {
        String running = context.minecraftVersion();

        if (!MappingProvider.isPastBridge(running)) {
            return running;
        }

        for (LoadedMod mod : mods) {
            if ((mod.format() == ModFormat.NEOFORGE || mod.format() == ModFormat.FORGE)
                    && !mod.isFromAnotherVersion()) {
                return running;
            }
        }

        return MappingProvider.BRIDGE;
    }

    /** The API jars the mods in this launch need, fetched or found in the cache. */
    public static List<Path> resolve(LaunchContext context, List<LoadedMod> mods) {
        List<Path> out = new ArrayList<>();

        if (Boolean.getBoolean("octo.noApiLibraries") || context.minecraftVersion().isBlank()) {
            return out;
        }

        Path cache = context.octoDir().resolve("cache").resolve("libraries");
        boolean offline = Boolean.getBoolean("octo.offline");
        String release = releaseFor(context, mods);

        if (mods.stream().anyMatch(mod -> mod.format() == ModFormat.NEOFORGE)) {
            neoForge(Version.parse(release), cache, offline).ifPresent(out::add);
        }

        if (mods.stream().anyMatch(mod -> mod.format() == ModFormat.FORGE)) {
            forge(release, cache, offline).ifPresent(out::add);
        }

        return out;
    }

    /**
     * The API a mod from an older release was built against.
     *
     * @param release the Minecraft release the mod is for
     */
    public static Optional<Path> builtAgainst(LaunchContext context, ModFormat format, String release) {
        if (Boolean.getBoolean("octo.noApiLibraries") || Boolean.getBoolean("octo.noOldApi")) {
            return Optional.empty();
        }

        Path cache = context.octoDir().resolve("cache").resolve("libraries");
        boolean offline = Boolean.getBoolean("octo.offline");
        Version version = Version.parse(release);

        // NeoForge's first releases, for 1.20.1, were Forge's under its own name.
        return format == ModFormat.NEOFORGE && !(version.part(0) == 1 && version.part(1) <= 20 && version.part(2) <= 1)
                ? neoForge(version, cache, offline) : forge(release, cache, offline);
    }

    /** NeoForge numbers itself 26.3.0.x for 26.3, and 21.1.x for 1.21.1. */
    private static Optional<Path> neoForge(Version minecraft, Path cache, boolean offline) {
        String prefix = minecraft.part(0) >= 26
                ? minecraft.part(0) + "." + minecraft.part(1) + "." + minecraft.part(2) + "."
                : minecraft.part(1) + "." + minecraft.part(2) + ".";
        return fetchLatest("neoforge", NEOFORGE, prefix, version -> NEOFORGE + version + "/neoforge-" + version
                + "-universal.jar", cache, offline);
    }

    /** Forge numbers itself 26.3-66.x. */
    private static Optional<Path> forge(String minecraft, Path cache, boolean offline) {
        String prefix = minecraft.replaceAll("[-+ ].*$", "") + "-";
        return fetchLatest("forge", FORGE, prefix, version -> FORGE + version + "/forge-" + version
                + "-universal.jar", cache, offline);
    }

    private static Optional<Path> fetchLatest(String name, String repository, String prefix,
            java.util.function.Function<String, String> jarUrl, Path cache, boolean offline) {
        Optional<Path> cached = newestCached(name, prefix, cache);

        if (offline || cached.isPresent() && checkedRecently(cache, name, prefix)) {
            return cached;
        }

        Optional<String> latest = latestVersion(repository, prefix);
        markChecked(cache, name, prefix);

        if (latest.isEmpty()) {
            if (cached.isEmpty()) {
                LOG.info("no {} release for this Minecraft was found; its mods get stand-ins for its API", name);
            }

            return cached;
        }

        Path target = cache.resolve(name + "-" + latest.get() + "-universal.jar");

        if (Files.isRegularFile(target)) {
            return Optional.of(target);
        }

        try {
            Files.createDirectories(cache);
            Path temporary = target.resolveSibling(target.getFileName() + ".part");
            HttpResponse<Path> response = client().send(request(jarUrl.apply(latest.get())),
                    HttpResponse.BodyHandlers.ofFile(temporary));

            if (response.statusCode() != 200) {
                Files.deleteIfExists(temporary);
                return cached;
            }

            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            LOG.info("downloaded the {} {} API for its mods", name, latest.get());
            return Optional.of(target);
        } catch (IOException e) {
            LOG.warn("could not download the {} API: {}", name, e.toString());
            return cached;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return cached;
        }
    }

    private static Optional<String> latestVersion(String repository, String prefix) {
        try {
            HttpResponse<String> response = client().send(request(repository + "maven-metadata.xml"),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            if (response.statusCode() != 200) {
                return Optional.empty();
            }

            Matcher matcher = Pattern.compile("<version>([^<]+)</version>").matcher(response.body());
            List<String> versions = new ArrayList<>();

            while (matcher.find()) {
                versions.add(matcher.group(1));
            }

            Optional<String> best = pick(versions, prefix);
            best.filter(LoaderApiLibraries::isPreRelease).ifPresent(version -> LOG.warn(
                    "{} has no stable release for this Minecraft yet; using its pre-release {}", repository, version));
            return best;
        } catch (IOException e) {
            LOG.debug("could not read {}: {}", repository, e.toString());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** How long a cached API is used before the loader's site is asked whether there is a newer one. */
    private static final Duration RECHECK = Duration.ofHours(24);

    /**
     * Whether the loader's site was asked for its newest release within the
     * last day. Asking on every launch made a slow network a slow start, two
     * minutes at worst for each of the two loaders, with the jar already here.
     */
    private static boolean checkedRecently(Path cache, String name, String prefix) {
        try {
            Path stamp = cache.resolve(name + "-" + prefix + "checked");
            return Files.isRegularFile(stamp) && Files.getLastModifiedTime(stamp).toInstant()
                    .isAfter(java.time.Instant.now().minus(RECHECK));
        } catch (IOException e) {
            return false;
        }
    }

    private static void markChecked(Path cache, String name, String prefix) {
        try {
            Files.createDirectories(cache);
            Path stamp = cache.resolve(name + "-" + prefix + "checked");
            Files.writeString(stamp, java.time.Instant.now().toString());
        } catch (IOException e) {
            LOG.debug("could not note when {} was last checked: {}", name, e.toString());
        }
    }

    private static Optional<Path> newestCached(String name, String prefix, Path cache) {
        if (!Files.isDirectory(cache)) {
            return Optional.empty();
        }

        try (Stream<Path> files = Files.list(cache)) {
            List<String> versions = files.map(file -> file.getFileName().toString())
                    .filter(file -> file.startsWith(name + "-" + prefix) && file.endsWith("-universal.jar"))
                    .map(file -> file.substring(name.length() + 1, file.length() - "-universal.jar".length()))
                    .toList();
            return pick(versions, prefix).map(version -> cache.resolve(name + "-" + version + "-universal.jar"));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * The newest of the versions for this Minecraft, a stable one wherever
     * there is one: NeoForge publishes dozens of {@code -beta} builds for each
     * release before its first stable one, and a pre-release is only taken
     * when nothing stable exists yet.
     */
    static Optional<String> pick(List<String> versions, String prefix) {
        java.util.Comparator<String> newest = java.util.Comparator.comparing(Version::parse);
        List<String> matching = versions.stream().filter(version -> version.startsWith(prefix)).toList();
        Optional<String> stable = matching.stream().filter(version -> !isPreRelease(version)).max(newest);
        return stable.isPresent() ? stable : matching.stream().max(newest);
    }

    /** {@code 26.3.0.75-beta}, {@code 21.0.0-alpha.1+snapshot-3}, an {@code -rc} or a {@code -pre}. */
    static boolean isPreRelease(String version) {
        String lower = version.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("-alpha") || lower.contains("-beta") || lower.contains("-rc")
                || lower.contains("-pre") || lower.contains("snapshot");
    }

    private static HttpRequest request(String url) {
        // The metadata is a few kilobytes; the jar is megabytes and gets longer.
        Duration timeout = url.endsWith(".xml") ? Duration.ofSeconds(20) : Duration.ofMinutes(2);
        return HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                .header("User-Agent", "Octo-Loader").GET().build();
    }

    private static volatile HttpClient http;

    private static HttpClient client() {
        HttpClient current = http;

        if (current == null) {
            synchronized (LoaderApiLibraries.class) {
                if (http == null) {
                    http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                            .connectTimeout(Duration.ofSeconds(20)).build();
                }

                current = http;
            }
        }

        return current;
    }
}
