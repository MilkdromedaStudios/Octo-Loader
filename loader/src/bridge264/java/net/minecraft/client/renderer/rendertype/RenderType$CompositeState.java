package net.minecraft.client.renderer.rendertype;

import net.minecraft.client.renderer.RenderStateShard;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pieces mods put a render type together from until 1.21.11: each sets
 * some of the state there was to draw with. What that state comes to is read
 * once, and a pipeline is made of it ({@code octo.game.client.OldTypes}).
 */
public final class RenderType$CompositeState {
    /** By what they set; what is not given is as the game had it by default. */
    private final Map<String, RenderStateShard> pieces;
    private final RenderType$OutlineProperty outline;

    private RenderType$CompositeState(Map<String, RenderStateShard> pieces, RenderType$OutlineProperty outline) {
        this.pieces = pieces;
        this.outline = outline;
    }

    public List<RenderStateShard> octo$pieces() {
        return List.copyOf(pieces.values());
    }

    public RenderType$OutlineProperty octo$outline() {
        return outline;
    }

    public static CompositeStateBuilder builder() {
        return new CompositeStateBuilder();
    }

    @Override
    public String toString() {
        return "CompositeState[" + pieces.values() + ", outlineProperty=" + outline + "]";
    }

    public static class CompositeStateBuilder {
        private final Map<String, RenderStateShard> pieces = new LinkedHashMap<>();

        CompositeStateBuilder() {
        }

        private CompositeStateBuilder with(String what, RenderStateShard piece) {
            if (piece != null) {
                pieces.put(what, piece);
            }

            return this;
        }

        public CompositeStateBuilder setTextureState(RenderStateShard.EmptyTextureStateShard piece) {
            return with("texture", piece);
        }

        public CompositeStateBuilder setShaderState(RenderStateShard.ShaderStateShard piece) {
            return with("shader", piece);
        }

        public CompositeStateBuilder setTransparencyState(RenderStateShard.TransparencyStateShard piece) {
            return with("transparency", piece);
        }

        public CompositeStateBuilder setDepthTestState(RenderStateShard.DepthTestStateShard piece) {
            return with("depth", piece);
        }

        public CompositeStateBuilder setCullState(RenderStateShard.CullStateShard piece) {
            return with("cull", piece);
        }

        public CompositeStateBuilder setLightmapState(RenderStateShard.LightmapStateShard piece) {
            return with("lightmap", piece);
        }

        public CompositeStateBuilder setOverlayState(RenderStateShard.OverlayStateShard piece) {
            return with("overlay", piece);
        }

        public CompositeStateBuilder setLayeringState(RenderStateShard.LayeringStateShard piece) {
            return with("layering", piece);
        }

        public CompositeStateBuilder setOutputState(RenderStateShard.OutputStateShard piece) {
            return with("output", piece);
        }

        public CompositeStateBuilder setTexturingState(RenderStateShard.TexturingStateShard piece) {
            return with("texturing", piece);
        }

        public CompositeStateBuilder setWriteMaskState(RenderStateShard.WriteMaskStateShard piece) {
            return with("write", piece);
        }

        public CompositeStateBuilder setLineState(RenderStateShard.LineStateShard piece) {
            return with("line", piece);
        }

        public CompositeStateBuilder setColorLogicState(RenderStateShard.ColorLogicStateShard piece) {
            return with("logic", piece);
        }

        public RenderType$CompositeState createCompositeState(boolean outline) {
            return createCompositeState(outline ? RenderType$OutlineProperty.AFFECTS_OUTLINE
                    : RenderType$OutlineProperty.NONE);
        }

        public RenderType$CompositeState createCompositeState(RenderType$OutlineProperty outline) {
            return new RenderType$CompositeState(new LinkedHashMap<>(pieces), outline);
        }
    }
}
