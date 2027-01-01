package octo.game.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.StandardLookControl;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import studios.milkdromeda.octo.transform.bridge.InPlaceOf;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.transform.bridge.Overridden;

import java.util.function.BooleanSupplier;

public final class Entities {
    private Entities() {
    }

    @Instead("net/minecraft/world/entity/Entity.is")
    public static boolean is(Entity entity, Entity other) {
        return entity == other;
    }

    @Instead("net/minecraft/network/chat/FormattedText.getString")
    public static String string(FormattedText text) {
        return text.getString(Integer.MAX_VALUE);
    }

    /** Looking about was a class of its own, which the game's standard one still is under another name. */
    @InPlaceOf(value = "net/minecraft/world/entity/ai/control/LookControl",
            with = "net/minecraft/world/entity/ai/control/StandardLookControl")
    public static final class Looking {
        private Looking() {
        }

        @Instead("net/minecraft/world/entity/ai/control/LookControl.<init>")
        public static LookControl looking(Mob mob) {
            return new StandardLookControl(mob);
        }

        @Instead("net/minecraft/world/entity/ai/control/LookControl.getWantedX")
        public static double wantedX(LookControl look) {
            Vec3 wanted = look.getWantedPosition();
            return wanted == null ? 0 : wanted.x;
        }

        @Instead("net/minecraft/world/entity/ai/control/LookControl.getWantedY")
        public static double wantedY(LookControl look) {
            Vec3 wanted = look.getWantedPosition();
            return wanted == null ? 0 : wanted.y;
        }

        @Instead("net/minecraft/world/entity/ai/control/LookControl.getWantedZ")
        public static double wantedZ(LookControl look) {
            Vec3 wanted = look.getWantedPosition();
            return wanted == null ? 0 : wanted.z;
        }
    }

    @Overridden("net/minecraft/world/entity/Entity")
    public interface InsideBlock {
        void onInsideBlock(BlockState state);

        static void onInsideBlock(InsideBlock entity, BlockState state, BooleanSupplier centerInside) {
            entity.onInsideBlock(state);
        }
    }

    @Overridden("net/minecraft/world/entity/Entity")
    public interface HeadTurning {
        void lerpHeadTo(float rotation, int steps);

        static void lerpHeadTo(HeadTurning entity, float rotation) {
            entity.lerpHeadTo(rotation, 3);
        }
    }

    @Overridden("net/minecraft/world/entity/Entity")
    public interface Falling {
        void checkFallDamage(double movedY, boolean onGround, BlockState state, BlockPos pos);

        static void checkFallDamage(Falling entity, boolean onGround, BlockState state, BlockPos pos) {
            entity.checkFallDamage(((Entity) (Object) entity).getDeltaMovement().y, onGround, state, pos);
        }
    }

    /** Entities drawn whether or not their box is in view: what {@code noCulling} said on each until 1.21.2. */
    private static final java.util.Set<Entity> ALWAYS_DRAWN = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    @Instead(value = "net/minecraft/world/entity/Entity.noCulling", kind = Instead.Kind.WRITE)
    public static void alwaysDrawn(Entity entity, boolean always) {
        if (always) {
            ALWAYS_DRAWN.add(entity);
        } else {
            ALWAYS_DRAWN.remove(entity);
        }
    }

    @Instead(value = "net/minecraft/world/entity/Entity.noCulling", kind = Instead.Kind.READ)
    public static boolean alwaysDrawn(Entity entity) {
        return ALWAYS_DRAWN.contains(entity);
    }

    @studios.milkdromeda.octo.transform.bridge.Asks("net/minecraft/client/renderer/entity/EntityRenderer"
            + ".affectedByCulling(Lnet/minecraft/world/entity/Entity;)Z")
    public static Boolean culled(Object renderer, Entity entity) {
        return alwaysDrawn(entity) ? false : null;
    }
}
