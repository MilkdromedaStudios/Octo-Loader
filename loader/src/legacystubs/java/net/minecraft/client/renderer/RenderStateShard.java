package net.minecraft.client.renderer;

/**
 * Compile-time shape of the pieces a render type was put together from until
 * 1.21.11; at runtime they are the classes added back from the release a mod
 * was built for.
 */
public abstract class RenderStateShard {
    protected final String name = null;

    public native void setupRenderState();

    public static class TransparencyStateShard extends RenderStateShard {
    }

    public static class ShaderStateShard extends RenderStateShard {
    }

    public static class EmptyTextureStateShard extends RenderStateShard {
        public native java.util.Optional<net.minecraft.resources.Identifier> cutoutTexture();
    }

    public static class TexturingStateShard extends RenderStateShard {
    }

    public static class LightmapStateShard extends RenderStateShard {
    }

    public static class OverlayStateShard extends RenderStateShard {
    }

    public static class CullStateShard extends RenderStateShard {
    }

    public static class DepthTestStateShard extends RenderStateShard {
    }

    public static class WriteMaskStateShard extends RenderStateShard {
    }

    public static class LayeringStateShard extends RenderStateShard {
    }

    public static class OutputStateShard extends RenderStateShard {
    }

    public static class LineStateShard extends RenderStateShard {
    }

    public static class ColorLogicStateShard extends RenderStateShard {
    }
}
