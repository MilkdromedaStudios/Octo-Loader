package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.ProtectedBlockProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureEntityInfo;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** What mods do to structures as they are placed. */
public final class Structures {
    private static final String PROCESSOR =
            "net/minecraft/world/level/levelgen/structure/templatesystem/StructureProcessor.";
    private static final String TEMPLATE =
            "net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";

    /** How the structure being placed on this thread is, for its entities, which are not told. */
    private static final ThreadLocal<StructurePlaceSettings> SETTINGS = new ThreadLocal<>();

    private Structures() {
    }

    @Asks(TEMPLATE + ".placeInWorld(Lnet/minecraft/world/level/ServerLevelAccessor;" + POS + POS
            + "Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructurePlaceSettings;"
            + "Lnet/minecraft/util/RandomSource;I)Z")
    public static Boolean placing(StructureTemplate template, ServerLevelAccessor level, BlockPos position,
            BlockPos reference, StructurePlaceSettings settings, RandomSource random, int update) {
        SETTINGS.set(settings);
        return null;
    }

    /** Places the entities itself when a mod's processor has a say in them. */
    @Asks(TEMPLATE + ".placeEntities(Lnet/minecraft/world/level/ServerLevelAccessor;" + POS
            + "Lnet/minecraft/world/level/block/Mirror;Lnet/minecraft/world/level/block/Rotation;" + POS
            + "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;ZLnet/minecraft/util/ProblemReporter;)V")
    public static Boolean entities(StructureTemplate template, ServerLevelAccessor level, BlockPos position,
            Mirror mirror, Rotation rotation, BlockPos pivot, BoundingBox bounds, boolean finalize,
            ProblemReporter problems) {
        StructurePlaceSettings settings = SETTINGS.get();
        SETTINGS.remove();

        if (settings == null) {
            return null;
        }

        List<EntityProcessor> processors = new ArrayList<>();

        for (StructureProcessor processor : settings.getProcessors()) {
            if (processor instanceof EntityProcessor mods) {
                processors.add(mods);
            }
        }

        if (processors.isEmpty()) {
            return null;
        }

        for (StructureEntityInfo raw : Hidden.<List<StructureEntityInfo>>read(StructureTemplate.class,
                "entityInfoList", template)) {
            Vec3 pos = StructureTemplate.transform(raw.pos, mirror, rotation, pivot).add(Vec3.atLowerCornerOf(position));
            StructureEntityInfo info = new StructureEntityInfo(pos,
                    StructureTemplate.transform(raw.blockPos, mirror, rotation, pivot).offset(position),
                    raw.nbt.copy());

            for (EntityProcessor processor : processors) {
                info = info == null ? null : processor.processEntity(level, position, raw, info, settings, template);
            }

            if (info != null && (bounds == null || bounds.isInside(info.blockPos))) {
                place(level, info, mirror, rotation, finalize, problems);
            }
        }

        return true;
    }

    private static void place(ServerLevelAccessor level, StructureEntityInfo info, Mirror mirror, Rotation rotation,
            boolean finalize, ProblemReporter problems) {
        CompoundTag tag = info.nbt.copy();
        ListTag at = new ListTag();
        at.add(DoubleTag.valueOf(info.pos.x));
        at.add(DoubleTag.valueOf(info.pos.y));
        at.add(DoubleTag.valueOf(info.pos.z));
        tag.put("Pos", at);
        tag.remove("UUID");

        if (tag.contains("block_pos")) {
            tag.store("block_pos", BlockPos.CODEC, info.blockPos);
        }

        Optional<Entity> made = Hidden.call(StructureTemplate.class, "createEntityIgnoreException", null, problems,
                level, tag);
        made.ifPresent(entity -> {
            float turned = entity.rotate(rotation) + entity.mirror(mirror) - entity.getYRot();
            entity.snapTo(info.pos.x, info.pos.y, info.pos.z, turned, entity.getXRot());
            entity.setYBodyRot(turned);
            entity.setYHeadRot(turned);

            if (finalize && entity instanceof Mob mob) {
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(info.pos)),
                        EntitySpawnReason.STRUCTURE, null);
            }

            level.addFreshEntityWithPassengers(entity);
        });
    }

    @Instead(value = PROCESSOR + "processEntity", kind = Instead.Kind.SUPER)
    public static StructureEntityInfo entity(StructureProcessor processor, LevelReader level, BlockPos position,
            StructureEntityInfo raw, StructureEntityInfo placed, StructurePlaceSettings settings,
            StructureTemplate template) {
        return placed;
    }

    @Instead(value = PROCESSOR + "process", kind = Instead.Kind.SUPER)
    public static StructureBlockInfo block(StructureProcessor processor, LevelReader level, BlockPos position,
            BlockPos reference, StructureBlockInfo raw, StructureBlockInfo placed, StructurePlaceSettings settings,
            StructureTemplate template) {
        return block(processor, level, position, reference, raw, placed, settings);
    }

    @Instead(value = PROCESSOR + "processBlock", kind = Instead.Kind.SUPER)
    public static StructureBlockInfo block(StructureProcessor processor, LevelReader level, BlockPos position,
            BlockPos reference, StructureBlockInfo raw, StructureBlockInfo placed, StructurePlaceSettings settings) {
        return placed;
    }

    @Instead(TEMPLATE + ".transformedVec3d")
    public static Vec3 transformed(StructurePlaceSettings settings, Vec3 pos) {
        return StructureTemplate.transform(pos, settings.getMirror(), settings.getRotation(),
                settings.getRotationPivot());
    }

    @Instead("net/minecraft/world/level/levelgen/structure/templatesystem/ProtectedBlockProcessor.<init>")
    public static ProtectedBlockProcessor guarding(TagKey<Block> blocks) {
        return new ProtectedBlockProcessor(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOrThrow(blocks));
    }
}
