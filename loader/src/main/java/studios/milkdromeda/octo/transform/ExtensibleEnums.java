package studios.milkdromeda.octo.transform;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import studios.milkdromeda.octo.bridge.EnumExtensions;

import java.util.List;

/**
 * Adds the constants NeoForge mods give the game's enums ({@link
 * EnumExtensions}), and the {@code getExtensionInfo()} NeoForge reads.
 *
 * <p>FML's launcher adds the latter to every enum mods may extend, and
 * NeoForge's {@code CommonHooks} asks {@code RecipeBookType} for it as it
 * initialises, right after registration. On the unpatched game the method is
 * not there, and the {@code NoSuchMethodError} ended NeoForge's registration
 * before its last steps: entity attributes, spawn placements, the blocks of
 * block entity types, creative tab order, the recipe property sets.
 *
 * <p>The constants are added as the enum's own are: made where its array of
 * them is stored, before anything in the enum reads it.
 */
public final class ExtensibleEnums implements Transformer {
    private static final String INFO = "net/neoforged/fml/common/asm/enumextension/ExtensionInfo";
    private static final String GETTER = "getExtensionInfo";
    private static final String EXTENSIONS = "studios/milkdromeda/octo/bridge/EnumExtensions";

    @Override
    public String name() {
        return "extensible-enums";
    }

    @Override
    public boolean handles(String className, TransformContext context) {
        return className.startsWith("net/minecraft/") || className.startsWith("com/mojang/")
                || !EnumExtensions.of(className).isEmpty();
    }

    @Override
    public byte[] transform(String className, byte[] bytes, TransformContext context) {
        ClassReader reader = new ClassReader(bytes);

        if ((reader.getAccess() & Opcodes.ACC_ENUM) == 0 || !"java/lang/Enum".equals(reader.getSuperName())) {
            return bytes;
        }

        boolean[] has = { false };
        String[] found = { null, null };
        List<EnumExtensions.Extension> added = EnumExtensions.of(className);
        String array = "[L" + className + ";";
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.FieldVisitor visitField(int access, String name, String descriptor,
                    String signature, Object value) {
                // $VALUES, or what an obfuscator made of it.
                if ((access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)
                        && descriptor.equals(array) && (found[0] == null || name.equals("$VALUES"))) {
                    found[0] = name;
                }

                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                has[0] |= name.equals(GETTER) && descriptor.equals("()L" + INFO + ";");

                if (name.equals("<init>")) {
                    found[1] = closer(descriptor, found[1], added);
                }

                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        // One whose constants have bodies has no constant without.
        boolean extend = !added.isEmpty() && found[0] != null && found[1] != null
                && (reader.getAccess() & Opcodes.ACC_ABSTRACT) == 0;

        if (has[0] && !extend) {
            return bytes;
        }

        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public org.objectweb.asm.FieldVisitor visitField(int access, String name, String descriptor,
                    String signature, Object value) {
                // Only the initialiser itself may write a final one.
                return super.visitField(extend && name.equals(found[0]) ? access & ~Opcodes.ACC_FINAL : access, name,
                        descriptor, signature, value);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                MethodVisitor out = super.visitMethod(access, name, descriptor, signature, exceptions);

                if (!extend || !name.equals("<clinit>")) {
                    return out;
                }

                return new MethodVisitor(Opcodes.ASM9, out) {
                    private boolean done;

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        super.visitFieldInsn(opcode, owner, name, descriptor);

                        if (!done && opcode == Opcodes.PUTSTATIC && owner.equals(className)
                                && name.equals(found[0])) {
                            done = true;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, className, "octo$extend", "()V", false);
                        }
                    }
                };
            }

            @Override
            public void visitEnd() {
                if (!has[0]) {
                    MethodVisitor method = cv.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, GETTER,
                            "()L" + INFO + ";", null, null);
                    method.visitCode();
                    method.visitLdcInsn(Type.getObjectType(className));
                    method.visitLdcInsn(extend ? added.size() : 0);
                    method.visitMethodInsn(Opcodes.INVOKESTATIC, INFO, "of", "(Ljava/lang/Class;I)L" + INFO + ";",
                            false);
                    method.visitInsn(Opcodes.ARETURN);
                    method.visitMaxs(0, 0);
                    method.visitEnd();
                }

                if (extend) {
                    extend(cv, className, found[0], found[1], added);
                }

