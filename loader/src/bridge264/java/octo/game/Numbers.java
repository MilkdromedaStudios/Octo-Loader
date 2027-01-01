package octo.game;

import studios.milkdromeda.octo.transform.bridge.Instead;

/** {@code Mth}'s arithmetic the game does with the JDK's own now. */
public final class Numbers {
    private Numbers() {
    }

    @Instead("net/minecraft/util/Mth.clamp")
    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    @Instead("net/minecraft/util/Mth.clamp")
    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    /** Kept as it was for bounds the wrong way round, which {@code Math.clamp} throws for. */
    @Instead("net/minecraft/util/Mth.clamp")
    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    @Instead("net/minecraft/util/Mth.clamp")
    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }
}
