package cpw.mods.jarhandling;

import java.nio.file.Path;

/**
 * A jar as Forge and NeoForge read one, as far as mods ask: where it is and
 * what is at a path in it. The signatures and modules the rest was about have
 * no counterpart under Octo.
 */
public interface SecureJar {
    Path getPrimaryPath();

    Path getPath(String first, String... rest);

    Path getRootPath();

    String name();
}
