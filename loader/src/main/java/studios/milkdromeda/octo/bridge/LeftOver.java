package studios.milkdromeda.octo.bridge;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a class handed its superclass that the superclass no longer takes.
 *
 * <p>A cooking recipe told the game's its type until 26.x; the game's asks
 * each recipe for it now. A mod's recipe says it only in its {@code
 * super(...)}, so that is kept, and is the answer to the method that asks.
 * The Aether's enchanting recipes had no type at all without it, and no
 * server with one started.
 */
public final class LeftOver {
    private static final Map<Key, Object[]> KEPT = new ConcurrentHashMap<>();
    private static final ReferenceQueue<Object> GONE = new ReferenceQueue<>();

    private LeftOver() {
    }

    private static final class Key extends WeakReference<Object> {
        private final int hash;

        Key(Object of, ReferenceQueue<Object> queue) {
            super(of, queue);
            hash = System.identityHashCode(of);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return other == this || other instanceof Key key && key.get() != null && key.get() == get();
        }
    }

    /** Called once the superclass is built. */
    public static void keep(Object of, Object[] arguments) {
        for (Object gone = GONE.poll(); gone != null; gone = GONE.poll()) {
            KEPT.remove(gone);
        }

        KEPT.put(new Key(of, GONE), arguments);
    }

    /** The argument of that type, or {@code null}. */
    public static Object of(Object holder, Class<?> type) {
        Object[] kept = KEPT.get(new Key(holder, null));

        if (kept != null) {
            for (Object each : kept) {
                if (type.isInstance(each)) {
                    return each;
                }
            }
        }

        return null;
    }
}
