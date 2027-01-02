package net.minecraft.client;

/** The three ways the game looked, until each part of them became a setting of its own. */
public enum GraphicsStatus {
    FAST(0, "options.graphics.fast"), FANCY(1, "options.graphics.fancy"), FABULOUS(2, "options.graphics.fabulous");

    private final int id;
    private final String key;

    GraphicsStatus(int id, String key) {
        this.id = id;
        this.key = key;
    }

    public int getId() {
        return id;
    }

    public String getKey() {
        return key;
    }

    public static GraphicsStatus byId(int id) {
        return values()[Math.floorMod(id, 3)];
    }

    @Override
    public String toString() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
