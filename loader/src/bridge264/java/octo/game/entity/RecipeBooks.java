package octo.game.entity;

import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.UnaryOperator;

/** What a player has open of the recipe books mods add, beside the four the game remembers. */
public final class RecipeBooks {
    private static final Map<RecipeBookSettings, Map<RecipeBookType, RecipeBookSettings.TypeSettings>> ADDED =
            Collections.synchronizedMap(new WeakHashMap<>());

    private RecipeBooks() {
    }

    private static boolean isGame(RecipeBookType type) {
        return type.ordinal() <= RecipeBookType.SMOKER.ordinal();
    }

    @Asks("net/minecraft/stats/RecipeBookSettings.getSettings(Lnet/minecraft/world/inventory/RecipeBookType;)"
            + "Lnet/minecraft/stats/RecipeBookSettings$TypeSettings;")
    public static RecipeBookSettings.TypeSettings settings(RecipeBookSettings book, RecipeBookType type) {
        return isGame(type) ? null : ADDED.getOrDefault(book, Map.of())
                .getOrDefault(type, RecipeBookSettings.TypeSettings.DEFAULT);
    }

    /** The game passes over a type it does not know; what it would have done is done here. */
    @Asks("net/minecraft/stats/RecipeBookSettings.updateSettings(Lnet/minecraft/world/inventory/RecipeBookType;"
            + "Ljava/util/function/UnaryOperator;)V")
    public static Object update(RecipeBookSettings book, RecipeBookType type,
            UnaryOperator<RecipeBookSettings.TypeSettings> change) {
        if (!isGame(type)) {
            ADDED.computeIfAbsent(book, key -> Collections.synchronizedMap(new EnumMap<>(RecipeBookType.class)))
                    .merge(type, change.apply(RecipeBookSettings.TypeSettings.DEFAULT),
                            (before, first) -> change.apply(before));
        }

        return null;
    }
}
