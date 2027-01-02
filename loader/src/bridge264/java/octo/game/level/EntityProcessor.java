package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureEntityInfo;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A structure processor with a say in the structure's entities, which is NeoForge's and Forge's. */
@Overridden("net/minecraft/world/level/levelgen/structure/templatesystem/StructureProcessor")
public interface EntityProcessor {
    StructureEntityInfo processEntity(LevelReader level, BlockPos position, StructureEntityInfo raw,
            StructureEntityInfo placed, StructurePlaceSettings settings, StructureTemplate template);
}
