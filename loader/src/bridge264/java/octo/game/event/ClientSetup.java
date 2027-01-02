package octo.game.event;

import com.mojang.datafixers.util.Pair;
import com.mojang.renderpearl.backend.opengl.GlProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import octo.game.Hidden;
import octo.game.client.OldColors;
import octo.game.data.ModListener;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * What a loader asks mods for as the client starts: their keys, listeners,
 * particles, tints and the rest. Forge and NeoForge ask from inside the game
 * they patched; here the game itself is asked to say when it is time.
 */
public final class ClientSetup {
    private static final OctoLog LOG = OctoLog.of(ClientSetup.class);
    private static final String EVENT = "client.event.";

    /** What mods have been asked for already. */
    private static final Set<String> ASKED = ConcurrentHashMap.newKeySet();

    private ClientSetup() {
    }

    private static boolean first(String what) {
        return ASKED.add(what);
    }

    /** Before the options are read, so that what a player set a mod's key to is read too. */
    @Asks("net/minecraft/client/Options.load()V")
    public static Object keys(Options options) {
        if (!first("keys")) {
            return null;
        }

        int before = options.keyMappings.length;
        Events.toMods(EVENT + "RegisterKeyMappingsEvent", options);
        LOG.info("{} key(s) of mods added to the game's", options.keyMappings.length - before);
        return null;
    }

    /** Before the packs are read the first time, once everything of the game's listens. */
    @Asks("net/minecraft/server/packs/resources/ReloadableResourceManager.createReload(Ljava/util/concurrent/Executor;"
            + "Ljava/util/concurrent/Executor;Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)"
            + "Lnet/minecraft/server/packs/resources/ReloadInstance;")
    public static net.minecraft.server.packs.resources.ReloadInstance listeners(ReloadableResourceManager manager,
            java.util.concurrent.Executor background, java.util.concurrent.Executor game,
            java.util.concurrent.CompletableFuture<net.minecraft.util.Unit> before,
            List<net.minecraft.server.packs.PackResources> packs) {
        if (Hidden.read(ReloadableResourceManager.class, "type", manager) != PackType.CLIENT_RESOURCES
                || !first("listeners")) {
            return null;
        }

        try {
            octo.game.client.OldExtensions.collect();
        } catch (Throwable e) {
            studios.milkdromeda.octo.util.Failures.rethrowIfFatal(e);
            LOG.warn("what mods' items and blocks say of how they show is not known: {}",
                    studios.milkdromeda.octo.util.Failures.describe(e));
            OctoLog.detail(e);
        }

        ReloadableResourceManager theirs = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        Events.toMods(EVENT + "RegisterClientReloadListenersEvent", theirs);
        List<PreparableReloadListener> added = ModListener.all(
                Hidden.read(ReloadableResourceManager.class, "listeners", theirs));
        added.forEach(manager::registerReloadListener);
        LOG.info("{} listener(s) of mods hear of the packs", added.size());

        List<Pair<GlProgram, Consumer<GlProgram>>> shaders = new ArrayList<>();
        Events.toMods(EVENT + "RegisterShadersEvent", manager, shaders);
        shaders.forEach(shader -> shader.getSecond().accept(shader.getFirst()));
        return null;
    }

    /** As the game makes its own list of what shows a particle. */
    public static void particles() {
        if (first("particles")) {
            // The engine is made after this, and what the event asks of it goes to the registry.
            Events.toMods(EVENT + "RegisterParticleProvidersEvent", (Object) null);
        }
    }

    @Asks(value = "net/minecraft/client/color/block/BlockColors.createDefault()"
            + "Lnet/minecraft/client/color/block/BlockColors;", after = true)
    public static BlockColors colors(BlockColors colors) {
        Events.toMods(EVENT + "RegisterColorHandlersEvent$Block", colors);
        Events.toMods(EVENT + "RegisterColorHandlersEvent$Item", OldColors.ITEM_COLORS, colors);
        return colors;
    }

