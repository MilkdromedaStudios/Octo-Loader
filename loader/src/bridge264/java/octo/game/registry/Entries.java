package octo.game.registry;

import java.util.Optional;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import octo.game.Hidden;
import studios.milkdromeda.octo.transform.bridge.Instead;

/** What a registry was asked by other names. */
public final class Entries {
    private static final String REGISTRY = "net/minecraft/core/Registry.";

    private Entries() {
    }

    /** The tag, or one with nothing in it: a mod goes through it either way. */
    @Instead(REGISTRY + "getOrCreateTag")
    @SuppressWarnings("unchecked")
    public static <T> HolderSet.Named<T> tag(Registry<T> registry, TagKey<T> tag) {
        return registry.get(tag).orElseGet(() -> {
            HolderSet.Named<T> none = (HolderSet.Named<T>) Hidden.make(HolderSet.Named.class, registry, tag);
            Hidden.write(HolderSet.Named.class, "contents", none, java.util.List.of());
            return none;
        });
    }

    @Instead(REGISTRY + "getTag")
    public static <T> Optional<HolderSet.Named<T>> findTag(Registry<T> registry, TagKey<T> tag) {
        return registry.get(tag);
    }

    @Instead(REGISTRY + "getHolderOrThrow")
    public static <T> Holder.Reference<T> holder(Registry<T> registry, ResourceKey<T> key) {
        return registry.getOrThrow(key);
    }

    @Instead(REGISTRY + "getHolder")
    public static <T> Optional<Holder.Reference<T>> find(Registry<T> registry, ResourceKey<T> key) {
        return registry.get(key);
    }

    @Instead(REGISTRY + "getHolder")
    public static <T> Optional<Holder.Reference<T>> find(Registry<T> registry, Identifier id) {
        return registry.get(id);
    }

    @Instead(REGISTRY + "holders")
    public static <T> Stream<Holder.Reference<T>> holders(Registry<T> registry) {
        return StreamSupport.stream(registry.holders().spliterator(), false);
    }

    @Instead(REGISTRY + "asLookup")
    public static <T> HolderLookup.RegistryLookup<T> lookup(Registry<T> registry) {
        return registry;
    }

    @Instead(REGISTRY + "asTagAddingLookup")
    public static <T> HolderLookup.RegistryLookup<T> addingLookup(Registry<T> registry) {
        return registry;
    }

    @Instead("net/minecraft/core/RegistryAccess.registry")
    public static <E> Optional<Registry<E>> registry(RegistryAccess access,
            ResourceKey<? extends Registry<? extends E>> key) {
        return access.lookup(key);
    }

    @Instead("net/minecraft/core/RegistryAccess.registryOrThrow")
    public static <E> Registry<E> registryOrThrow(RegistryAccess access,
            ResourceKey<? extends Registry<? extends E>> key) {
        return access.lookupOrThrow(key);
    }

    @Instead("net/minecraft/core/HolderGetter$Provider.get")
    public static <T> Optional<Holder.Reference<T>> find(net.minecraft.core.HolderGetter.Provider provider,
            ResourceKey<? extends Registry<? extends T>> registry, ResourceKey<T> key) {
        return provider.lookup(registry).flatMap(entries -> entries.get(key));
    }
}
