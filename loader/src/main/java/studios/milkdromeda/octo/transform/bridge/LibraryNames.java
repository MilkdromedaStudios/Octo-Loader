package studios.milkdromeda.octo.transform.bridge;

import studios.milkdromeda.octo.transform.TransformContext;
import studios.milkdromeda.octo.transform.Transformer;

import java.util.List;

/**
 * Takes a loader API jar of the release Octo bridges from to the running
 * game's names. A mod is rebuilt into them ahead of time; these jars are used
 * as they were downloaded.
 */
public final class LibraryNames implements Transformer {
    private final BridgeRelease release;
    private final List<String> packages;

    public LibraryNames(BridgeRelease release, List<String> packages) {
        this.release = release;
        this.packages = List.copyOf(packages);
    }

    @Override
    public String name() {
        return "library-names";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() == null && isIn(packages, className);
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        return release.renamed(bytes);
    }

    static boolean isIn(List<String> packages, String className) {
        for (String prefix : packages) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }
}
