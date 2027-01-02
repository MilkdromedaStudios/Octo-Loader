package octo.game.event;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import octo.game.Hidden;
import octo.game.client.Gui;
import octo.legacy.OldInput;
import org.joml.Quaternionf;
import org.joml.Vector2i;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.bridge.forge.NeoGameEvents;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import static octo.game.event.Events.of;

/** What the loaders' patched client tells mods of: keys, the mouse, the camera, and coming and going. */
public final class ClientEvents {
    private static final String MINECRAFT = "net/minecraft/client/Minecraft.";
    private static final String MODE = "net/minecraft/client/multiplayer/MultiPlayerGameMode.";
    private static final String CAMERA = "net/minecraft/client/Camera;";

    private ClientEvents() {
    }

    // ---- keys and the mouse

    @Asks(value = "net/minecraft/client/KeyboardHandler.keyPress(JILnet/minecraft/client/input/KeyEvent;)V",
            after = true)
    public static void key(KeyboardHandler keyboard, long window, int action, KeyEvent event) {
        Events.clientAny("InputEvent$Key", of(event, action), of(OldInput.keyThen(event.key()), event.key(),
                action == 1 && event.repeat() ? 2 : action, OldInput.modifiersThen(event.modifiers())));
    }

    @Asks("net/minecraft/client/MouseHandler.onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V")
    public static Object presses(MouseHandler mouse, long window, MouseButtonInfo button, int action) {
        OldInput.button(button.button(), action != 0);
        return Minecraft.getInstance().gui.overlay() != null ? null : Events.stopped(pressed("Pre", button, action));
    }

    @Asks(value = "net/minecraft/client/MouseHandler.onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V",
            after = true)
    public static void pressed(MouseHandler mouse, long window, MouseButtonInfo button, int action) {
        pressed("Post", button, action);
    }

    private static Fired pressed(String when, MouseButtonInfo button, int action) {
        return Events.clientAny("InputEvent$MouseButton$" + when, of(button, action),
                of(OldInput.buttonThen(button.button()), action, OldInput.modifiersThen(button.modifiers())));
    }

    @Asks("net/minecraft/client/MouseHandler.onScroll(JDD)V")
    public static Object scrolls(MouseHandler mouse, long window, double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.gui.overlay() != null || minecraft.gui.screen() != null || minecraft.player == null) {
            return null;
        }

