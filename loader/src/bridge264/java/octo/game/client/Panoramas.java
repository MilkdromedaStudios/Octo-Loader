package octo.game.client;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.Panorama;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.client.renderer.texture.CubemapTextureProvider;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.resources.SplashManager;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What mods put on the title screen: pictures of their own behind it, and
 * lines of their own beside the logo.
 */
public final class Panoramas {
    private static final OctoLog LOG = OctoLog.of(Panoramas.class);
    private static final String MAP = "net/minecraft/client/renderer/CubeMap";
    private static final String RENDERER = "net/minecraft/client/renderer/PanoramaRenderer";
    private static final String SCREEN = "net/minecraft/client/gui/screens/Screen";
    private static final String TITLE = "net/minecraft/client/gui/screens/TitleScreen";
    private static final String SPLASH = "net/minecraft/client/gui/components/SplashRenderer";
    private static final Style YELLOW = Style.EMPTY.withColor(-256);

    /** A cube's six pictures, which it held itself. */
    private static final Map<CubeMap, Identifier[]> SIDES = new MapMaker().weakKeys().makeMap();
    private static final Map<CubeMap, Boolean> READY = new MapMaker().weakKeys().makeMap();
    private static final AtomicInteger MADE = new AtomicInteger();
    private static final Map<Class<?>, Optional<Method>> OWN = new ConcurrentHashMap<>();

    /** What mods made the game's own screens draw; none for the game's. */
    private static volatile CubeMap map;
    private static volatile PanoramaRenderer renderer = new PanoramaRenderer(null);
    /** What is behind this frame; none for the game's. */
    private static CubeMap behind;
    private static boolean drawing;

    private Panoramas() {
    }

    // -------------------------------------------------------- what mods hold

    @Instead(value = { SCREEN + ".PANORAMA", TITLE + ".PANORAMA" }, kind = Instead.Kind.READ)
    public static PanoramaRenderer renderer() {
        return renderer;
    }

    @Instead(value = { SCREEN + ".PANORAMA", TITLE + ".PANORAMA" }, kind = Instead.Kind.WRITE)
    public static void renderer(PanoramaRenderer now) {
        renderer = now == null ? new PanoramaRenderer(null) : now;
    }

    @Instead(value = { SCREEN + ".CUBE_MAP", TITLE + ".CUBE_MAP" }, kind = Instead.Kind.READ)
    public static CubeMap map() {
        if (map == null) {
            map = new CubeMap(Identifier.withDefaultNamespace("textures/gui/title/background/panorama"));
        }

        return map;
    }

    @Instead(value = { SCREEN + ".CUBE_MAP", TITLE + ".CUBE_MAP" }, kind = Instead.Kind.WRITE)
    public static void map(CubeMap now) {
        map = now;
    }

    /** One picture a side, each of which a mod may put its own in the place of. */
    @Instead(value = MAP + ".images", kind = Instead.Kind.READ)
    public static Identifier[] sides(CubeMap cube) {
        return SIDES.computeIfAbsent(cube, key -> {
            Identifier location = Hidden.read(CubeMap.class, "location", key);
            Identifier[] sides = new Identifier[6];

            for (int i = 0; i < sides.length; i++) {
                sides[i] = location.withSuffix("_" + i + ".png");
            }

            return sides;
        });
    }

    // --------------------------------------------------------------- drawing

    /** The panorama of the game's screens, drawn as mods have it. */
    @Asks("net/minecraft/client/renderer/Panorama.extractRenderState("
            + "Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V")
    public static Object screens(Panorama panorama, GuiGraphicsExtractor out, int width, int height) {
        if (drawing) {
            return null;
        }

        GuiGraphics graphics = GuiGraphics.octo$of(out);
        float tick = Minecraft.getInstance().getDeltaTracker().getRealtimeDeltaTicks();

        try {
            if (!byMixin(graphics, width, height, tick)) {
                renderer.render(graphics, width, height, 1f, tick);
            }
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);
            LOG.warn("a mod's panorama is not drawn: {}", Failures.describe(e));
            OctoLog.detail(e);
            renderer = new PanoramaRenderer(null);
            OWN.replaceAll((screen, method) -> Optional.empty());
        }

