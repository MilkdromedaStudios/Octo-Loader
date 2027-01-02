package octo.game.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What a player, and whoever holds something, did and was asked before 26.x. */
public final class Players {
    private static final String ENTITY = "net/minecraft/world/entity/Entity.";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity.";
    private static final String PLAYER = "net/minecraft/world/entity/player/Player.";
    private static final String INVENTORY = "net/minecraft/world/entity/player/Inventory.";

    private Players() {
    }

    @Instead(PLAYER + "displayClientMessage")
    public static void tell(Player player, Component message, boolean aboveHotbar) {
        if (aboveHotbar) {
            player.sendOverlayMessage(message);
        } else {
            player.sendSystemMessage(message);
        }
    }

    @Instead(LIVING + "swing")
    public static void swing(LivingEntity entity, InteractionHand hand) {
        swing(entity, hand, false);
    }

    /** A server told everyone who sees the entity, and the player too when asked to. */
    @Instead(LIVING + "swing")
    public static void swing(LivingEntity entity, InteractionHand hand, boolean tellThem) {
        entity.swing(hand, entity.getItemInHand(hand).getInteractAnimation(), tellThem);
    }

    @Instead(value = LIVING + "swinging", kind = Instead.Kind.READ)
    public static boolean swinging(LivingEntity entity) {
        return entity.isSwinging();
    }

    @Instead(value = LIVING + "swingingArm", kind = Instead.Kind.READ)
    public static InteractionHand swingingArm(LivingEntity entity) {
        LivingEntity.SwingDescription swing = entity.getCurrentSwing();
        return swing == null ? InteractionHand.MAIN_HAND : swing.hand();
    }

    @Instead(LIVING + "getSlotForHand")
    public static EquipmentSlot slot(InteractionHand hand) {
        return hand.asEquipmentSlot();
    }

    /** What is thrown down; the client that did it has shown its own already where it is predicted. */
    @Instead({ PLAYER + "drop" })
    public static net.minecraft.world.entity.item.ItemEntity drop(Player player, ItemStack stack, boolean thrown) {
        return player.drop(stack, thrown, Prediction.SERVER_ONLY);
    }

    @Instead({ PLAYER + "drop" })
    public static net.minecraft.world.entity.item.ItemEntity drop(Player player, ItemStack stack, boolean anywhere,
            boolean thrown) {
        return player.drop(stack, thrown, Prediction.SERVER_ONLY);
    }

    @Instead(PLAYER + "interactOn")
    public static InteractionResult interactOn(Player player, Entity target, InteractionHand hand) {
        return player.interactOn(target, hand, target.position());
    }

    @Instead({ ENTITY + "interact" })
    public static InteractionResult interact(Entity target, Player player, InteractionHand hand) {
        return target.interact(player, hand, target.position());
    }

    /** One call for where it was touched and for the touch since 26.x: the other answers. */
    @Instead(ENTITY + "interactAt")
    public static InteractionResult interactAt(Entity target, Player player, Vec3 at, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Instead(INVENTORY + "placeItemBackInInventory")
    public static void giveBack(Inventory inventory, ItemStack stack) {
        inventory.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
    }

    @Instead({ "net/minecraft/server/level/ServerPlayer.teleportTo" })
    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw,
            float pitch) {
        player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, true);
    }

    /** The armour worn, feet first, as the list the inventory kept. */
    @Instead(value = INVENTORY + "armor", kind = Instead.Kind.READ)
    public static net.minecraft.core.NonNullList<ItemStack> armour(Inventory inventory) {
        return new Worn(inventory, 36, 4).list();
    }

    @Instead(value = INVENTORY + "offhand", kind = Instead.Kind.READ)
    public static net.minecraft.core.NonNullList<ItemStack> offhand(Inventory inventory) {
        return new Worn(inventory, Inventory.SLOT_OFFHAND, 1).list();
    }

    /** A stretch of the inventory's slots as a list that reads and writes them. */
    private static final class Worn extends java.util.AbstractList<ItemStack> {
        private final Inventory inventory;
        private final int from;
        private final int size;

        Worn(Inventory inventory, int from, int size) {
            this.inventory = inventory;
            this.from = from;
            this.size = size;
        }

        net.minecraft.core.NonNullList<ItemStack> list() {
            return Hidden.make(net.minecraft.core.NonNullList.class, this, ItemStack.EMPTY);
        }

        @Override
        public ItemStack get(int index) {
            java.util.Objects.checkIndex(index, size);
            return inventory.getItem(from + index);
        }

        @Override
        public ItemStack set(int index, ItemStack stack) {
            ItemStack before = get(index);
            inventory.setItem(from + index, stack);
            return before;
        }

        @Override
        public int size() {
            return size;
        }
    }
}
