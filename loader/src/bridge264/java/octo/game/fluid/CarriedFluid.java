package octo.game.fluid;

import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;

/**
 * A fluid of two fluids, the standing and the flowing, which is what one was
 * until 26.4 made them states of a single one.
 *
 * <p>The game spreads a fluid by asking it for its own states, and knows a
 * neighbour for the same by it being the same fluid: here the one half answers
 * with the other's states, and each is the same as the other
 * ({@link Fluids#isSame}).
 */
@InPlaceOf(value = "net/minecraft/world/level/material/FlowingFluid", as = "octo/game/fluid/CarriedFluid$Halves")
public abstract class CarriedFluid extends FlowingFluid {
    /** What each half declares: the two fluids it is one of. */
    public interface Halves {
        Fluid getFlowing();

        Fluid getSource();
    }

    protected CarriedFluid() {
        super(Fluid.Properties.of());
    }

    /** The flowing half adds its level itself. */
    @Override
    protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
        builder.add(SOURCE);
    }

    @Override
    protected FluidState makeDefaultState(FluidState state) {
        return state.trySetValue(SOURCE, !state.hasProperty(LEVEL)).trySetValue(LEVEL, 7);
    }

    private Halves halves() {
        return (Object) this instanceof Halves halves ? halves : null;
    }

    public boolean isHalfOf(Fluid fluid) {
        Halves halves = halves();
        return halves != null && (halves.getSource() == fluid || halves.getFlowing() == fluid);
    }

    @Override
    public FluidState getFlowing(int amount) {
        Halves halves = halves();
        Fluid flowing = halves == null ? this : halves.getFlowing();
        return flowing.defaultFluidState().trySetValue(LEVEL, amount).trySetValue(SOURCE, false);
    }

    @Override
    public FluidState getSource() {
        Halves halves = halves();
        Fluid still = halves == null ? this : halves.getSource();
        return still.defaultFluidState().trySetValue(SOURCE, true);
    }

    @Override
    public boolean isFalling(FluidState state) {
        return !isSource(state) && state.getAmount() == 8;
    }
}
