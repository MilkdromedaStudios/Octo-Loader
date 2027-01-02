package net.minecraft.client.renderer.item;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import org.jspecify.annotations.Nullable;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What mods told the game of an item for its model's overrides to go by. */
public class ItemProperties {
    private static final OctoLog LOG = OctoLog.of(ItemProperties.class);
    /** Where each material's trim stood among the overrides, a tenth apart. */
    private static final List<String> TRIMS = List.of("quartz", "iron", "netherite", "redstone", "copper", "gold",
            "emerald", "diamond", "lapis", "amethyst");

    private static final Map<Item, Map<Identifier, MethodHandle>> OWN = new ConcurrentHashMap<>();
    private static final Map<Identifier, MethodHandle> GENERIC = new ConcurrentHashMap<>();
    private static final Map<MethodHandle, Boolean> FAILED = new ConcurrentHashMap<>();

    private ItemProperties() {
    }

    public static void register(Item item, Identifier id, RangeSelectItemModelProperty property) {
        put(OWN.computeIfAbsent(item, key -> new ConcurrentHashMap<>()), id, property);
    }

    public static void register(Item item, Identifier id, ItemPropertyFunction property) {
        put(OWN.computeIfAbsent(item, key -> new ConcurrentHashMap<>()), id, property);
    }

    public static void register(Item item, Identifier id, ClampedItemPropertyFunction property) {
        put(OWN.computeIfAbsent(item, key -> new ConcurrentHashMap<>()), id, property);
    }

    public static RangeSelectItemModelProperty registerGeneric(Identifier id, RangeSelectItemModelProperty property) {
        put(GENERIC, id, property);
        return property;
    }

    public static ItemPropertyFunction registerGeneric(Identifier id, ItemPropertyFunction property) {
        put(GENERIC, id, property);
        return property;
    }

    public static ClampedItemPropertyFunction registerGeneric(Identifier id, ClampedItemPropertyFunction property) {
        put(GENERIC, id, property);
        return property;
    }

    /**
     * The function a mod gave, whichever shape it arrives in: the names it was
     * written with are answered by an interface of today's that asks more, so
     * it is found by what it takes.
     */
    private static void put(Map<Identifier, MethodHandle> into, Identifier id, Object property) {
        for (Method method : property.getClass().getMethods()) {
            Class<?>[] takes = method.getParameterTypes();

            if (method.getReturnType() == float.class && takes.length == 4 && takes[0] == ItemStack.class
                    && takes[1] == ClientLevel.class && takes[2].isAssignableFrom(LivingEntity.class)
                    && takes[3] == int.class && !(property instanceof ClampedItemPropertyFunction
                            && !method.getName().equals("call"))) {
                try {
                    method.setAccessible(true);
                    into.put(id, MethodHandles.lookup().unreflect(method).bindTo(property)
                            .asType(MethodType.methodType(float.class, ItemStack.class, ClientLevel.class,
                                    LivingEntity.class, int.class)));
                    return;
                } catch (IllegalAccessException e) {
                    LOG.debug("{} cannot be asked for {}", property, id);
                }
            }
        }

        LOG.warn("an item's {} is not asked: {} takes something else", id, property.getClass().getName());
    }

    /** What an item says of itself by that name; less than any override asks where it says nothing. */
    public static float octo$value(Item item, Identifier id, ItemStack stack, @Nullable ClientLevel level,
            @Nullable LivingEntity entity, int seed) {
        MethodHandle own = OWN.getOrDefault(item, Map.of()).get(id);
        MethodHandle asked = own != null ? own : GENERIC.get(id);

        if (asked == null) {
            return id.getNamespace().equals("minecraft") ? octo$game(id.getPath(), stack, entity)
                    : Float.NEGATIVE_INFINITY;
        }

        ClientLevel in = level != null ? level : entity != null && entity.level() instanceof ClientLevel its ? its : null;

        try {
            return (float) asked.invokeExact(stack, in, entity, seed);
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);

            if (FAILED.put(asked, true) == null) {
                LOG.warn("an item's {} could not be told: {}", id, Failures.describe(e));
                OctoLog.detail(e);
            }

            return Float.NEGATIVE_INFINITY;
        }
    }

    private static float octo$game(String name, ItemStack stack, @Nullable LivingEntity entity) {
        return switch (name) {
            case "lefthanded" -> entity == null || entity.getMainArm() == HumanoidArm.RIGHT ? 0f : 1f;
            case "cooldown" -> entity instanceof Player player ? player.getCooldowns().getCooldownPercent(stack, 0f) : 0f;
            case "damaged" -> stack.isDamaged() ? 1f : 0f;
            case "damage" -> stack.isDamageableItem()
                    ? Math.clamp(stack.getDamageValue() / (float) stack.getMaxDamage(), 0f, 1f) : Float.NEGATIVE_INFINITY;
            case "custom_model_data" -> {
                CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
                yield data == null || data.floats().isEmpty() ? 0f : data.floats().getFirst();
            }
            case "trim_type" -> {
                ArmorTrim trim = stack.get(DataComponents.TRIM);
                int material = trim == null ? -1 : trim.material().unwrapKey()
                        .map(key -> TRIMS.indexOf(key.identifier().getPath())).orElse(-1);
                yield material < 0 ? Float.NEGATIVE_INFINITY : (material + 1) / 10f;
            }
            default -> Float.NEGATIVE_INFINITY;
        };
    }
}