    @Asks(value = "net/minecraft/client/renderer/texture/TextureAtlas.upload(Lnet/minecraft/client/renderer/texture/"
            + "SpriteLoader$Preparations;)V", after = true)
    public static void stitched(TextureAtlas atlas, net.minecraft.client.renderer.texture.SpriteLoader.Preparations
            sprites) {
        Events.toMods(EVENT + "TextureAtlasStitchedEvent", atlas);
    }

    /** Once the renderers are made, for the layers mods add to them. */
    @Asks(value = "net/minecraft/client/renderer/entity/EntityRenderDispatcher.onResourceManagerReload("
            + "Lnet/minecraft/server/packs/resources/ResourceManager;)V", after = true)
    public static void layers(EntityRenderDispatcher dispatcher, ResourceManager resources) {
        Class<?> type = EntityRenderDispatcher.class;
        EntityRendererProvider.Context context = new EntityRendererProvider.Context(dispatcher,
                Hidden.read(type, "blockModelResolver", dispatcher), Hidden.read(type, "itemModelResolver", dispatcher),
                Hidden.read(type, "mapRenderer", dispatcher), resources,
                Hidden.<java.util.function.Supplier<net.minecraft.client.model.geom.EntityModelSet>>read(type,
                        "entityModels", dispatcher).get(),
                Hidden.read(type, "equipmentAssets", dispatcher), Hidden.read(type, "atlasManager", dispatcher),
                Hidden.read(type, "font", dispatcher), Hidden.read(type, "playerSkinRenderCache", dispatcher),
                Hidden.read(type, "palettedTextures", dispatcher));
        Map<?, ?> renderers = Hidden.read(type, "renderers", dispatcher);
        Map<?, ?> players = Hidden.read(type, "playerRenderers", dispatcher);
        Events.toMods(EVENT + "EntityRenderersEvent$AddLayers", renderers, players, context);
    }

    // ---------------------------------------------------------------- tooltips

    private static Map<Class<?>, Function<TooltipComponent, ClientTooltipComponent>> tooltips;

    @Asks("net/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent.create("
            + "Lnet/minecraft/world/inventory/tooltip/TooltipComponent;)"
            + "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;")
    public static ClientTooltipComponent tooltip(TooltipComponent component) {
        if (tooltips == null) {
            tooltips = new HashMap<>();
            Events.toMods(EVENT + "RegisterClientTooltipComponentFactoriesEvent", tooltips);
        }

        Function<TooltipComponent, ClientTooltipComponent> made = tooltips.get(component.getClass());
        return made != null ? made.apply(component)
                : component instanceof ClientTooltipComponent itself ? itself : null;
    }

    // -------------------------------------------------------- over items' icons

    private static Map<Item, List<Object>> decorators;
    private static final Map<Class<?>, Method> DECORATES = new ConcurrentHashMap<>();

    @Asks(value = "net/minecraft/client/gui/GuiGraphicsExtractor.itemDecorations(Lnet/minecraft/client/gui/Font;"
            + "Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", after = true)
    public static void decorate(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y,
            String count) {
        if (decorators == null) {
            decorators = new HashMap<>();
            Events.toMods(EVENT + "RegisterItemDecorationsEvent", decorators);
        }

        List<Object> all = stack.isEmpty() || decorators.isEmpty() ? null : decorators.get(stack.getItem());

        if (all == null) {
            return;
        }

        for (Object decorator : List.copyOf(all)) {
            try {
                Method render = DECORATES.computeIfAbsent(decorator.getClass(), type -> {
                    for (Method method : type.getMethods()) {
                        if (method.getName().equals("render") && method.getParameterCount() == 5) {
                            method.setAccessible(true);
                            return method;
                        }
                    }

                    throw new IllegalStateException("it draws nothing");
                });
                render.invoke(decorator, GuiGraphics.octo$of(graphics), font, stack, x, y);
            } catch (Throwable e) {
                Failures.rethrowIfFatal(e);
                all.remove(decorator);
                LOG.warn("{} could not draw over {}: {}", decorator.getClass().getName(), stack,
                        Failures.describe(Failures.unwrap(e)));
            }
        }
    }
}