        boolean discrete = minecraft.options.discreteMouseScroll().get();
        double speed = minecraft.options.mouseWheelSensitivity().get();
        double dx = (discrete ? Math.signum(x) : x) * speed;
        double dy = (discrete ? Math.signum(y) : y) * speed;
        boolean left = OldInput.holding(0);
        boolean middle = OldInput.holding(2);
        boolean right = OldInput.holding(1);
        return Events.stopped(Events.clientAny("InputEvent$MouseScrollingEvent",
                of(dx, dy, new Vector2i((int) dx, (int) dy), left, middle, right, Gui.mouseX(mouse), Gui.mouseY(mouse)),
                of(dx, dy, left, middle, right, Gui.mouseX(mouse), Gui.mouseY(mouse)),
                of(dy, left, middle, right, Gui.mouseX(mouse), Gui.mouseY(mouse))));
    }

    @Asks(value = "net/minecraft/client/player/KeyboardInput.tick()V", after = true)
    public static void moves(KeyboardInput input) {
        LocalPlayer player = Minecraft.getInstance().player;

        if (player != null && player.input == input) {
            Events.client("MovementInputUpdateEvent", player, input);
        }
    }

    /** What a mod called a group of its keys, where there is only a name made from it. */
    @Asks("net/minecraft/client/KeyMapping$Category.label()Lnet/minecraft/network/chat/Component;")
    public static Component label(KeyMapping.Category category) {
        return OldInput.label(category);
    }

    // ---- what the keys do

    private static Fired triggers(int button, KeyMapping key, InteractionHand hand) {
        return Events.client("InputEvent$InteractionKeyMappingTriggered", button, key, hand);
    }

    /** Whether a mod did it instead, its player swinging if it says so. */
    private static boolean taken(Minecraft minecraft, int button, KeyMapping key, InteractionHand hand) {
        Fired fired = triggers(button, key, hand);

        if (!fired.canceled()) {
            return false;
        }

        if (fired.get("shouldSwingHand", true)) {
            octo.game.entity.Players.swing(minecraft.player, hand);
        }

        return true;
    }

    private static boolean idle(Minecraft minecraft) {
        return minecraft.player != null && minecraft.hitResult != null && !minecraft.player.isHandsBusy()
                && minecraft.gameMode != null && !minecraft.gameMode.isSpectator();
    }

    @Asks(MINECRAFT + "startAttack()Z")
    public static Boolean attacks(Minecraft minecraft) {
        if (!idle(minecraft) || Hidden.<Integer>read(Minecraft.class, "missTime", minecraft) > 0) {
            return null;
        }

        if (taken(minecraft, 0, minecraft.options.keyAttack, InteractionHand.MAIN_HAND)) {
            return Boolean.FALSE;
        }

        if (minecraft.hitResult.getType() == HitResult.Type.MISS) {
            Events.post("entity.player.PlayerInteractEvent$LeftClickEmpty", minecraft.player);
        }

        return null;
    }

    @Asks(MINECRAFT + "continueAttack(Z)V")
    public static Object keepsAttacking(Minecraft minecraft, boolean down) {
        if (!down || !idle(minecraft) || minecraft.player.isUsingItem()
                || minecraft.hitResult.getType() != HitResult.Type.BLOCK
                || Hidden.<Integer>read(Minecraft.class, "missTime", minecraft) > 0) {
            return null;
        }

        return taken(minecraft, 0, minecraft.options.keyAttack, InteractionHand.MAIN_HAND) ? minecraft : null;
    }

    @Asks(MINECRAFT + "startUseItem()V")
    public static Object uses(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.gameMode == null || minecraft.gameMode.isDestroying()
                || minecraft.player.isHandsBusy()) {
            return null;
        }

        for (InteractionHand hand : InteractionHand.values()) {
            // The other hand only comes to it where the first does nothing.
            if (hand == InteractionHand.OFF_HAND && !minecraft.player.getMainHandItem().isEmpty()) {
                break;
            }

            if (taken(minecraft, 1, minecraft.options.keyUse, hand)) {
                Hidden.write(Minecraft.class, "rightClickDelay", minecraft, 4);
                return minecraft;
            }
        }

        return null;
    }

    @Asks(MINECRAFT + "pickBlockOrEntity()V")
    public static Object picks(Minecraft minecraft) {
        return minecraft.player != null && minecraft.hitResult != null
                && taken(minecraft, 2, minecraft.options.keyPickItem, InteractionHand.MAIN_HAND) ? minecraft : null;
    }

    /** Before what is done is done here: the server is told either way, and asks its own mods. */
    @Asks(MODE + "performUseItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;"
            + "Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;")
    public static InteractionResult usesOn(MultiPlayerGameMode mode, LocalPlayer player, InteractionHand hand,
            BlockHitResult hit) {
        return PlayerEvents.result(Events.post("entity.player.PlayerInteractEvent$RightClickBlock", player, hand,
                hit.getBlockPos(), hit));
    }

    @Asks("net/minecraft/world/item/ItemStack.use(Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)"
            + "Lnet/minecraft/world/InteractionResult;")
    public static InteractionResult usesItem(ItemStack item, Level level, Player player, InteractionHand hand) {
        return level.isClientSide() ? PlayerEvents.result(Events.post(
                "entity.player.PlayerInteractEvent$RightClickItem", player, hand)) : null;
    }

    @Asks(MODE + "startDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z")
    public static Boolean hits(MultiPlayerGameMode mode, BlockPos pos, Direction face) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null || !Events.wanted("entity.player.PlayerInteractEvent$LeftClickBlock")
                || !PlayerEvents.leftClick(minecraft.player, pos, face, "START").canceled()) {
            return null;
        }

        Hidden.call(MultiPlayerGameMode.class, "startPrediction", mode, minecraft.level,
                (net.minecraft.client.multiplayer.prediction.PredictiveAction) sequence ->
                        new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                                pos, face, sequence));
        return Boolean.TRUE;
    }

    // ---- frames and the camera

    @Asks(MINECRAFT + "renderFrame(Z)V")
    public static Object draws(Minecraft minecraft, boolean advance) {
        frame(minecraft, true);
        return null;
    }

    @Asks(value = MINECRAFT + "renderFrame(Z)V", after = true)
    public static void drew(Minecraft minecraft, boolean advance) {
        frame(minecraft, false);
    }

    private static void frame(Minecraft minecraft, boolean pre) {
        DeltaTracker time = minecraft.getDeltaTracker();
        NeoGameEvents.frame(minecraft, time, time.getGameTimeDeltaPartialTick(false), pre);
    }

    @Asks(value = "net/minecraft/client/Camera.alignWithEntity(F)V", after = true)
    public static void turns(Camera camera, float partial) {
        if (!Events.clientWanted("ViewportEvent$ComputeCameraAngles")) {
            return;
        }

        float yaw = camera.yRot();
        float pitch = camera.xRot();
        Fired fired = Events.clientAny("ViewportEvent$ComputeCameraAngles", of(camera, partial, yaw, pitch, 0F),
                of(Minecraft.getInstance().gameRenderer, camera, partial, yaw, pitch, 0F));
        float newYaw = fired.get("getYaw", yaw);
        float newPitch = fired.get("getPitch", pitch);
        float roll = fired.get("getRoll", 0F);

        if (newYaw != yaw || newPitch != pitch) {
            Hidden.call(Camera.class, "setRotation", camera, newYaw, newPitch);
        }

        if (roll != 0) {
            Hidden.<Quaternionf>read(Camera.class, "rotation", camera).rotateZ(-roll * (float) Math.PI / 180);
        }
    }

    @Asks(value = "net/minecraft/client/player/AbstractClientPlayer.getFieldOfViewModifier(ZF)F", after = true)
    public static float zooms(AbstractClientPlayer player, boolean firstPerson, float scale, float modifier) {
        return Events.clientWanted("ComputeFovModifierEvent") ? Events.clientAny("ComputeFovModifierEvent",
                of(player, modifier, scale), of(player, modifier)).get("getNewFovModifier", modifier) : modifier;
    }

    /** Fog is one set of distances now, where the sky's and the ground's were asked for apart. */
    @Asks(value = "net/minecraft/client/renderer/fog/FogRenderer.setupFog(L" + CAMERA + "ILnet/minecraft/client/"
            + "DeltaTracker;FLnet/minecraft/client/multiplayer/ClientLevel;Z)"
            + "Lnet/minecraft/client/renderer/fog/FogData;", after = true)
    public static FogData fog(FogRenderer renderer, Camera camera, int distance, DeltaTracker time, float darken,
            ClientLevel level, boolean boss, FogData fog) {
        float partial = time.getGameTimeDeltaPartialTick(false);

        if (Events.clientWanted("ViewportEvent$ComputeFogColor")) {
            Fired fired = Events.clientAny("ViewportEvent$ComputeFogColor", of(camera, partial, fog.color),
                    of(camera, partial, fog.color.x, fog.color.y, fog.color.z));
            fog.color.set(fired.get("getRed", fog.color.x), fired.get("getGreen", fog.color.y),
                    fired.get("getBlue", fog.color.z), fog.color.w);
        }

        if (Events.clientWanted("ViewportEvent$RenderFog")) {
            boolean open = camera.getFogType() == FogType.NONE;
            float near = open ? Math.min(fog.environmentalStart, fog.renderDistanceStart) : fog.environmentalStart;
            float far = open ? Math.min(fog.environmentalEnd, fog.renderDistanceEnd) : fog.environmentalEnd;
            Fired fired = Events.clientAny("ViewportEvent$RenderFog", of(FogRenderer.FogMode.WORLD,
                    camera.getFogType(), camera, partial, near, far, null), of(null, camera.getFogType(), camera,
                    partial, fog));

            if (fired.canceled()) {
                near = fired.get("getNearPlaneDistance", near);
                far = fired.get("getFarPlaneDistance", far);
                fog.environmentalStart = near;
                fog.environmentalEnd = far;
                fog.renderDistanceStart = Math.min(fog.renderDistanceStart, near);
                fog.renderDistanceEnd = Math.min(fog.renderDistanceEnd, far);
                fog.skyEnd = Math.min(fog.skyEnd, far);
                fog.cloudEnd = Math.min(fog.cloudEnd, far);
            }
        }

        return fog;
    }

    @Instead(value = "net/minecraft/client/renderer/fog/FogRenderer$FogMode.FOG_TERRAIN", kind = Instead.Kind.READ)
    public static FogRenderer.FogMode terrain() {
        return FogRenderer.FogMode.WORLD;
    }

    @Instead(value = "net/minecraft/client/renderer/fog/FogRenderer$FogMode.FOG_SKY", kind = Instead.Kind.READ)
    public static FogRenderer.FogMode sky() {
        return FogRenderer.FogMode.NONE;
    }

    // ---- coming and going

    private static LocalPlayer before;

    @Asks(value = "net/minecraft/client/multiplayer/ClientPacketListener.handleLogin"
            + "(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V", after = true)
    public static void joins(ClientPacketListener listener, ClientboundLoginPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        Events.client("ClientPlayerNetworkEvent$LoggingIn", minecraft.gameMode, minecraft.player,
                listener.getConnection());
    }

    @Asks(MINECRAFT + "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
    public static Object leaves(Minecraft minecraft, Screen screen, boolean packs, boolean sound) {
        if (minecraft.player != null) {
            Events.client("ClientPlayerNetworkEvent$LoggingOut", minecraft.gameMode, minecraft.player,
                    minecraft.player.connection.getConnection());
        }

        return null;
    }

    @Asks("net/minecraft/client/multiplayer/ClientPacketListener.handleRespawn"
            + "(Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;)V")
    public static Object respawns(ClientPacketListener listener, ClientboundRespawnPacket packet) {
        before = Minecraft.getInstance().player;
        return null;
    }

    @Asks(value = "net/minecraft/client/multiplayer/ClientPacketListener.handleRespawn"
            + "(Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;)V", after = true)
    public static void respawned(ClientPacketListener listener, ClientboundRespawnPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer old = before;
        before = null;

        if (old != null && old != minecraft.player) {
            Events.client("ClientPlayerNetworkEvent$Clone", minecraft.gameMode, old, minecraft.player,
                    listener.getConnection());
        }
    }
}
