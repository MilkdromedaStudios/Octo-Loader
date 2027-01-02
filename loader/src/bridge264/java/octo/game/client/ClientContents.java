package octo.game.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import octo.game.Hidden;
import org.slf4j.Logger;
import studios.milkdromeda.octo.transform.bridge.Asks;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * What a client shows a thing with: the game's registries of it since 26.4,
 * which the methods mods used to call put into.
 *
 * <p>A mod may register as late as it likes, and may put its own in place of
 * the game's: both are seen to here, since a registry allows neither. What
 * cannot be made is left out with a word in the log, where the game would end.
 */
public final class ClientContents {
    private static final Logger LOG = LogUtils.getLogger();
    /** What was registered before the registry was filled, by the registry. */
    private static final Map<ResourceKey<?>, Map<Identifier, Object>> EARLY = new HashMap<>();

    /** As a registry has it before it is frozen; the client's have no tags to lose. */
    private static final Object NO_TAGS = unbound();

    private static Object unbound() {
        try {
            var unbound = Class.forName("net.minecraft.core.MappedRegistry$TagSet").getDeclaredMethod("unbound");
            unbound.setAccessible(true);
            return unbound.invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private ClientContents() {
    }

    // ---- entities

    @Instead("net/minecraft/client/renderer/entity/EntityRenderers.register")
    public static void entity(EntityType<?> type, EntityRendererProvider<?> renderer) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        put(BuiltInClientRegistries.ENTITY_RENDERER, id, entity(id, renderer));
    }

    private static <T extends net.minecraft.world.entity.Entity> EntityRendererProvider<?> entity(Identifier id,
            EntityRendererProvider<T> renderer) {
        EntityRendererProvider<T> guarded = context -> {
            try {
                var made = renderer.create(context);

                if (made != null) {
                    return made;
                }

                LOG.error("The renderer of {} was made as nothing; it will not be seen", id);
            } catch (Exception | LinkageError e) {
                LOG.error("The renderer of {} could not be made; it will not be seen", id, e);
            }

            return new NoopRenderer<>(context);
        };
        return guarded;
    }

    // ---- block entities

    @Instead("net/minecraft/client/renderer/blockentity/BlockEntityRenderers.register")
    public static void blockEntity(BlockEntityType<?> type, BlockEntityRendererProvider<?, ?> renderer) {
        Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
        BlockEntityRendererProvider<?, ?> guarded = context -> blockEntity(id, renderer, context);
        put(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, id, guarded);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockEntityRenderer blockEntity(Identifier id, BlockEntityRendererProvider<?, ?> renderer,
            BlockEntityRendererProvider.Context context) {
        try {
            BlockEntityRenderer made = renderer.create(context);

            if (made != null) {
                return made;
            }

            LOG.error("The renderer of {} was made as nothing; only its block will be seen", id);
        } catch (Exception | LinkageError e) {
            LOG.error("The renderer of {} could not be made; only its block will be seen", id, e);
        }

        return new Unseen();
    }

    private static final class Unseen implements BlockEntityRenderer<net.minecraft.world.level.block.entity.BlockEntity,
            BlockEntityRenderState> {
        @Override
        public BlockEntityRenderState createRenderState() {
            return new BlockEntityRenderState();
        }

        @Override
        public void submit(BlockEntityRenderState state, PoseStack pose, SubmitNodeCollector out,
                CameraRenderState camera) {
        }
    }

    // ---- menus

    @Instead("net/minecraft/client/gui/screens/MenuScreens.register")
    public static void menu(MenuType<?> type, MenuScreens.ScreenConstructor<?, ?> screen) {
        put(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(type), screen);
    }

    /** The screens NeoForge's event collected. */
    public static int menus(Map<?, ?> screens) {
        screens.forEach((type, screen) -> menu((MenuType<?>) type, (MenuScreens.ScreenConstructor<?, ?>) screen));
        return screens.size();
    }

    // ---- particles

    @Instead("net/minecraft/client/particle/ParticleResources.register")
    public static void particle(ParticleResources particles, ParticleType<?> type, ParticleProvider<?> provider) {
        put(BuiltInClientRegistries.PARTICLE_PROVIDER, BuiltInRegistries.PARTICLE_TYPE.getKey(type),
                OldParticles.guarded(provider));
    }

    @Instead(value = "net/minecraft/client/particle/ParticleResources.register",
            descriptor = "(Lnet/minecraft/client/particle/ParticleResources;"
                    + "Lnet/minecraft/core/particles/ParticleType;"
                    + "Lnet/minecraft/client/particle/ParticleResources$SpriteParticleRegistration;)V")
    public static void spriteParticle(ParticleResources particles, ParticleType<?> type, Object provider) {
        sprites(type, sprites -> Hidden.call(provider.getClass(), "create", provider, sprites));
    }

    static void sprites(ParticleType<?> type, Function<SpriteSet, ParticleProvider<?>> provider) {
        Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(type);
        Map<Object, Object> sets = Hidden.read(ParticleResources.class, "SPRITE_SETS", null);
        SpriteSet sprites;

        try {
            var made = Class.forName("net.minecraft.client.particle.ParticleResources$MutableSpriteSet", true,
                    ParticleResources.class.getClassLoader()).getDeclaredConstructor();
            made.setAccessible(true);
            sprites = (SpriteSet) made.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        sets.put(ResourceKey.create(ClientRegistries.PARTICLE_PROVIDER, id), sprites);
        put(BuiltInClientRegistries.PARTICLE_PROVIDER, id, OldParticles.guarded(provider.apply(sprites)));
    }

    /** The game wants a provider of every particle; a mod's without one is not shown. */
    @Asks("net/minecraft/client/particle/ParticleResources.buildProviderLookup()Ljava/util/Map;")
    public static Map<ParticleType<?>, ParticleProvider<?>> providers() {
        octo.game.event.ClientSetup.particles();
        Map<ParticleType<?>, ParticleProvider<?>> out = new Reference2ObjectOpenHashMap<>();

        for (ParticleType<?> type : BuiltInRegistries.PARTICLE_TYPE) {
            ParticleProvider<?> provider = provider(type);

            if (provider != null) {
                out.put(type, provider);
            }
        }

        return out;
    }

    /** One registered since the game looked them all up. */
    @Asks(value = "net/minecraft/client/particle/ParticleResources.getProvider"
            + "(Lnet/minecraft/core/particles/ParticleOptions;)Lnet/minecraft/client/particle/ParticleProvider;",
            after = true)
    public static ParticleProvider<?> provider(ParticleResources particles, ParticleOptions options,
            ParticleProvider<?> known) {
        return known != null ? known : provider(options.getType());
    }

    private static ParticleProvider<?> provider(ParticleType<?> type) {
        return BuiltInClientRegistries.PARTICLE_PROVIDER.getValue(BuiltInRegistries.PARTICLE_TYPE.getKey(type));
    }

    // ---- the registries

    @Asks(value = "net/minecraft/client/core/registries/BuiltInClientRegistries.bootStrap()V", after = true)
    public static void filled() {
        Map<ResourceKey<?>, Map<Identifier, Object>> early = new HashMap<>(EARLY);
        EARLY.clear();
        early.forEach((key, entries) -> {
            for (Registry<?> registry : BuiltInClientRegistries.REGISTRY) {
                if (registry.key().equals(key)) {
                    entries.forEach((id, value) -> put(registry, id, value));
                }
            }
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static synchronized void put(Registry registry, Identifier id, Object value) {
        if (id == null) {
            LOG.warn("Something of a mod's has no name in the game, so {} cannot know it", registry.key());
            return;
        }

        if (registry.size() == 0) {
            EARLY.computeIfAbsent(registry.key(), key -> new HashMap<>()).put(id, value);
            return;
        }

        ResourceKey<Object> key = ResourceKey.create(registry.key(), id);

        if (registry.containsKey(key)) {
            replace(registry, key, value);
            return;
        }

        Hidden.write(MappedRegistry.class, "frozen", registry, false);
        Hidden.write(MappedRegistry.class, "allTags", registry, NO_TAGS);
        Registry.register(registry, key, value);
        registry.freeze();
    }

    private static void replace(Registry<Object> registry, ResourceKey<Object> key, Object value) {
        Holder.Reference<Object> holder = registry.getOrThrow(key);
        Object before = holder.value();
        Map<Object, Object> byValue = Hidden.read(MappedRegistry.class, "byValue", registry);
        it.unimi.dsi.fastutil.objects.Reference2IntMap<Object> ids = Hidden.read(MappedRegistry.class, "toId",
                registry);

        if (before == value || byValue.containsKey(value)) {
            return;
        }

        byValue.remove(before);
        byValue.put(value, holder);
        ids.put(value, ids.removeInt(before));
        Hidden.call(Holder.Reference.class, "bindValue", holder, value);
    }
}
