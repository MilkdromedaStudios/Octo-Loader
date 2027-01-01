package octo.game.level;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.dispenser.DropItemDispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.DispenserBlock;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** What mods have dispensers do, which they still say in code. */
public final class Dispensers {
    private static final Map<Item, DispenseItemBehavior> BEHAVIORS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final DispenseItemBehavior DEFAULT = game(List.of(DropItemDispenseBehavior.INSTANCE));

    private Dispensers() {
    }

    @Instead("net/minecraft/world/level/block/DispenserBlock.registerBehavior")
    public static void register(ItemLike item, DispenseItemBehavior behavior) {
        BEHAVIORS.put(item.asItem(), behavior);
    }

    @Instead("net/minecraft/world/level/block/DispenserBlock.registerProjectileBehavior")
    public static void registerProjectile(ItemLike item) {
        if (item.asItem() instanceof ProjectileItem projectile) {
            BEHAVIORS.put(item.asItem(), new Shooting(projectile));
        }
    }

    @Instead(value = "net/minecraft/world/level/block/DispenserBlock.DISPENSER_REGISTRY", kind = Instead.Kind.READ)
    public static Map<Item, DispenseItemBehavior> registry() {
        return BEHAVIORS;
    }

    @Instead(value = "net/minecraft/world/level/block/DispenserBlock.DEFAULT_BEHAVIOR", kind = Instead.Kind.READ)
    public static DispenseItemBehavior defaultBehavior() {
        return DEFAULT;
    }

    @Asks("net/minecraft/world/level/block/DispenserBlock.getDispenseMethods"
            + "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;")
    public static List<DispenseBehavior> methods(DispenserBlock dispenser, ServerLevel level, ItemStack stack) {
        DispenseItemBehavior behavior = BEHAVIORS.get(stack.getItem());
        return behavior == null || !stack.isItemEnabled(level.enabledFeatures()) ? null
                : List.of(new Carried(behavior));
    }

    /** What a dispenser would do with an item, the game's ways included. */
    @Instead("net/minecraft/world/level/block/DispenserBlock.getDispenseMethod")
    public static DispenseItemBehavior method(DispenserBlock dispenser, ServerLevel level, ItemStack stack) {
        DispenseItemBehavior behavior = BEHAVIORS.get(stack.getItem());

        if (behavior != null) {
            return behavior;
        }

        var ways = stack.get(DataComponents.DISPENSE_BEHAVIOR);
        return ways == null ? DEFAULT : game(ways.value());
    }

    private static DispenseItemBehavior game(List<DispenseBehavior> ways) {
        return (source, stack) -> DispenseBehavior.dispense(ways, source, stack);
    }

    /** Sounds and smoke are the mod's to make. */
    private record Carried(DispenseItemBehavior behavior) implements DispenseBehavior {
        @Override
        public DispenseResult execute(BlockSource source, ItemStack stack) {
            return DispenseResult.success(behavior.dispense(source, stack));
        }

        @Override
        public void playSuccessSound(BlockSource source) {
        }

        @Override
        public void playFailureSound(BlockSource source) {
        }

        @Override
        public void playAnimation(BlockSource source, Direction direction) {
        }

        @Override
        public MapCodec<? extends DispenseBehavior> codec() {
            return MapCodec.unit(this);
        }
    }

    private record Shooting(ProjectileItem item) implements DispenseItemBehavior {
        @Override
        public ItemStack dispense(BlockSource source, ItemStack stack) {
            ServerLevel level = source.level();
            Direction direction = source.state().getValue(DispenserBlock.FACING);
            var from = source.center().add(direction.getStepX() * 0.7, direction.getStepY() * 0.7 + 0.1,
                    direction.getStepZ() * 0.7);
            Projectile projectile = item.asProjectile(level, from, stack, direction);
            projectile.shoot(direction.getStepX(), direction.getStepY(), direction.getStepZ(), 1.1F, 6);
            level.addFreshEntity(projectile);
            stack.shrink(1);
            level.levelEvent(1002, source.pos(), 0);
            level.levelEvent(2000, source.pos(), direction.get3DDataValue());
            return stack;
        }
    }
}
