package octo.legacy;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.sdl.SDLMouse;

import java.lang.reflect.Constructor;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a screen is told of the mouse and the keys, in the numbers mods from
 * before 1.21.9 were: where the mouse is and which button, counted from
 * nothing; a key by GLFW's number for it. The game has an event of each now,
 * and since 26.3 SDL's numbers in it.
 *
 * <p>Called from the methods {@code LegacyInputBridge} writes, which go both
 * ways: the event the game sent is kept while a mod's old method runs, so
 * that what it hands on to the game's own is that event and not one made up
 * from what the old form could say.
 */
public final class OldInput {
    private static final int SHIFT = 3;
    private static final int CONTROL = 192;
    private static final int ALT = 768;
    private static final int SUPER = 3072;

    private static MouseButtonEvent mouse = new MouseButtonEvent(0, 0, new MouseButtonInfo(1, 0));
    private static boolean doubled;
    private static KeyEvent key;
    private static InputWithModifiers last = mouse;

    /** SDL's number for each of GLFW's keys, and the other way. */
    private static final int[] TO_SDL = new int[349];
    private static final int[] TO_GLFW = new int[512];

    static {
        java.util.Arrays.fill(TO_GLFW, -1);

        for (int letter = 0; letter < 26; letter++) {
            pair(65 + letter, 4 + letter);
        }

        for (int digit = 1; digit <= 9; digit++) {
            pair(48 + digit, 29 + digit);
            pair(320 + digit, 88 + digit);
        }

        for (int f = 0; f < 12; f++) {
            pair(290 + f, 58 + f);
            pair(302 + f, 104 + f);
        }

        int[][] others = { { 48, 39 }, { 320, 98 }, { 257, 40 }, { 256, 41 }, { 259, 42 }, { 258, 43 }, { 32, 44 },
                { 45, 45 }, { 61, 46 }, { 91, 47 }, { 93, 48 }, { 92, 49 }, { 162, 50 }, { 59, 51 }, { 39, 52 },
                { 96, 53 }, { 44, 54 }, { 46, 55 }, { 47, 56 }, { 280, 57 }, { 283, 70 }, { 281, 71 }, { 284, 72 },
                { 260, 73 }, { 268, 74 }, { 266, 75 }, { 261, 76 }, { 269, 77 }, { 267, 78 }, { 262, 79 },
                { 263, 80 }, { 264, 81 }, { 265, 82 }, { 282, 83 }, { 331, 84 }, { 332, 85 }, { 333, 86 },
                { 334, 87 }, { 335, 88 }, { 330, 99 }, { 161, 100 }, { 348, 101 }, { 336, 103 }, { 341, 224 },
                { 340, 225 }, { 342, 226 }, { 343, 227 }, { 345, 228 }, { 344, 229 }, { 346, 230 }, { 347, 231 } };

        for (int[] other : others) {
            pair(other[0], other[1]);
        }
    }

    private OldInput() {
    }

    private static void pair(int glfw, int sdl) {
        TO_SDL[glfw] = sdl;
        TO_GLFW[sdl] = glfw;
    }

    /** A key as mods number it, as the game does. */
    public static int keyNow(int glfw) {
        return glfw >= 0 && glfw < TO_SDL.length ? TO_SDL[glfw] : 0;
    }

    /** A key as the game numbers it, as mods do. */
    public static int keyThen(int sdl) {
        return sdl >= 0 && sdl < TO_GLFW.length ? TO_GLFW[sdl] : -1;
    }

    /** A mouse button as mods number them: left, right, middle, then the rest. */
    public static int buttonNow(int then) {
        return then == 0 ? 1 : then == 1 ? 3 : then == 2 ? 2 : then + 1;
    }

    public static int buttonThen(int now) {
        return now == 1 ? 0 : now == 3 ? 1 : now == 2 ? 2 : now - 1;
    }

    private static int modifiersNow(int then) {
        return ((then & 1) != 0 ? 1 : 0) | ((then & 2) != 0 ? 64 : 0) | ((then & 4) != 0 ? 256 : 0)
                | ((then & 8) != 0 ? 1024 : 0);
    }

