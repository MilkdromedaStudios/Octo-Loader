package octo.game.fluid;

import net.minecraft.core.TypedInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Converts;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** Fluids from before the standing and the flowing one were the same. */
public final class Fluids {
    private Fluids() {
    }

    @Instead(value = "net/minecraft/world/level/material/Fluids.FLOWING_WATER", kind = Instead.Kind.READ)
    public static FlowingFluid flowingWater() {
        return net.minecraft.world.level.material.Fluids.WATER;
    }

    @Instead(value = "net/minecraft/world/level/material/Fluids.FLOWING_LAVA", kind = Instead.Kind.READ)
    public static FlowingFluid flowingLava() {
        return net.minecraft.world.level.material.Fluids.LAVA;
    }

    @Instead(value = "net/minecraft/world/level/material/FluidIds.FLOWING_WATER", kind = Instead.Kind.READ)
    public static ResourceKey<Fluid> flowingWaterId() {
        return net.minecraft.world.level.material.FluidIds.WATER;
    }

    @Instead(value = "net/minecraft/world/level/material/FluidIds.FLOWING_LAVA", kind = Instead.Kind.READ)
    public static ResourceKey<Fluid> flowingLavaId() {
        return net.minecraft.world.level.material.FluidIds.LAVA;
    }

    @Instead("net/minecraft/world/level/material/Fluid.isSame")
    public static boolean isSame(Fluid fluid, Fluid other) {
        return fluid == other || fluid instanceof CarriedFluid carried && carried.isHalfOf(other)
                || other instanceof CarriedFluid whole && whole.isHalfOf(fluid);
    }

    /** Whether a state is of a fluid: of either half of it, for one that has two. */
    @Asks("net/minecraft/core/TypedInstance.is(Ljava/lang/Object;)Z")
    public static Boolean isEitherHalf(TypedInstance<?> state, Object type) {
        return type instanceof CarriedFluid fluid && state instanceof FluidState of ? isSame(of.getType(), fluid) : null;
    }

    @Instead("net/minecraft/world/level/material/Fluid.is")
    public static boolean is(Fluid fluid, TagKey<Fluid> tag) {
        return fluid.builtInRegistryHolder().is(tag);
    }

    @Instead(value = "net/minecraft/world/level/material/FlowingFluid.getSource",
            descriptor = "(Lnet/minecraft/world/level/material/FlowingFluid;)Lnet/minecraft/world/level/material/Fluid;")
    public static Fluid source(FlowingFluid fluid) {
        return (Object) fluid instanceof CarriedFluid.Halves halves ? halves.getSource() : fluid;
    }

    @Instead(value = "net/minecraft/world/level/material/FlowingFluid.getFlowing",
            descriptor = "(Lnet/minecraft/world/level/material/FlowingFluid;)Lnet/minecraft/world/level/material/Fluid;")
    public static Fluid flowing(FlowingFluid fluid) {
        return (Object) fluid instanceof CarriedFluid.Halves halves ? halves.getFlowing() : fluid;
    }

    @Instead("net/minecraft/world/level/material/FlowingFluid.getSource")
    public static FluidState source(FlowingFluid fluid, boolean falling) {
        return falling ? fluid.getFlowing(8) : fluid.getSource();
    }

    @Instead("net/minecraft/world/level/material/FlowingFluid.getFlowing")
    public static FluidState flowing(FlowingFluid fluid, int amount, boolean falling) {
        return fluid.getFlowing(falling ? 8 : amount);
    }

    @Converts
    public static Fluid type(FluidState state) {
        return state.getType();
    }

    @Converts
    public static FluidState state(Fluid fluid) {
        return fluid.defaultFluidState();
    }

    /** A bucket, which a fluid knows by its key now. */
    @SuppressWarnings("unchecked")
    @Instead(value = "net/minecraft/world/level/material/Fluid.getBucket",
            descriptor = "(Lnet/minecraft/world/level/material/Fluid;)Lnet/minecraft/world/item/Item;")
    public static Item bucket(Fluid fluid) {
        return BuiltInRegistries.ITEM.getValue(fluid.getBucket());
    }

    /** A fluid of a mod's that names its bucket. */
    @studios.milkdromeda.octo.transform.bridge.Overridden("net/minecraft/world/level/material/Fluid")
    public interface Bucketed {
        Item getBucket();

        static ResourceKey<Item> getBucket(Bucketed fluid) {
            return BuiltInRegistries.ITEM.getResourceKey(fluid.getBucket())
                    .orElse(net.minecraft.references.BlockItemIds.AIR.item());
        }
    }
}
