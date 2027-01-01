package octo.game.item;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The potion in a stack, asked for and set the way it was while it was written in the stack's tag. */
public final class Potions {
    private static final String CONTENTS = "net/minecraft/world/item/alchemy/PotionContents.";

    private Potions() {
    }

    private static PotionContents in(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    }

    private static Optional<Holder<Potion>> holder(Potion potion) {
        return Optional.ofNullable(potion).map(BuiltInRegistries.POTION::wrapAsHolder);
    }

    @Instead(CONTENTS + "setPotion")
    public static ItemStack set(ItemStack stack, Potion potion) {
        PotionContents now = in(stack);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(holder(potion), now.customColor(),
                now.customEffects(), now.customName()));
        return stack;
    }

    @Instead(CONTENTS + "setCustomEffects")
    public static ItemStack set(ItemStack stack, Collection<MobEffectInstance> effects) {
        if (!effects.isEmpty()) {
            PotionContents now = in(stack);
            List<MobEffectInstance> all = new ArrayList<>(now.customEffects());
            all.addAll(effects);
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(now.potion(), now.customColor(),
                    List.copyOf(all), now.customName()));
        }

        return stack;
    }

    /** The potion, or {@code null}, which reading {@code Potions.EMPTY} answers too. */
    @Instead(CONTENTS + "getPotion")
    public static Potion of(ItemStack stack) {
        return in(stack).potion().map(Holder::value).orElse(null);
    }

    @Instead(CONTENTS + "getMobEffects")
    public static List<MobEffectInstance> effects(ItemStack stack) {
        List<MobEffectInstance> effects = new ArrayList<>();
        in(stack).getAllEffects().forEach(effects::add);
        return effects;
    }

    @Instead(CONTENTS + "getCustomEffects")
    public static List<MobEffectInstance> custom(ItemStack stack) {
        return new ArrayList<>(in(stack).customEffects());
    }

    @Instead(CONTENTS + "getColor")
    public static int color(ItemStack stack) {
        return in(stack).getColor();
    }

    @Instead(CONTENTS + "getColor")
    public static int color(Collection<MobEffectInstance> effects) {
        return PotionContents.getColorOptional(effects).orElse(PotionContents.BASE_POTION_COLOR);
    }

    @Instead(CONTENTS + "addPotionTooltip")
    public static void describe(List<MobEffectInstance> effects, List<Component> lines, float durationScale) {
        PotionContents.addPotionTooltip(effects, lines::add, durationScale, 20);
    }

    @Instead(CONTENTS + "addPotionTooltip")
    public static void describe(ItemStack stack, List<Component> lines, float durationScale) {
        PotionContents.addPotionTooltip(in(stack).getAllEffects(), lines::add, durationScale, 20);
    }
}
