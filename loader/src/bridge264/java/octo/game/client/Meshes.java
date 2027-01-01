package octo.game.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a finished mesh says of itself. It no longer knows what its vertices
 * are made of; a mod that reads them back, as Create does for each part it
 * turns, asks.
 */
public final class Meshes {
    private static final Map<Named, VertexFormat> FORMATS = new ConcurrentHashMap<>();
    private static final ReferenceQueue<Object> DROPPED = new ReferenceQueue<>();

    private Meshes() {
    }

    @Asks(value = "com/mojang/blaze3d/vertex/BufferBuilder.build()Lcom/mojang/blaze3d/vertex/MeshData;", after = true)
    public static MeshData built(BufferBuilder builder, MeshData mesh) {
        if (mesh != null) {
            for (Object gone = DROPPED.poll(); gone != null; gone = DROPPED.poll()) {
                FORMATS.remove(gone);
            }

            FORMATS.put(new Named(mesh.drawState()), Hidden.read(BufferBuilder.class, "format", builder));
        }

        return mesh;
    }

    @Instead("com/mojang/blaze3d/vertex/MeshData$DrawState.format")
    public static VertexFormat format(MeshData.DrawState state) {
        return FORMATS.get(new Named(state));
    }

    /** A draw state by which one it is; two of the same counts are equal. */
    private static final class Named extends WeakReference<Object> {
        private final int hash;

        private Named(Object named) {
            super(named, DROPPED);
            hash = System.identityHashCode(named);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof Named named && named.get() != null && named.get() == get();
        }
    }
}
