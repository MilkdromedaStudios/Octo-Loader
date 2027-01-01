package octo.game.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import studios.milkdromeda.octo.transform.bridge.Asks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The items something drops, held back until mods have said what they think
 * of them: the loaders' patched entities and blocks collect them, and an
 * unpatched game puts each straight into the level.
 */
public final class Drops {
    private record Collecting(Object from, List<ItemEntity> items) {
    }

    private static final ThreadLocal<Deque<Collecting>> COLLECTING = ThreadLocal.withInitial(ArrayDeque::new);

    private Drops() {
    }

    static void collect(Object from) {
        COLLECTING.get().push(new Collecting(from, new ArrayList<>()));
    }

    /** What was dropped since, or {@code null} when nobody was collecting for that. */
    static List<ItemEntity> collected(Object from) {
        Collecting last = COLLECTING.get().peek();

        if (last == null || last.from() != from) {
            return null;
        }

        return COLLECTING.get().pop().items();
    }

    @Asks("net/minecraft/server/level/ServerLevel.addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z")
    public static Boolean appears(ServerLevel level, Entity entity) {
        Collecting last = entity instanceof ItemEntity ? COLLECTING.get().peek() : null;

        if (last == null) {
            return null;
        }

        last.items().add((ItemEntity) entity);
        return true;
    }
}
