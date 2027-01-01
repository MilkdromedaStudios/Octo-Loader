package octo.game.data;

import net.minecraft.server.packs.resources.PreparableReloadListener;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A reload listener a mod added, which cannot hold up or end the reload it
 * is part of.
 *
 * <p>Every listener has to say when it has read what it needs; the game goes
 * on once all have. One that finishes without, or fails first, would keep a
 * server at its loading screen for good, so this says it then.
 */
public final class ModListener implements PreparableReloadListener {
    private static final OctoLog LOG = OctoLog.of(ModListener.class);

    private final PreparableReloadListener listener;

    private ModListener(PreparableReloadListener listener) {
        this.listener = listener;
    }

    public static List<PreparableReloadListener> all(List<PreparableReloadListener> listeners) {
        return listeners.stream().<PreparableReloadListener>map(ModListener::new).toList();
    }

    @Override
    public void prepareSharedState(SharedState state) {
        try {
            listener.prepareSharedState(state);
        } catch (Throwable e) {
            failed(e);
        }
    }

    @Override
    public CompletableFuture<Void> reload(SharedState state, Executor background, PreparationBarrier barrier,
            Executor game) {
        AtomicBoolean prepared = new AtomicBoolean();
        PreparationBarrier told = new PreparationBarrier() {
            @Override
            public <T> CompletableFuture<T> wait(T value) {
                prepared.set(true);
                return barrier.wait(value);
            }
        };
        CompletableFuture<Void> reload;

        try {
            reload = listener.reload(state, background, told, game);
        } catch (Throwable e) {
            reload = CompletableFuture.failedFuture(e);
        }

        return (reload == null ? CompletableFuture.<Void>completedFuture(null) : reload).handle((done, failure) -> {
            if (failure != null) {
                failed(failure);
            }

            return prepared.getAndSet(true) ? CompletableFuture.<Void>completedFuture(null)
                    : barrier.<Void>wait(null);
        }).thenCompose(after -> after);
    }

    private void failed(Throwable e) {
        Throwable cause = e instanceof java.util.concurrent.CompletionException && e.getCause() != null
                ? e.getCause() : e;
        Failures.rethrowIfFatal(cause);
        LOG.warn("{} could not load its data, and the game goes on without it: {}", getName(),
                Failures.describe(cause));
        OctoLog.detail(cause);
    }

    @Override
    public String getName() {
        return listener.getName();
    }
}
