package octo.game.level;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WorldData;
import octo.game.data.Running;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A world's hour, weather and settings as they were asked of its data, which
 * held them all: the server has a clock, its weather and its world settings
 * apart from it now.
 */
public final class OldLevelData {
    private static final String LEVEL = "net/minecraft/server/level/ServerLevel.";
    private static final String DATA = "net/minecraft/world/level/storage/ServerLevelData.";
    private static final String READ = "net/minecraft/world/level/storage/LevelData.";

    private static final Map<String, Optional<Method>> OWN = new ConcurrentHashMap<>();

    private OldLevelData() {
    }

    @Instead("net/minecraft/world/level/storage/WorldData.worldGenOptions")
    public static WorldOptions options(WorldData data) {
        MinecraftServer server = Running.server();
        return server != null ? server.getWorldGenSettings().options() : WorldOptions.defaultWithRandomSeed();
    }

    // ------------------------------------------------------------------ hour

    @Instead(LEVEL + "setDayTime")
    public static void dayTime(ServerLevel level, long time) {
        level.dimensionType().defaultClock().ifPresent(clock -> level.clockManager().setTotalTicks(clock, time));
    }

    @Instead(DATA + "setDayTime")
    public static void dayTime(ServerLevelData data, long time) {
        if (!own(data, "setDayTime", long.class, time) && Running.server() != null) {
            dayTime(Running.server().overworld(), time);
        }
    }

    @Instead(DATA + "getDayTime")
    public static long dayTime(ServerLevelData data) {
        Object own = own(data, "getDayTime");
        return own instanceof Long time ? time
                : Running.server() != null ? Running.server().overworld().getDefaultClockTime() : data.getGameTime();
    }

    // --------------------------------------------------------------- weather

    private static WeatherData weather() {
        MinecraftServer server = Running.server();
        return server == null ? new WeatherData() : server.getWeatherData();
    }

    @Instead({ DATA + "isRaining", READ + "isRaining" })
    public static boolean raining(LevelData data) {
        return own(data, "isRaining") instanceof Boolean own ? own : weather().isRaining();
    }

    @Instead({ DATA + "isThundering", READ + "isThundering" })
    public static boolean thundering(LevelData data) {
        return own(data, "isThundering") instanceof Boolean own ? own : weather().isThundering();
    }

    @Instead({ DATA + "setRaining", READ + "setRaining" })
    public static void raining(LevelData data, boolean raining) {
        if (!own(data, "setRaining", boolean.class, raining)) {
            weather().setRaining(raining);
        }
    }

    @Instead(DATA + "setThundering")
    public static void thundering(ServerLevelData data, boolean thundering) {
        if (!own(data, "setThundering", boolean.class, thundering)) {
            weather().setThundering(thundering);
        }
    }

    @Instead(DATA + "getRainTime")
    public static int rainTime(ServerLevelData data) {
        return own(data, "getRainTime") instanceof Integer own ? own : weather().getRainTime();
    }

    @Instead(DATA + "setRainTime")
    public static void rainTime(ServerLevelData data, int time) {
        if (!own(data, "setRainTime", int.class, time)) {
            weather().setRainTime(time);
        }
    }

    @Instead(DATA + "getThunderTime")
    public static int thunderTime(ServerLevelData data) {
        return own(data, "getThunderTime") instanceof Integer own ? own : weather().getThunderTime();
    }

    @Instead(DATA + "setThunderTime")
    public static void thunderTime(ServerLevelData data, int time) {
        if (!own(data, "setThunderTime", int.class, time)) {
            weather().setThunderTime(time);
        }
    }

    @Instead(DATA + "getClearWeatherTime")
    public static int clearTime(ServerLevelData data) {
        return own(data, "getClearWeatherTime") instanceof Integer own ? own : weather().getClearWeatherTime();
    }

    @Instead(DATA + "setClearWeatherTime")
    public static void clearTime(ServerLevelData data, int time) {
        if (!own(data, "setClearWeatherTime", int.class, time)) {
            weather().setClearWeatherTime(time);
        }
    }

    // ------------------------------------------------- data of a mod's own

    /** What the data says of itself, where a mod's world has data of its own that does. */
    private static Object own(Object data, String name) {
        Optional<Method> method = method(data.getClass(), name);

        try {
            return method.isPresent() ? method.get().invoke(data) : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static boolean own(Object data, String name, Class<?> type, Object value) {
        Optional<Method> method = method(data.getClass(), name, type);

        try {
            if (method.isPresent()) {
                method.get().invoke(data, value);
            }

            return method.isPresent();
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static Optional<Method> method(Class<?> type, String name, Class<?>... takes) {
        return OWN.computeIfAbsent(type.getName() + "." + name + "/" + takes.length, key -> {
            try {
                Method method = type.getMethod(name, takes);
                method.setAccessible(true);
                return Optional.of(method);
            } catch (NoSuchMethodException | LinkageError e) {
                return Optional.empty();
            }
        });
    }
}
