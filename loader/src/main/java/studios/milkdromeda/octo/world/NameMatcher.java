package studios.milkdromeda.octo.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds what something is called now, from what it was called.
 *
 * <p>Names are compared word by word, in any order, so that
 * {@code oak_planks_vertical} and {@code vertical_oak_plank} are the same
 * thing and {@code red_sail} and {@code green_sail} are not. How sure it has
 * to be depends on whether the name is new: one that was there beside the old
 * name all along is another thing, unless it is all but spelled the same.
 */
public final class NameMatcher {
    /** From here on, two names are one thing spelled differently. */
    private static final double SAME = 0.86;
    /** From here on, a new name may be what an old one became. */
    private static final double BECAME = 0.53;
    /** Words closer than this are the same word. */
    private static final double SAME_WORD = 0.75;

    /** @param strict whether every word of each name has its like in the other */
    record Likeness(double score, boolean strict) {
    }

    /** What something became, and how sure that is, from nothing to one. */
    public record Match(String name, double score) {
    }

    private NameMatcher() {
    }

    /**
     * @param missing the full name that is gone, {@code namespace:path}
     * @param names   every name there is now
     * @param fresh   which of those were not there when the old one was
     * @return what it is called now, or {@code null} when nothing is like it
     */
    public static Match find(String missing, Collection<String> names, Predicate<String> fresh) {
        String namespace = namespace(missing);
        String path = path(missing);
        Match best = null;

        for (String name : names) {
            if (!namespace(name).equals(namespace)) {
                continue;
            }

            Likeness likeness = alike(path, path(name));

            if (accepted(likeness, fresh.test(name)) && (best == null || likeness.score() > best.score()
                    || likeness.score() == best.score() && name.compareTo(best.name()) < 0)) {
                best = new Match(name, likeness.score());
            }
        }

        return best;
    }

    /**
     * Pairs the names that vanished from one update to the next with the ones
     * that appeared, the surest first, and no new name for two old ones of
     * which another fits better.
     */
    public static Map<String, String> pair(Collection<String> gone, Collection<String> names,
            Predicate<String> fresh) {
        record Pair(String from, String to, double score) {
        }

        List<Pair> pairs = new ArrayList<>();
        Map<String, List<String>> byNamespace = new HashMap<>();
        names.forEach(name -> byNamespace.computeIfAbsent(namespace(name), key -> new ArrayList<>()).add(name));
        Map<String, String> moved = namespaces(gone, byNamespace, fresh);

        for (String from : gone) {
            String namespace = moved.getOrDefault(namespace(from), namespace(from));

            for (String to : byNamespace.getOrDefault(namespace, List.of())) {
                Likeness likeness = alike(path(from), path(to));

                if (accepted(likeness, fresh.test(to))) {
                    pairs.add(new Pair(from, to, likeness.score()));
                }
            }
        }

        pairs.sort(Comparator.comparingDouble((Pair pair) -> -pair.score()).thenComparing(Pair::from)
                .thenComparing(Pair::to));
        Map<String, String> out = new java.util.TreeMap<>();
        Set<String> taken = new HashSet<>();

        for (Pair pair : pairs) {
            if (!out.containsKey(pair.from()) && (!fresh.test(pair.to()) || taken.add(pair.to()))) {
                out.put(pair.from(), pair.to());
            }
        }

        return out;
    }

    /**
     * The namespaces that became another: a mod that changed its id, whose
     * things are all still there under a namespace there was not before.
     */
    private static Map<String, String> namespaces(Collection<String> gone, Map<String, List<String>> names,
            Predicate<String> fresh) {
        Map<String, Set<String>> lost = new HashMap<>();

        for (String name : gone) {
            if (!names.containsKey(namespace(name))) {
                lost.computeIfAbsent(namespace(name), key -> new HashSet<>()).add(path(name));
            }
        }

        Map<String, String> out = new HashMap<>();

        lost.forEach((from, paths) -> {
            String best = null;
            long most = (paths.size() + 1) / 2 - 1;

            for (Map.Entry<String, List<String>> to : names.entrySet()) {
                if (!to.getValue().stream().allMatch(fresh)) {
                    continue;
                }

                long same = to.getValue().stream().filter(name -> paths.contains(path(name))).count();

                if (same > most) {
                    most = same;
                    best = to.getKey();
                }
            }

            if (best != null) {
                out.put(from, best);
            }
        });

        return out;
    }

    private static boolean accepted(Likeness likeness, boolean fresh) {
        return likeness.strict() && likeness.score() >= SAME || fresh && likeness.score() >= BECAME;
    }

    static Likeness alike(String one, String other) {
        String[] left = words(one);
        String[] right = words(other);

        if (String.join("", left).equals(String.join("", right))) {
            return new Likeness(1, true);
        }

        boolean[] used = new boolean[right.length];
        double shared = 0;
        int length = 0;
        boolean strict = left.length == right.length;
        boolean inOrder = true;
        int previous = -1;

        for (String word : right) {
            length += word.length();
        }

        for (String word : left) {
            length += word.length();
            int at = -1;
            double closest = SAME_WORD - 1e-9;

            for (int i = 0; i < right.length; i++) {
                double likeness = used[i] ? 0 : closeness(word, right[i]);

                if (likeness > closest) {
                    closest = likeness;
                    at = i;
                }
            }

            if (at < 0) {
                strict = false;
                continue;
            }

            used[at] = true;
            shared += closest * (word.length() + right[at].length());
            inOrder &= at > previous;
            previous = at;
        }

        return length == 0 ? new Likeness(0, false) : new Likeness(shared / length - (inOrder ? 0 : 0.01), strict);
    }

    private static String[] words(String path) {
        return Arrays.stream(path.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")).filter(word -> !word.isEmpty())
                // One or several of a thing: a plank, planks.
                .map(word -> word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")
                        ? word.substring(0, word.length() - 1) : word)
                .toArray(String[]::new);
    }

    /** How much of two words is the same, from nothing to one. */
    private static double closeness(String one, String other) {
        if (one.equals(other)) {
            return 1;
        }

        int longest = Math.max(one.length(), other.length());
        int[] row = new int[other.length() + 1];

        for (int j = 0; j < row.length; j++) {
            row[j] = j;
        }

        for (int i = 1; i <= one.length(); i++) {
            int diagonal = row[0];
            row[0] = i;

            for (int j = 1; j < row.length; j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1),
                        diagonal + (one.charAt(i - 1) == other.charAt(j - 1) ? 0 : 1));
                diagonal = above;
            }
        }

        return 1 - (double) row[other.length()] / longest;
    }

    static String namespace(String name) {
        int colon = name.indexOf(':');
        return colon < 0 ? "minecraft" : name.substring(0, colon);
    }

    static String path(String name) {
        return name.substring(name.indexOf(':') + 1);
    }
}