    public static int modifiersThen(int now) {
        return ((now & SHIFT) != 0 ? 1 : 0) | ((now & CONTROL) != 0 ? 2 : 0) | ((now & ALT) != 0 ? 4 : 0)
                | ((now & SUPER) != 0 ? 8 : 0);
    }

    /** The modifiers held, as the game numbers them, where nothing that was sent says so. */
    private static int held() {
        return (isDown(225) || isDown(229) ? 1 : 0) | (isDown(224) || isDown(228) ? 64 : 0)
                | (isDown(226) || isDown(230) ? 256 : 0) | (isDown(227) || isDown(231) ? 1024 : 0);
    }

    private static boolean isDown(int key) {
        return InputConstants.isKeyDown(key);
    }

    public static boolean shift() {
        return isDown(225) || isDown(229);
    }

    public static boolean control() {
        return net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX ? isDown(227) || isDown(231)
                : isDown(224) || isDown(228);
    }

    public static boolean alt() {
        return isDown(226) || isDown(230);
    }

    // ---- the mouse

    public static double x(MouseButtonEvent event) {
        mouse = event;
        last = event;
        return event.x();
    }

    public static double x(MouseButtonEvent event, boolean twice) {
        doubled = twice;
        return x(event);
    }

    public static double y(MouseButtonEvent event) {
        return event.y();
    }

    public static int button(MouseButtonEvent event) {
        return buttonThen(event.button());
    }

    public static MouseButtonEvent mouse(double x, double y, int button) {
        int now = buttonNow(button);

        if (mouse.x() == x && mouse.y() == y && mouse.button() == now) {
            return mouse;
        }

        return new MouseButtonEvent(x, y, new MouseButtonInfo(now, held()));
    }

    /** With the button of what is being handled, for the methods that were not told it. */
    public static MouseButtonEvent mouse(double x, double y) {
        return mouse.x() == x && mouse.y() == y ? mouse : new MouseButtonEvent(x, y, mouse.buttonInfo());
    }

    public static boolean doubled() {
        return doubled;
    }

    public static int button(MouseButtonInfo info) {
        return buttonThen(info.button());
    }

    public static MouseButtonInfo button(int button) {
        return mouse.button() == buttonNow(button) ? mouse.buttonInfo()
                : new MouseButtonInfo(buttonNow(button), held());
    }

    // ---- the keys

    public static int key(KeyEvent event) {
        key = event;
        last = event;
        return keyThen(event.key());
    }

    public static int scan(KeyEvent event) {
        return event.key();
    }

    public static int modifiers(KeyEvent event) {
        return modifiersThen(event.modifiers());
    }

