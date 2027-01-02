package octo.game.event;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import octo.game.client.Recorded;
import org.joml.Matrix4f;
import studios.milkdromeda.octo.bridge.forge.GameEvents.Fired;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.List;

import static octo.game.event.Events.of;

/**
 * Where mods draw into the world.
 *
 * <p>They were told of each stage while it was drawn, and drew there and then.
 * The game takes down everything first now and draws it after, so all the
 * stages come one after another while it still takes things down, and what is
 * drawn is taken down with the rest.
 */
public final class DrawEvents {
    private static final String RENDERER = "net/minecraft/client/renderer/LevelRenderer.";
    private static final List<String> STAGES = List.of("AFTER_SKY", "AFTER_SOLID_BLOCKS",
            "AFTER_CUTOUT_MIPPED_BLOCKS_BLOCKS", "AFTER_CUTOUT_BLOCKS", "AFTER_ENTITIES", "AFTER_BLOCK_ENTITIES",
            "AFTER_TRANSLUCENT_BLOCKS", "AFTER_TRIPWIRE_BLOCKS", "AFTER_PARTICLES", "AFTER_WEATHER", "AFTER_LEVEL");

    private static int frames;

    private DrawEvents() {
    }

    @Asks(value = RENDERER + "submitFeatures(Lnet/minecraft/client/renderer/state/level/LevelRenderState;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Z)V", after = true)
    public static void draws(LevelRenderer renderer, LevelRenderState state, SubmitNodeCollector nodes,
            boolean outline) {
        Events.client("SubmitCustomGeometryEvent", state, nodes, new PoseStack());

        if (!Events.clientWanted("RenderLevelStageEvent")) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.mainCamera();
        CameraRenderState seen = state.cameraRenderState;
        DeltaTracker time = minecraft.getDeltaTracker();
        float partial = time.getGameTimeDeltaPartialTick(false);
        frames++;

        Recorded.drawing(seen, nodes, kept -> {
            for (String name : STAGES) {
                Object stage = Events.constant("client.event.RenderLevelStageEvent$Stage", name);

                if (stage != null) {
                    PoseStack pose = new PoseStack();
                    Events.clientAny("RenderLevelStageEvent", of(stage, renderer, pose,
                            new Matrix4f(seen.viewRotationMatrix), new Matrix4f(seen.projectionMatrix), frames, time,
                            camera, seen.cullFrustum), of(stage, renderer, pose, new Matrix4f(seen.projectionMatrix),
                            frames, partial, camera, seen.cullFrustum));
                }
            }

            return null;
        });
    }

    /** The lines round the block that is looked at, which a mod may draw others for. */
    @Asks(RENDERER + "submitBlockOutline(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V")
    public static Object outlines(LevelRenderer renderer, PoseStack pose, SubmitNodeCollector nodes,
            LevelRenderState state) {
        Minecraft minecraft = Minecraft.getInstance();

        if (!Events.clientWanted("RenderHighlightEvent$Block")
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) {
            return null;
        }

        DeltaTracker time = minecraft.getDeltaTracker();
        Camera camera = minecraft.gameRenderer.mainCamera();
        Fired fired = Recorded.drawing(state.cameraRenderState, nodes, kept -> Events.clientAny("RenderHighlightEvent$Block",
                of(renderer, camera, hit, time, new PoseStack(), kept),
                of(renderer, camera, hit, time.getGameTimeDeltaPartialTick(false), new PoseStack(), kept)));
        return Events.stopped(fired);
    }
}
