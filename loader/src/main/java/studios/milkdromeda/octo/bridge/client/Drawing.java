package studios.milkdromeda.octo.bridge.client;

/**
 * The parts of {@link LegacyRenderers} that are better done by code built
 * against the game's own classes, which Octo carries for releases past 26.3.
 */
public interface Drawing {
    /** A render state of the kind an entity renderer's superclasses, model and layers take. */
    Object newEntityState(Object renderer);

    /** Something for an old renderer to draw into. */
    Recorder record();

    /** A model of a mod's, in what the game takes a model as. */
    interface Wrapped {
        Object theirs();
    }

    /** The buffers an old renderer is handed, and what becomes of what it drew. */
    interface Recorder {
        /** The {@code MultiBufferSource}. */
        Object buffers();

        /** Queues what was drawn on a {@code SubmitNodeCollector}. */
        void submit(Object collector);
    }
}
