package octo.game.client;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import octo.game.event.Events;
import studios.milkdromeda.octo.transform.bridge.Instead;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What mods say of how their items, blocks and fluids show on a client.
 *
 * <p>An item was asked as it was made, by what the loaders added to its
 * class: {@code initializeClient(consumer)}, which mods override. Nothing
 * here adds that, so every registered thing that has the method is asked once
 * the client has something to show things with, and the loader's own tables
 * are filled from the answers.
 */
public final class OldExtensions {
    private static final OctoLog LOG = OctoLog.of(OldExtensions.class);
    private static final String COMMON = "client.extensions.common.";

    private static final Map<Object, Object> SAID = new IdentityHashMap<>();

    private OldExtensions() {
    }

    /** Asks them all. */
    public static void collect() {
        ask(BuiltInRegistries.BLOCK, "BLOCK_EXTENSIONS");
        ask(BuiltInRegistries.ITEM, "ITEM_EXTENSIONS");
        ask(BuiltInRegistries.MOB_EFFECT, "MOB_EFFECT_EXTENSIONS");

        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            if (registry.key().identifier().getPath().equals("fluid_type")) {
                ask(registry, "FLUID_TYPE_EXTENSIONS");
                registry.forEach(OldExtensions::water);
            }
        }

        Events.toMods(COMMON + "RegisterClientExtensionsEvent");

        if (!SAID.isEmpty()) {
            LOG.info("{} item(s), block(s), effect(s) and fluid(s) of mods say themselves how they show", SAID.size());
        }
    }

    private static Map<Object, Object> table(String name) {
        try {
            Field table = Class.forName("net.neoforged.neoforge." + COMMON + "ClientExtensionsManager")
                    .getDeclaredField(name);
            table.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Object, Object> map = (Map<Object, Object>) table.get(null);
            return map;
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    private static void ask(Registry<?> registry, String tableName) {
        Map<Object, Object> table = table(tableName);

        for (Object thing : registry) {
            Method method = said(thing.getClass());

            if (method == null) {
                continue;
            }

            try {
                method.invoke(thing, (Consumer<Object>) extensions -> {
                    SAID.put(thing, extensions);

                    if (table != null) {
                        try {
                            table.put(thing, extensions);
                        } catch (RuntimeException e) {
                            LOG.debug("{} could not be kept: {}", tableName, e.toString());
                        }
                    }
                });
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Throwable cause = Failures.unwrap(e);
                Failures.rethrowIfFatal(cause);
                LOG.warn("{} could not say how it shows: {}", thing, Failures.describe(cause));
                OctoLog.detail(cause);
            }
        }
    }

    private static final Map<Class<?>, java.util.Optional<Method>> ASKED = new IdentityHashMap<>();

    private static Method said(Class<?> type) {
        return ASKED.computeIfAbsent(type, asked -> {
            for (Class<?> at = asked; at != null && at != Object.class; at = at.getSuperclass()) {
                try {
                    Method method = at.getDeclaredMethod("initializeClient", Consumer.class);
                    method.setAccessible(true);
                    return java.util.Optional.of(method);
                } catch (NoSuchMethodException e) {
                    // The next one above it, then.
                }
            }

            return java.util.Optional.empty();
        }).orElse(null);
    }

    /** The two fluids of the game's, which the loaders describe as they do a mod's. */
    private static void water(Object type) {
        String name = String.valueOf(type);
        Registry<?> registry = BuiltInRegistries.REGISTRY.getValue(net.minecraft.resources.Identifier.tryParse(
                type.getClass().getName().startsWith("net.minecraftforge") ? "forge:fluid_type"
                        : "neoforge:fluid_type"));

        if (registry != null) {
            @SuppressWarnings("unchecked")
            Object id = ((Registry<Object>) registry).getKey(type);
            name = String.valueOf(id);
        }

        boolean water = name.equals("minecraft:water");

        if (!water && !name.equals("minecraft:lava")) {
            return;
        }

        String loader = type.getClass().getName().startsWith("net.minecraftforge") || name.isEmpty()
                ? "net.minecraftforge." : "net.neoforged.neoforge.";
        Object said = fluid(loader, water);

        if (said != null) {
            SAID.putIfAbsent(type, said);
            Map<Object, Object> table = table("FLUID_TYPE_EXTENSIONS");

            if (table != null) {
                table.putIfAbsent(type, said);
            }
        }
    }

    private static Object fluid(String loader, boolean water) {
        Class<?> type;

        try {
            type = Class.forName(loader + COMMON + "IClientFluidTypeExtensions");
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }

        String block = water ? "block/water_" : "block/lava_";

        InvocationHandler says = (proxy, method, arguments) -> {
            switch (method.getName()) {
                case "getStillTexture" -> {
                    return net.minecraft.resources.Identifier.withDefaultNamespace(block + "still");
                }
                case "getFlowingTexture" -> {
                    return net.minecraft.resources.Identifier.withDefaultNamespace(block + "flow");
                }
                case "getOverlayTexture" -> {
                    return water ? net.minecraft.resources.Identifier.withDefaultNamespace("block/water_overlay") : null;
                }
                case "getTintColor" -> {
                    if (water && arguments != null && arguments.length == 3
                            && arguments[1] instanceof net.minecraft.client.renderer.block.BlockAndTintGetter level
                            && arguments[2] instanceof net.minecraft.core.BlockPos pos) {
                        return net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level, pos) | 0xFF000000;
                    }

                    return water ? 0xFF3F76E4 : 0xFFFFFFFF;
                }
                case "hashCode" -> {
                    return System.identityHashCode(proxy);
                }
                case "equals" -> {
                    return proxy == arguments[0];
                }
                case "toString" -> {
                    return water ? "water" : "lava";
                }
                default -> {
                    return method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, arguments) : null;
                }
            }
        };

        try {
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, says);
        } catch (LinkageError e) {
            // It speaks of something that is not in this game: water then shows as the game has it.
            LOG.debug("{} cannot be answered for: {}", type.getName(), Failures.describe(e));
            return null;
        }
    }

    // ----------------------------------------------- where Forge kept them

    @Instead("net/minecraft/world/item/Item.getRenderPropertiesInternal")
    public static Object of(Item item) {
        return SAID.get(item);
    }

    @Instead("net/minecraft/world/level/block/Block.getRenderPropertiesInternal")
    public static Object of(Block block) {
        return SAID.get(block);
    }

    @Instead("net/minecraft/world/effect/MobEffect.getEffectRendererInternal")
    public static Object of(MobEffect effect) {
        return SAID.get(effect);
    }

    // ------------------------------------------- what an override passes on

    @Instead(value = "net/minecraft/world/item/Item.initializeClient", kind = Instead.Kind.SUPER)
    public static void initialize(Item item, Consumer<?> consumer) {
    }

    @Instead(value = "net/minecraft/world/level/block/Block.initializeClient", kind = Instead.Kind.SUPER)
    public static void initialize(Block block, Consumer<?> consumer) {
    }

    @Instead(value = "net/minecraft/world/effect/MobEffect.initializeClient", kind = Instead.Kind.SUPER)
    public static void initialize(MobEffect effect, Consumer<?> consumer) {
    }
}
