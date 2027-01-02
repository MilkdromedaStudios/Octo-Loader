package octo.game.level;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import studios.milkdromeda.octo.transform.bridge.Overridden;

/** A mod's structure processor, which answered its type where the game asks for its codec. */
@Overridden("net/minecraft/world/level/levelgen/structure/templatesystem/StructureProcessor")
public interface ProcessorOfType {
    StructureProcessorType getType();

    static MapCodec<?> codec(ProcessorOfType processor) {
        return TypeCodec.of(processor.getType());
    }
}