    public static KeyEvent key(int code, int scan, int modifiers) {
        int now = keyNow(code);
        int held = modifiersNow(modifiers);

        if (key != null && key.key() == now && modifiersThen(key.modifiers()) == modifiers) {
            return key;
        }

        try {
            // It says whether it is repeated too since 26.4.
            for (Constructor<?> constructor : KeyEvent.class.getDeclaredConstructors()) {
                return (KeyEvent) (constructor.getParameterCount() == 4 ? constructor.newInstance(now, now, held, false)
                        : constructor.newInstance(now, now, held));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        throw new IllegalStateException();
    }

    public static char typed(CharacterEvent event) {
        return (char) event.codepoint();
    }

    public static int typedModifiers(CharacterEvent event) {
        return modifiersThen(held());
    }

    public static CharacterEvent typed(char typed, int modifiers) {
        return new CharacterEvent(typed);
    }

    // ---- either

    /** Remembers what pressed a button, for its old method, which is told nothing. */
    public static void pressedBy(InputWithModifiers input) {
        last = input;
    }

    public static InputWithModifiers pressed() {
        return last;
    }

    // ---- what mods ask of the keys and the mouse themselves

    private static final int CURSOR = 0x33001;
    private static final int CURSOR_HIDDEN = 0x34002;
    private static final int CURSOR_DISABLED = 0x34003;

    /** The buttons held, a bit for each as mods number them. */
    private static volatile int held;

    /** Remembers a button the game was told of. */
    public static void button(int now, boolean pressed) {
        int bit = 1 << Math.clamp(buttonThen(now), 0, 30);
        held = pressed ? held | bit : held & ~bit;
    }

    public static boolean holding(int button) {
        return (held & 1 << Math.clamp(button, 0, 30)) != 0;
    }

    public static boolean isDown(long window, int key) {
        int now = keyNow(key);
        return now != 0 && isDown(now);
    }

    public static int keyState(long window, int key) {
        return isDown(window, key) ? 1 : 0;
    }

    public static int mouseButton(long window, int button) {
        return holding(button) ? 1 : 0;
    }

    public static void moveCursor(long window, double x, double y) {
        SDLMouse.SDL_WarpMouseInWindow(Minecraft.getInstance().getWindow().handle(), (float) x, (float) y);
    }

    public static void inputMode(long window, int mode, int value) {
        if (mode != CURSOR) {
            return;
        }

        SDLMouse.SDL_SetWindowRelativeMouseMode(Minecraft.getInstance().getWindow().handle(), value == CURSOR_DISABLED);

        if (value == CURSOR_HIDDEN) {
            SDLMouse.SDL_HideCursor();
        } else {
            SDLMouse.SDL_ShowCursor();
        }
    }

    public static InputConstants.Key key(int key, int scan) {
        return key(InputConstants.Type.KEYBOARD, key);
    }

    public static InputConstants.Key key(InputConstants.Type type, int number) {
        int now = number(type, number);
        return type == InputConstants.Type.KEYBOARD && now == 0 ? InputConstants.UNKNOWN : type.getOrCreate(now);
    }

    /** A mod's number for a key or a button, as the game numbers it. */
    public static int number(InputConstants.Type type, int then) {
        return type == InputConstants.Type.MOUSE ? buttonNow(then) : keyNow(then);
    }

    public static int value(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.MOUSE ? buttonThen(key.getValue()) : keyThen(key.getValue());
    }

    public static boolean matches(KeyMapping mapping, int key, int scan) {
        return mapping.matches(key(key, scan));
    }

    public static boolean matchesMouse(KeyMapping mapping, int button) {
        return mapping.matches(key(InputConstants.Type.MOUSE, button));
    }

    public static boolean isCopy(int key) {
        return shortcut(key, 67);
    }

    public static boolean isPaste(int key) {
        return shortcut(key, 86);
    }

    public static boolean isCut(int key) {
        return shortcut(key, 88);
    }

    public static boolean isSelectAll(int key) {
        return shortcut(key, 65);
    }

    private static boolean shortcut(int key, int wanted) {
        return key == wanted && control() && !shift() && !alt();
    }

    // ---- what key bindings are listed under

    private static final Map<String, KeyMapping.Category> CATEGORIES = new ConcurrentHashMap<>(Map.of(
            "key.categories.movement", KeyMapping.Category.MOVEMENT, "key.categories.misc", KeyMapping.Category.MISC,
            "key.categories.multiplayer", KeyMapping.Category.MULTIPLAYER, "key.categories.gameplay",
            KeyMapping.Category.GAMEPLAY, "key.categories.inventory", KeyMapping.Category.INVENTORY,
            "key.categories.creative", KeyMapping.Category.CREATIVE));
    private static final Map<KeyMapping.Category, String> WORDS = new ConcurrentHashMap<>();

    /** The category that goes by a word: the game's own, or one made for it. */
    public static KeyMapping.Category category(String word) {
        return CATEGORIES.computeIfAbsent(word, name -> {
            KeyMapping.Category made = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("octo",
                    name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_")));
            WORDS.put(made, name);
            return made;
        });
    }

    /** What a mod called it, where the game would show the name made for it; {@code null} for the game's own. */
    public static Component label(KeyMapping.Category category) {
        String word = WORDS.get(category);
        return word == null ? null : Component.translatable(word);
    }
}
