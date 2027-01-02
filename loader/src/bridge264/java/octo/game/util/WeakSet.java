package octo.game.util;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Objects told apart by what they are and forgotten once nothing else holds
 * them. An entity cannot be asked for its hash while it is being made: it is
 * its id, which it does not have yet.
 */
public final class WeakSet<T> {
    private final Map<Key, Boolean> keys = new ConcurrentHashMap<>();
    private final ReferenceQueue<Object> gone = new ReferenceQueue<>();

    private static final class Key extends WeakReference<Object> {
        private final int hash;

        Key(Object of, ReferenceQueue<Object> queue) {
            super(of, queue);
            this.hash = System.identityHashCode(of);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof Key key && get() != null && get() == key.get();
        }
    }

    public void add(T value) {
        for (Reference<?> key = gone.poll(); key != null; key = gone.poll()) {
            keys.remove(key);
        }

        keys.put(new Key(value, gone), true);
    }

    public void remove(T value) {
        keys.remove(new Key(value, null));
    }

    public boolean contains(T value) {
        return !keys.isEmpty() && keys.containsKey(new Key(value, null));
    }
}
