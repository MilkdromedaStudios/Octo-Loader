package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** The same for the form NeoForge and Forge give it, which is told the structure too, when that is known. */
@Overridden("net/minecraft/world/level/levelgen/structure/templatesystem/StructureProcessor")
public interface NeoProcessor {
    StructureBlockInfo process(LevelReader level, BlockPos position, BlockPos reference, StructureBlockInfo raw,
            StructureBlockInfo placed, StructurePlaceSettings settings, StructureTemplate template);

    static StructureBlockInfo processBlock(NeoProcessor processor, LevelReader level, BlockPos position,
            BlockPos reference, BlockPos inTemplate, StructureBlockInfo placed, StructurePlaceSettings settings) {
        return processor.process(level, position, reference,
                new StructureBlockInfo(inTemplate, placed.state(), placed.nbt()), placed, settings, null);
    }
}
