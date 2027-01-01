package studios.milkdromeda.octo.transform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import studios.milkdromeda.octo.util.OctoLog;

/**
 * Keeps an older mod's own OpenGL calls from ending the game where no OpenGL
 * context is current.
 *
 * <p>Until 26.x a screen was drawn by issuing OpenGL calls as it went, and
 * mods did so themselves: catnip copies the frame buffer behind its config
 * screen with {@code glBlitFramebuffer}. 26.x collects a screen first and
 * draws it later, and while it collects no context is current. LWJGL answers
 * a call made then by aborting the JVM — no exception, no crash report, the
 * game simply gone — the moment a player opened Create's config.
 *
 * <p>So a translated mod's direct call into the GL bindings or the game's GL
 * state manager goes through a method of its own class that makes it only
 * when a context is current, and otherwise answers as a skipped call does —
 * nothing, zero, false or null — said once in the log.
 *
 * <p>Past 26.3 the state such calls set is kept for what old code draws next
 * ({@code octo.game.client.OldState}), and those that only set it go there.
 */
public final class GlContextGuard implements Transformer {
    private static final OctoLog LOG = OctoLog.of(GlContextGuard.class);
    private static final String REPORT = "studios/milkdromeda/octo/transform/GlContextGuard";
    private static final ByteScan NAMES_GL = new ByteScan(List.of("org/lwjgl/opengl/", "GlStateManager"));
    private static final java.util.Set<String> REPORTED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final String STATE = "octo/game/client/OldState";
    private static final String MANAGER = "com/mojang/blaze3d/platform/GlStateManager";
    /** What sets state only, by who is asked for it. */
    private static final Set<String> SETS_STATE = Set.of("glEnable", "glDisable", "glFrontFace", "glCullFace",
            "glDepthMask", "glDepthFunc", "glBlendFunc", "glBlendFuncSeparate", "glColorMask");
    private static final Set<String> MANAGED = Set.of(
            "_activeTexture", "_bindTexture", "_blendEquation", "_blendFunc", "_blendFuncSeparate", "_clear",
            "_clearColor", "_clearDepth", "_colorMask", "_depthFunc", "_depthMask", "_disableBlend",
            "_disableColorLogicOp", "_disableCull", "_disableDepthTest", "_disablePolygonOffset",
            "_disableScissorTest", "_enableBlend", "_enableColorLogicOp", "_enableCull", "_enableDepthTest",
            "_enablePolygonOffset", "_enableScissorTest", "_getError", "_glBindBuffer", "_glBindFramebuffer",
            "_glBindVertexArray", "_glUseProgram", "_logicOp", "_pixelStore", "_polygonOffset", "_scissorBox",
            "_texParameter", "_viewport");

    /** Whether the state is kept for old drawing, rather than OpenGL's own. */
    private final boolean kept;

    public GlContextGuard(boolean kept) {
        this.kept = kept;
    }

    @Override
    public String name() {
        return "gl-context-guard";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return context.mod() != null && context.mod().isFromAnotherVersion();
    }

