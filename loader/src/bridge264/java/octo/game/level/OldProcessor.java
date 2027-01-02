package octo.game.level;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's structure processor, which was shown the block as the structure has it beside the one being placed. */
@Overridden("net/minecraft/world/level/levelgen/structure/templatesystem/StructureProcessor")
public interface OldProcessor {
    StructureBlockInfo processBlock(LevelReader level, BlockPos position, BlockPos reference, StructureBlockInfo raw,
            StructureBlockInfo placed, StructurePlaceSettings settings);

    static StructureBlockInfo processBlock(OldProcessor processor, LevelReader level, BlockPos position,
            BlockPos reference, BlockPos inTemplate, StructureBlockInfo placed, StructurePlaceSettings settings) {
        return processor.processBlock(level, position, reference,
                new StructureBlockInfo(inTemplate, placed.state(), placed.nbt()), placed, settings);
    }
}
