package octo.game.world;

import com.google.common.collect.MapMaker;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import octo.game.Hidden;
import octo.game.data.Access;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What NeoForge's mods attach to entities, block entities and levels, saved
 * with them. NeoForge's patches to the game do it; without them a player's
 * Aether, its eternal day and every cart coupling were forgotten at each start.
 *
 * <p>What a mod that is not there attached, or what cannot be read, goes back
 * into the save as it was.
 */
public final class Attachments {
    private static final OctoLog LOG = OctoLog.of(Attachments.class);
    private static final String NEOFORGE = "net.neoforged.neoforge.";
    private static final String HOLDER = NEOFORGE + "attachment.AttachmentHolder";
    private static final String KEY = "neoforge:attachments";
    private static final Map<Object, CompoundTag> UNREAD = new MapMaker().weakKeys().makeMap();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    /** {@code AttachmentHolder}, for the classes that are one. */
    private static final ClassValue<Class<?>> HOLDERS = new ClassValue<>() {
        @Override
        protected Class<?> computeValue(Class<?> type) {
            Class<?> at = type;

            while (at != null && !at.getName().equals(HOLDER)) {
                at = at.getSuperclass();
            }

            return at;
        }
    };

    private Attachments() {
    }

    /** Only with NeoForge's API there, which has the game's own be one. */
    private static boolean holds(Object it) {
        return HOLDERS.get(it.getClass()) != null;
    }

    @Asks("net/minecraft/world/entity/Entity.saveWithoutId(Lnet/minecraft/world/level/storage/ValueOutput;)V")
    public static Object save(Entity entity, ValueOutput output) {
        if (holds(entity)) {
            store(entity, entity.registryAccess(), output);
        }

        return null;
    }

    @Asks("net/minecraft/world/entity/Entity.load(Lnet/minecraft/world/level/storage/ValueInput;)V")
    public static Object load(Entity entity, ValueInput input) {
        if (holds(entity)) {
            input.read(KEY, CompoundTag.CODEC).ifPresent(tag -> read(entity, entity.registryAccess(), tag));
        }

        return null;
    }

    @Asks("net/minecraft/world/level/block/entity/BlockEntity.saveAdditional("
            + "Lnet/minecraft/world/level/storage/ValueOutput;)V")
    public static Object save(BlockEntity machine, ValueOutput output) {
        if (holds(machine)) {
            store(machine, Access.lookup(), output);
        }

        return null;
    }

    @Asks("net/minecraft/world/level/block/entity/BlockEntity.loadAdditional("
            + "Lnet/minecraft/world/level/storage/ValueInput;)V")
    public static Object load(BlockEntity machine, ValueInput input) {
        if (holds(machine)) {
            input.read(KEY, CompoundTag.CODEC).ifPresent(tag -> read(machine, Access.lookup(), tag));
        }

        return null;
    }

    /** Reads what is attached to a level, and has it saved from now on. Called before mods hear of the level. */
    public static void level(Object level) {
        if (level instanceof ServerLevel server && holds(server)) {
            server.getDataStorage().computeIfAbsent(OnLevel.TYPE).open(server);
        }
    }

    /** In the file NeoForge has it in, as NeoForge writes it. */
    private static final class OnLevel extends SavedData {
        private static final SavedDataType<OnLevel> TYPE = new SavedDataType<>(
                Identifier.fromNamespaceAndPath("neoforge", "data_attachments"), () -> new OnLevel(new CompoundTag()),
                CompoundTag.CODEC.xmap(OnLevel::new, OnLevel::written), DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

        private CompoundTag read;
        private ServerLevel level;

        private OnLevel(CompoundTag read) {
            this.read = read;
        }

        private void open(ServerLevel of) {
            Attachments.read(of, of.registryAccess(), this.read);
            this.level = of;
        }

        private CompoundTag written() {
            return this.level == null ? this.read : write(this.level, this.level.registryAccess());
        }

        /** Whatever is attached can change without saying so. */
        @Override
        public boolean isDirty() {
            if (this.level == null) {
                return false;
            }

            CompoundTag now = written();
            boolean changed = !now.equals(this.read);
            this.read = now;
            return changed;
        }
    }

    private static void store(Object holder, HolderLookup.Provider registries, ValueOutput output) {
        CompoundTag all = write(holder, registries);

        if (!all.isEmpty()) {
            output.store(KEY, CompoundTag.CODEC, all);
        }
    }

