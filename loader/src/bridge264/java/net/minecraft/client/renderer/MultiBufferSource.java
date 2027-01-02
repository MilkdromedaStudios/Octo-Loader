package net.minecraft.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import octo.game.client.Kept;
import octo.game.client.OldDrawing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;

/**
 * The buffers the game drew into until 26.x, a render type at a time. These
 * keep each vertex, and give the game all of them once they are ended.
 */
public interface MultiBufferSource {
    static BufferSource immediate(ByteBufferBuilder buffer) {
        return new BufferSource();
    }

    static BufferSource immediate(BufferBuilder buffer) {
        return new BufferSource();
    }

    static BufferSource immediateWithBuffers(SequencedMap<RenderType, ByteBufferBuilder> fixed,
            ByteBufferBuilder buffer) {
        return new BufferSource();
    }

    static BufferSource immediateWithBuffers(Map<RenderType, BufferBuilder> fixed, BufferBuilder buffer) {
        return new BufferSource();
    }

    VertexConsumer getBuffer(RenderType type);

    class BufferSource implements MultiBufferSource {
        private final Map<RenderType, Kept> octo$byType = new LinkedHashMap<>();

        protected BufferSource() {
        }

        protected BufferSource(ByteBufferBuilder shared, SequencedMap<RenderType, ByteBufferBuilder> fixed) {
        }

        protected BufferSource(BufferBuilder shared, Map<RenderType, BufferBuilder> fixed) {
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return octo$byType.computeIfAbsent(OldDrawing.typeOr(type), made -> new Kept());
        }

        public void endLastBatch() {
            endBatch();
        }

        public void endBatch() {
            Map<RenderType, Kept> done = new LinkedHashMap<>(octo$byType);
            octo$byType.clear();
            done.forEach(OldDrawing::draw);
        }

        public void endBatch(RenderType type) {
            Kept done = octo$byType.remove(OldDrawing.typeOr(type));

            if (done != null) {
                OldDrawing.draw(type, done);
            }
        }
    }
}
