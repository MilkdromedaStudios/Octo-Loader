package net.neoforged.fml.loading.moddiscovery;

import java.nio.file.Path;
import java.util.List;

import cpw.mods.jarhandling.SecureJar;

import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import studios.milkdromeda.octo.bridge.forge.ModInfos;
import studios.milkdromeda.octo.compat.fabric.JarFileSystems;

/**
 * The jar a mod came from, which mods open to read their own resources.
 *
 * <p>{@code ModFileInfo.getFile()} hands out this class rather than the
 * interface, and owo looks through every mod's jar with it for the data mods
 * leave there for it.
 */
public final class ModFile implements IModFile {
    private final ModFileInfo info;

    ModFile(ModFileInfo info) {
        this.info = info;
    }

    @Override
    public Path getFilePath() {
        return ModInfos.pathOf(info.getModId());
    }

    @Override
    public String getFileName() {
        return info.getFileName();
    }

    @Override
    public Path findResource(String... pathName) {
        Path jar = getFilePath();

        if (jar == null) {
            return null;
        }

        try {
            Path found = JarFileSystems.root(jar);

            for (String part : pathName) {
                found = found.resolve(part);
            }

            return found;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** What is in the jar, by the interface NeoForge read jars through up to 21.8. */
    public SecureJar getSecureJar() {
        return new SecureJar() {
            @Override
            public Path getPrimaryPath() {
                return getFilePath();
            }

            @Override
            public Path getPath(String first, String... rest) {
                Path found = findResource(first);

                for (int i = 0; found != null && i < rest.length; i++) {
                    found = found.resolve(rest[i]);
                }

                return found;
            }

            @Override
            public Path getRootPath() {
                Path root = findResource();
                return root == null ? Path.of("") : root;
            }

            @Override
            public String name() {
                return info.getModId();
            }
        };
    }

    @Override
    public List<IModInfo> getModInfos() {
        return info.getMods();
    }

    @Override
    public IModFileInfo getModFileInfo() {
        return info;
    }

    @Override
    public String toString() {
        return "Mod File: " + getFilePath();
    }
}