    static boolean isGl(String owner) {
        return owner.startsWith("org/lwjgl/opengl/") || owner.endsWith("/GlStateManager");
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        if (!NAMES_GL.matches(bytes)) {
            return bytes;
        }

        ClassReader reader = new ClassReader(bytes);

        // An interface's default methods call GL too (catnip's stencils); an
        // interface can hold the guard where it may have private methods.
        boolean isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
        int version = reader.readUnsignedShort(6);

        if (isInterface && version < Opcodes.V9) {
            return bytes;
        }

        // One guarded method per GL method called, keyed by owner, name and descriptor.
        Map<String, String[]> guarded = new LinkedHashMap<>();
        boolean[] rerouted = { false };
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
                return new MethodVisitor(Opcodes.ASM9, next) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method, String methodDescriptor,
                            boolean onInterface) {
                        if (opcode != Opcodes.INVOKESTATIC || !isGl(owner)) {
                            super.visitMethodInsn(opcode, owner, method, methodDescriptor, onInterface);
                            return;
                        }

                        if (kept && (owner.endsWith("/GlStateManager") ? MANAGED : SETS_STATE).contains(method)) {
                            kept(owner.endsWith("/GlStateManager") ? MANAGER : STATE, method, methodDescriptor);
                            return;
                        }

                        String key = owner + "." + method + methodDescriptor;
                        String[] guard = guarded.computeIfAbsent(key, k -> new String[] {
                                "octo$gl$" + guarded.size(), owner, method, methodDescriptor,
                                String.valueOf(onInterface) });
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, className, guard[0], methodDescriptor,
                                isInterface);
                    }

                    private void kept(String by, String method, String methodDescriptor) {
                        rerouted[0] = true;
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, by, method, methodDescriptor, false);
                    }
                };
            }

            @Override
            public void visitEnd() {
                for (String[] guard : guarded.values()) {
                    writeGuard(cv, guard[0], guard[1], guard[2], guard[3], Boolean.parseBoolean(guard[4]));
                }

                super.visitEnd();
            }
        }, 0);

        if (guarded.isEmpty() && !rerouted[0]) {
            return bytes;
        }

        LOG.debug("{} makes its OpenGL calls only where a context is current", className.replace('/', '.'));
        return writer.toByteArray();
    }

    private static void writeGuard(ClassVisitor writer, String name, String owner, String method, String descriptor,
            boolean onInterface) {
        MethodVisitor guard = writer.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, name,
                descriptor, null, null);
        guard.visitCode();
        Label skipped = new Label();
        guard.visitMethodInsn(Opcodes.INVOKESTATIC, REPORT, "hasContext", "()Z", false);
        guard.visitJumpInsn(Opcodes.IFEQ, skipped);

        Type[] parameters = Type.getArgumentTypes(descriptor);
        List<Integer> slots = new ArrayList<>();

        for (int i = 0, slot = 0; i < parameters.length; i++) {
            slots.add(slot);
            guard.visitVarInsn(parameters[i].getOpcode(Opcodes.ILOAD), slot);
            slot += parameters[i].getSize();
        }

        guard.visitMethodInsn(Opcodes.INVOKESTATIC, owner, method, descriptor, onInterface);
        Type returned = Type.getReturnType(descriptor);
        guard.visitInsn(returned.getOpcode(Opcodes.IRETURN));

        guard.visitLabel(skipped);
        guard.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
        guard.visitLdcInsn(owner.substring(owner.lastIndexOf('/') + 1) + "." + method);
        guard.visitMethodInsn(Opcodes.INVOKESTATIC, REPORT, "skipped", "(Ljava/lang/String;)V", false);

        switch (returned.getSort()) {
            case Type.VOID -> {
            }
            case Type.LONG -> guard.visitInsn(Opcodes.LCONST_0);
            case Type.FLOAT -> guard.visitInsn(Opcodes.FCONST_0);
            case Type.DOUBLE -> guard.visitInsn(Opcodes.DCONST_0);
            case Type.OBJECT, Type.ARRAY -> guard.visitInsn(Opcodes.ACONST_NULL);
            default -> guard.visitInsn(Opcodes.ICONST_0);
        }

        guard.visitInsn(returned.getOpcode(Opcodes.IRETURN));
        guard.visitMaxs(0, 0);
        guard.visitEnd();
    }

    private static volatile java.lang.invoke.MethodHandle capabilities;
    /** Set once LWJGL's GL class could not be found at all: then nothing is ever skipped. */
    private static volatile boolean unknowable;

    /**
     * Whether this thread may call OpenGL. Only a definite "no" skips a call:
     * LWJGL saying there are no capabilities for this thread. Anything Octo
     * cannot tell — LWJGL not where it looked — lets every call through, as
     * if this guard were not there, rather than silence a mod's drawing.
     */
    public static boolean hasContext() {
        if (unknowable) {
            return true;
        }

        java.lang.invoke.MethodHandle handle = capabilities;

        if (handle == null) {
            handle = findCapabilities();

            if (handle == null) {
                unknowable = true;
                return true;
            }

            capabilities = handle;
        }

        try {
            return handle.invoke() != null;
        } catch (IllegalStateException e) {
            // LWJGL's own answer: no context was made current on this thread.
            return false;
        } catch (Throwable e) {
            return true;
        }
    }

    private static java.lang.invoke.MethodHandle findCapabilities() {
        for (ClassLoader loader : new ClassLoader[] { Thread.currentThread().getContextClassLoader(),
                GlContextGuard.class.getClassLoader(), ClassLoader.getSystemClassLoader() }) {
            try {
                Class<?> gl = Class.forName("org.lwjgl.opengl.GL", false, loader);
                return java.lang.invoke.MethodHandles.publicLookup().findStatic(gl, "getCapabilities",
                        java.lang.invoke.MethodType.methodType(Class.forName("org.lwjgl.opengl.GLCapabilities", false,
                                gl.getClassLoader())));
            } catch (Throwable e) {
                // The next loader.
            }
        }

        return null;
    }

    /** Said once per GL method: a mod drew with OpenGL where 26.x had no context for it. */
    public static void skipped(String call) {
        if (REPORTED.add(call)) {
            LOG.warn("a mod called OpenGL ({}) while no context was current, as 26.x collects screens before "
                    + "drawing them; the call was skipped", call);
        }
    }
}
