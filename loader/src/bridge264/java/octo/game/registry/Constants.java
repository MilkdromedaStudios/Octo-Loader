package octo.game.registry;

import com.mojang.serialization.Codec;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Supplies;

/** Constants called something else since, or left out, by what they were. */
public final class Constants {
    private static final String PATH = "net/minecraft/world/level/pathfinder/PathType.";

    private Constants() {
    }

    @Instead(value = PATH + "DANGER_FIRE", kind = Instead.Kind.READ)
    public static PathType nearFire() {
        return PathType.FIRE_IN_NEIGHBOR;
    }

    @Instead(value = PATH + "DAMAGE_FIRE", kind = Instead.Kind.READ)
    public static PathType fire() {
        return PathType.FIRE;
    }

    @Instead(value = PATH + "DANGER_OTHER", kind = Instead.Kind.READ)
    public static PathType nearHarm() {
        return PathType.DAMAGING_IN_NEIGHBOR;
    }

    @Instead(value = PATH + "DAMAGE_OTHER", kind = Instead.Kind.READ)
    public static PathType harm() {
        return PathType.DAMAGING;
    }

    @Instead(value = PATH + "DANGER_POWDER_SNOW", kind = Instead.Kind.READ)
    public static PathType nearPowderSnow() {
        return PathType.ON_TOP_OF_POWDER_SNOW;
    }

    @Instead(value = "net/minecraft/world/phys/AABB.INFINITE", kind = Instead.Kind.READ)
    public static AABB everywhere() {
        return new AABB(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
                Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    /** One boat was every wood's. */
    @Instead(value = "net/minecraft/world/entity/EntityType.CHEST_BOAT", kind = Instead.Kind.READ)
    public static EntityType<?> chestBoat() {
        return EntityTypes.OAK_CHEST_BOAT;
    }

    @Instead(value = "net/minecraft/world/entity/EntityType.BOAT", kind = Instead.Kind.READ)
    public static EntityType<?> boat() {
        return EntityTypes.OAK_BOAT;
    }

    @Instead(value = "net/minecraft/world/level/storage/loot/BuiltInLootTables.EMPTY", kind = Instead.Kind.READ)
    public static ResourceKey<LootTable> noLoot() {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace("empty"));
    }

    @Instead("net/minecraft/core/registries/codec/RegistryCodecs.homogeneousList")
    public static <E> Codec<HolderSet<E>> entries(ResourceKey<? extends Registry<E>> registry) {
        return RegistryCodecs.holderSet(registry);
    }

    @Instead("net/minecraft/core/registries/codec/RegistryCodecs.homogeneousList")
    public static <E> Codec<HolderSet<E>> entries(ResourceKey<? extends Registry<E>> registry, boolean list) {
        return RegistryCodecs.holderSet(registry, list);
    }

    /** What farmland goes back to when it is trodden on, which it was never told. */
    @Supplies("net/minecraft/world/level/block/FarmlandBlock")
    public static Block underFarmland() {
        return Blocks.DIRT;
    }

    @Supplies("net/minecraft/world/level/block/PathBlock")
    public static Block underPath() {
        return Blocks.DIRT;
    }

    @Supplies("net/minecraft/world/level/block/SpreadingSnowyBlock")
    public static ResourceKey<Block> underGrass() {
        return Blocks.DIRT.builtInRegistryHolder().key();
    }
}