                super.visitEnd();
            }
        }, 0);

        return writer.toByteArray();
    }

    /** The constructor the mods' constants are made with: the one they name, or the longest there is. */
    private static String closer(String descriptor, String known, List<EnumExtensions.Extension> added) {
        String own = "(" + descriptor.substring("(Ljava/lang/String;I".length());

        if (known == null || added.stream().anyMatch(extension -> extension.constructor().equals(own))) {
            return descriptor;
        }

        String before = "(" + known.substring("(Ljava/lang/String;I".length());
        return added.stream().anyMatch(extension -> extension.constructor().equals(before))
                || Type.getArgumentTypes(known).length >= Type.getArgumentTypes(descriptor).length ? known : descriptor;
    }

    private static void extend(ClassVisitor out, String className, String values, String constructor,
            List<EnumExtensions.Extension> added) {
        String array = "[L" + className + ";";
        Type[] all = Type.getArgumentTypes(constructor);
        Type[] own = java.util.Arrays.copyOfRange(all, 2, all.length);
        String told = Type.getMethodDescriptor(Type.VOID_TYPE, own);

        for (EnumExtensions.Extension extension : added) {
            out.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_ENUM, extension.name(),
                    "L" + className + ";", null, null).visitEnd();
        }

        MethodVisitor method = out.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                "octo$extend", "()V", null, null);
        method.visitCode();

        for (int i = 0; i < added.size(); i++) {
            // What it is made with, before the number it gets is taken.
            method.visitLdcInsn(Type.getObjectType(className));
            method.visitLdcInsn(i);
            method.visitFieldInsn(Opcodes.GETSTATIC, className, values, array);
            method.visitInsn(Opcodes.ARRAYLENGTH);
            method.visitLdcInsn(told);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, EXTENSIONS, "arguments",
                    "(Ljava/lang/Class;IILjava/lang/String;)[Ljava/lang/Object;", false);
            method.visitVarInsn(Opcodes.ASTORE, 0);

            method.visitTypeInsn(Opcodes.NEW, className);
            method.visitInsn(Opcodes.DUP);
            method.visitLdcInsn(added.get(i).name());
            method.visitFieldInsn(Opcodes.GETSTATIC, className, values, array);
            method.visitInsn(Opcodes.ARRAYLENGTH);

            for (int j = 0; j < own.length; j++) {
                method.visitVarInsn(Opcodes.ALOAD, 0);
                method.visitLdcInsn(j);
                method.visitInsn(Opcodes.AALOAD);
                unbox(method, own[j]);
            }

            method.visitMethodInsn(Opcodes.INVOKESPECIAL, className, "<init>", constructor, false);
            method.visitVarInsn(Opcodes.ASTORE, 1);
            method.visitVarInsn(Opcodes.ALOAD, 1);
            method.visitFieldInsn(Opcodes.PUTSTATIC, className, added.get(i).name(), "L" + className + ";");

            method.visitFieldInsn(Opcodes.GETSTATIC, className, values, array);
            method.visitFieldInsn(Opcodes.GETSTATIC, className, values, array);
            method.visitInsn(Opcodes.ARRAYLENGTH);
            method.visitInsn(Opcodes.ICONST_1);
            method.visitInsn(Opcodes.IADD);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Arrays", "copyOf",
                    "([Ljava/lang/Object;I)[Ljava/lang/Object;", false);
            method.visitTypeInsn(Opcodes.CHECKCAST, array);
            method.visitVarInsn(Opcodes.ASTORE, 2);
            method.visitVarInsn(Opcodes.ALOAD, 2);
            method.visitVarInsn(Opcodes.ALOAD, 2);
            method.visitInsn(Opcodes.ARRAYLENGTH);
            method.visitInsn(Opcodes.ICONST_1);
            method.visitInsn(Opcodes.ISUB);
            method.visitVarInsn(Opcodes.ALOAD, 1);
            method.visitInsn(Opcodes.AASTORE);
            method.visitVarInsn(Opcodes.ALOAD, 2);
            method.visitFieldInsn(Opcodes.PUTSTATIC, className, values, array);
            method.visitVarInsn(Opcodes.ALOAD, 1);
            method.visitLdcInsn(i);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, EXTENSIONS, "made", "(Ljava/lang/Enum;I)V", false);
        }

        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
    }

    private static void unbox(MethodVisitor method, Type type) {
        String boxed = switch (type.getSort()) {
            case Type.BOOLEAN -> "java/lang/Boolean";
            case Type.CHAR -> "java/lang/Character";
            case Type.BYTE -> "java/lang/Byte";
            case Type.SHORT -> "java/lang/Short";
            case Type.INT -> "java/lang/Integer";
            case Type.LONG -> "java/lang/Long";
            case Type.FLOAT -> "java/lang/Float";
            case Type.DOUBLE -> "java/lang/Double";
            default -> null;
        };
        method.visitTypeInsn(Opcodes.CHECKCAST, boxed == null ? type.getInternalName() : boxed);

        if (boxed != null) {
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, boxed, type.getClassName() + "Value",
                    "()" + type.getDescriptor(), false);
        }
    }
}
