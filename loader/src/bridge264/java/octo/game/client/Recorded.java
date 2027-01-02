package octo.game.client;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import studios.milkdromeda.octo.bridge.client.Drawing;
import studios.milkdromeda.octo.bridge.client.LegacyRenderers;

import java.util.function.Function;

/**
 * The buffers a renderer from before 26.x draws into. The game is given what
 * they hold, render type by render type, once the renderer is done.
 */
public final class Recorded extends MultiBufferSource.BufferSource implements Drawing.Recorder {
    /** The one in use, for what asks the game for its buffers rather than taking those it is given. */
    private static final ThreadLocal<Recorded> CURRENT = new ThreadLocal<>();

    private final Recorded outer = CURRENT.get();

    public Recorded() {
        CURRENT.set(this);
    }

    static Recorded current() {
        return CURRENT.get();
    }

    @Override
    public Object buffers() {
        return this;
    }

    @Override
    public void submit(Object collector) {
        if (outer == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(outer);
        }

        if (collector instanceof OrderedSubmitNodeCollector) {
            LegacyRenderers.Scene before = LegacyRenderers.enter(null, collector, null);

            try {
                endBatch();
            } finally {
                LegacyRenderers.leave(before);
            }
        }
    }

    /** Runs something that draws as mods did, and hands the game what it drew. */
    public static <T> T drawing(CameraRenderState camera, SubmitNodeCollector nodes, Function<Recorded, T> what) {
        LegacyRenderers.Scene before = LegacyRenderers.enter(null, nodes, camera);

        try {
            Recorded kept = new Recorded();

            try {
                return what.apply(kept);
            } finally {
                kept.submit(nodes);
            }
        } finally {
            LegacyRenderers.leave(before);
        }
    }
}
