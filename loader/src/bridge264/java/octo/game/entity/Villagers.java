package octo.game.entity;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerDataHolder;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.level.biome.Biome;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Locale;

/**
 * What a villager does and where it is from, which were the things themselves
 * until 1.21.5 and are their keys and holders now.
 */
public final class Villagers {
    private static final String NPC = "net/minecraft/world/entity/npc/villager/";

    private Villagers() {
    }

    private static <T> T named(Registry<T> registry, String field) {
        return registry.getValue(Identifier.withDefaultNamespace(field.toLowerCase(Locale.ROOT)));
    }

    private static <T> Holder<T> holder(Registry<T> registry, T value, String otherwise) {
        return registry.wrapAsHolder(value == null ? named(registry, otherwise) : value);
    }

    @Instead(value = NPC + "VillagerProfession.*", kind = Instead.Kind.READ)
    public static VillagerProfession profession(String field) {
        return named(BuiltInRegistries.VILLAGER_PROFESSION, field);
    }

    @Instead(value = NPC + "VillagerType.*", kind = Instead.Kind.READ)
    public static VillagerType type(String field) {
        return named(BuiltInRegistries.VILLAGER_TYPE, field);
    }

    @Instead(NPC + "VillagerType.byBiome")
    public static VillagerType byBiome(Holder<Biome> biome) {
        return BuiltInRegistries.VILLAGER_TYPE.getValue(VillagerType.byBiome(biome));
    }

    @Instead(NPC + "VillagerData.<init>")
    public static VillagerData data(VillagerType type, VillagerProfession profession, int level) {
        return new VillagerData(holder(BuiltInRegistries.VILLAGER_TYPE, type, "plains"),
                holder(BuiltInRegistries.VILLAGER_PROFESSION, profession, "none"), level);
    }

    @Instead({ NPC + "VillagerData.getType", NPC + "VillagerData.type" })
    public static VillagerType type(VillagerData data) {
        return data.type().value();
    }

    @Instead({ NPC + "VillagerData.getProfession", NPC + "VillagerData.profession" })
    public static VillagerProfession profession(VillagerData data) {
        return data.profession().value();
    }

    @Instead({ NPC + "VillagerData.setType", NPC + "VillagerData.withType" })
    public static VillagerData withType(VillagerData data, VillagerType type) {
        return data.withType(holder(BuiltInRegistries.VILLAGER_TYPE, type, "plains"));
    }

    @Instead({ NPC + "VillagerData.setProfession", NPC + "VillagerData.withProfession" })
    public static VillagerData withProfession(VillagerData data, VillagerProfession profession) {
        return data.withProfession(holder(BuiltInRegistries.VILLAGER_PROFESSION, profession, "none"));
    }

    @Instead(NPC + "VillagerDataHolder.getVariant")
    public static VillagerType variant(VillagerDataHolder villager) {
        return villager.getVillagerData().type().value();
    }

    @Instead(NPC + "VillagerDataHolder.setVariant")
    public static void variant(VillagerDataHolder villager, VillagerType type) {
        villager.setVillagerData(withType(villager.getVillagerData(), type));
    }

    /** Said as text until then, by which textures are found. */
    @Instead(NPC + "VillagerProfession.name")
    public static String name(VillagerProfession profession) {
        Identifier id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
        return id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
    }
}