        return Boolean.TRUE;
    }

    /**
     * What a mod drew in the place of the title's panorama by taking over the
     * screen's call to it. The screen calls it no more, so nothing ever called
     * the mod's; its method is there all the same.
     */
    private static boolean byMixin(GuiGraphics graphics, int width, int height, float tick) {
        Screen screen = Minecraft.getInstance().gui.screen();
        Method own = screen == null ? null : OWN.computeIfAbsent(screen.getClass(), Panoramas::own).orElse(null);

        if (own == null) {
            return false;
        }

        try {
            own.invoke(screen, own.getParameterCount() == 3 ? new Object[] { renderer, tick, 1f }
                    : new Object[] { renderer, graphics, width, height, 1f, tick });
            return true;
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Optional<Method> own(Class<?> screen) {
        for (Class<?> type = screen; type != null && Screen.class.isAssignableFrom(type); type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] takes = method.getParameterTypes();

                if (method.getReturnType() == void.class && !Modifier.isStatic(method.getModifiers())
                        && takes.length > 0 && takes[0] == PanoramaRenderer.class
                        && (takes.length == 3 && takes[1] == float.class && takes[2] == float.class
                                || takes.length == 6 && takes[1] == GuiGraphics.class && takes[5] == float.class)) {
                    method.setAccessible(true);
                    return Optional.of(method);
                }
            }
        }

        return Optional.empty();
    }

    /** Puts a cube behind the screen being drawn, and turns it with the game's. */
    public static void draw(CubeMap cube, GuiGraphicsExtractor out, int width, int height) {
        drawing = true;

        try {
            Minecraft.getInstance().gameRenderer.panorama().extractRenderState(out, width, height);
            behind = cube;
        } finally {
            drawing = false;
        }
    }

    @Asks(MAP + ".render(FF)V")
    public static Object turned(CubeMap cube, float x, float y) {
        CubeMap instead = behind;

        if (instead == null || instead == cube) {
            return null;
        }

        try {
            if (READY.put(instead, true) == null) {
                ready(instead);
            }

            // Read here, as it cannot be once the drawing has begun.
            Minecraft.getInstance().getTextureManager()
                    .getTexture(Hidden.<Identifier>read(CubeMap.class, "location", instead));
        } catch (RuntimeException e) {
            LOG.warn("a mod's panorama cannot be read, so the game's is drawn: {}", Failures.describe(e));
            behind = null;
            renderer = new PanoramaRenderer(null);
            return null;
        }

        instead.render(x, y);
        return Boolean.TRUE;
    }

    private static void ready(CubeMap cube) {
        Identifier location = Hidden.read(CubeMap.class, "location", cube);
        Identifier[] sides = sides(cube);
        boolean plain = true;

        for (int i = 0; i < sides.length; i++) {
            plain &= location.withSuffix("_" + i + ".png").equals(sides[i]);
        }

        if (!plain) {
            // Under a name of its own: the one it was made with is another's.
            location = Identifier.fromNamespaceAndPath("octo", "panorama/" + MADE.incrementAndGet());
            Hidden.write(CubeMap.class, "location", cube, location);
        }

        Minecraft.getInstance().getTextureManager().registerProvider(location, new Six(sides));
    }

    /** The six pictures of a cube, wherever each is, made one size. */
    private static final class Six extends CubemapTextureProvider {
        /** Which side each layer is, as the game puts them. */
        private static final int[] ORDER = { 1, 3, 5, 4, 0, 2 };

        private final Identifier[] sides;

        private Six(Identifier[] sides) {
            this.sides = sides;
        }

        @Override
        public TextureContents prepareState(ResourceManager manager, Identifier id) throws IOException {
            TextureContents[] read = new TextureContents[6];

            try {
                int size = 1;

                for (int i = 0; i < 6; i++) {
                    read[i] = TextureContents.load(manager, sides[ORDER[i]]);
                    size = Math.max(size, Math.max(read[i].image().getWidth(), read[i].image().getHeight()));
                }

                NativeImage all = new NativeImage(size, size * 6, false);

                for (int i = 0; i < 6; i++) {
                    NativeImage image = read[i].image();

                    if (image.getWidth() == size && image.getHeight() == size) {
                        image.copyRect(all, 0, 0, 0, i * size, size, size, false, true);
                        continue;
                    }

                    for (int y = 0; y < size; y++) {
                        for (int x = 0; x < size; x++) {
                            all.setPixel(x, (i + 1) * size - 1 - y, image.getPixel(x * image.getWidth() / size,
                                    y * image.getHeight() / size));
                        }
                    }
                }

                return new TextureContents(all, new TextureMetadataSection(true, false, MipmapStrategy.MEAN, 0f));
            } finally {
                for (TextureContents contents : read) {
                    if (contents != null) {
                        contents.close();
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------- splashes

    /** The line beside the logo, which was plain letters. */
    @Instead(value = SPLASH + ".splash", kind = Instead.Kind.READ, descriptor = "Ljava/lang/String;")
    public static String splash(SplashRenderer splash) {
        Component text = Hidden.read(SplashRenderer.class, "splash", splash);
        return text == null ? null : text.getString();
    }

    @Instead(value = SPLASH + ".splash", kind = Instead.Kind.WRITE, descriptor = "Ljava/lang/String;")
    public static void splash(SplashRenderer splash, String text) {
        Hidden.write(SplashRenderer.class, "splash", splash, line(text));
    }

    @Instead(value = SPLASH + ".<init>", descriptor = "(Ljava/lang/String;)V")
    public static SplashRenderer splashOf(String text) {
        return new SplashRenderer(line(text));
    }

    private static Component line(String text) {
        return Component.literal(text == null ? "" : text).setStyle(YELLOW);
    }

    /** Lines mods added are plain letters, among the game's own, which are not. */
    @Asks("net/minecraft/client/resources/SplashManager.getSplash()"
            + "Lnet/minecraft/client/gui/components/SplashRenderer;")
    public static SplashRenderer lines(SplashManager manager) {
        List<Object> lines = Hidden.read(SplashManager.class, "splashes", manager);

        if (lines.stream().anyMatch(line -> !(line instanceof Component))) {
            lines.replaceAll(line -> line instanceof Component ? line : line(String.valueOf(line)));
        }

        return null;
    }
}