    private static CompoundTag write(Object holder, HolderLookup.Provider registries) {
        Class<?> owner = HOLDERS.get(holder.getClass());
        CompoundTag unread = UNREAD.get(holder);
        CompoundTag all = unread == null ? new CompoundTag() : unread.copy();
        Map<?, ?> attached = owner == null ? null : Hidden.read(owner, "attachments", holder);

        if (attached == null || attached.isEmpty()) {
            return all;
        }

        for (Map.Entry<?, ?> entry : Map.copyOf(attached).entrySet()) {
            Object type = entry.getKey();
            Object serializer = Hidden.read(type.getClass(), "serializer", type);
            Identifier id = serializer == null ? null : types().getKey(type);

            if (id == null) {
                continue;
            }

            try {
                Tag written = write(serializer, entry.getValue(), registries);

                if (written != null) {
                    all.put(id.toString(), written);
                }
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                report(id, "saved", e);
            }
        }

        return all;
    }

    private static Tag write(Object serializer, Object value, HolderLookup.Provider registries) throws Throwable {
        Method now = method(serializer.getClass(), "write", Object.class, ValueOutput.class);

        if (now != null) {
            TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
            return (boolean) call(now, serializer, value, output) ? output.buildResult() : null;
        }

        // Before 1.21.6 it was given the registries, and answered with the tag.
        Method then = method(serializer.getClass(), "write", Object.class, HolderLookup.Provider.class);
        return then == null ? null : (Tag) call(then, serializer, value, registries);
    }

    private static void read(Object holder, HolderLookup.Provider registries, CompoundTag all) {
        Class<?> owner = HOLDERS.get(holder.getClass());
        CompoundTag unread = new CompoundTag();

        all.forEach((name, tag) -> {
            Identifier id = Identifier.tryParse(name);
            Object type = owner == null || id == null ? null : types().getOptional(id).orElse(null);
            Object serializer = type == null ? null : Hidden.read(type.getClass(), "serializer", type);

            try {
                Object value = serializer == null ? null : read(serializer, holder, tag, registries);

                if (value != null) {
                    Map<Object, Object> attached = Hidden.call(owner, "getAttachmentMap", holder);
                    attached.put(type, value);
                    return;
                }
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                report(id, "read", e);
            }

            unread.put(name, tag.copy());
        });

        if (unread.isEmpty()) {
            UNREAD.remove(holder);
        } else {
            UNREAD.put(holder, unread);
        }
    }

    private static Object read(Object serializer, Object holder, Tag tag, HolderLookup.Provider registries)
            throws Throwable {
        Method now = null;
        Method then = null;

        for (Method method : serializer.getClass().getMethods()) {
            Class<?>[] takes = method.getParameterTypes();

            if (method.getName().equals("read") && takes.length == 2 && takes[1] == ValueInput.class
                    && !java.lang.reflect.Modifier.isAbstract(method.getModifiers())) {
                now = method;
            } else if (method.getName().equals("read") && takes.length == 3 && takes[1].isInstance(tag)
                    && takes[2] == HolderLookup.Provider.class) {
                then = method;
            }
        }

        if (now == null) {
            return then == null ? null : call(then, serializer, holder, tag, registries);
        }

        CompoundTag map;

        if (tag instanceof CompoundTag compound) {
            map = compound;
        } else {
            // What was not a map was written as it was, and is in one now.
            map = new CompoundTag();
            map.put("value", tag);
        }

        return call(now, serializer, holder, TagValueInput.create(ProblemReporter.DISCARDING, registries, map));
    }

    private static Method method(Class<?> owner, String name, Class<?>... takes) {
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && java.util.Arrays.equals(method.getParameterTypes(), takes)
                    && !java.lang.reflect.Modifier.isAbstract(method.getModifiers())) {
                return method;
            }
        }

        return null;
    }

    private static Object call(Method method, Object of, Object... values) throws Throwable {
        try {
            method.setAccessible(true);
            return method.invoke(of, values);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @SuppressWarnings("unchecked")
    private static Registry<Object> types() {
        try {
            return (Registry<Object>) Class.forName(NEOFORGE + "registries.NeoForgeRegistries", true,
                    Attachments.class.getClassLoader()).getField("ATTACHMENT_TYPES").get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void report(Identifier id, String what, Throwable e) {
        if (REPORTED.add(id + what)) {
            LOG.warn("what {} attached could not be {}: {}", id, what, Failures.describe(e));
            LOG.debug("{}", id, e);
        }
    }
}
