package octo.game.item;

import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.util.StringRepresentable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import octo.game.data.Access;
import octo.game.registry.OldJson;
import studios.milkdromeda.octo.bridge.DataMigration;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Recipes as they were until 1.20.2: read from JSON by the serializer itself,
 * each knowing its own name, and asked about a container.
 */
public final class OldRecipes {
    private static final StringRepresentable.EnumCodec<CraftingBookCategory> CATEGORY =
            StringRepresentable.fromEnum(CraftingBookCategory::values);

    /** Declared as any codec now; mods ask it for a category by name. */
    @Instead(value = "net/minecraft/world/item/crafting/CraftingBookCategory.CODEC", kind = Instead.Kind.READ)
    public static StringRepresentable.EnumCodec<CraftingBookCategory> category() {
        return CATEGORY;
    }

    private static final String MANAGER = "net/minecraft/world/item/crafting/RecipeManager.";
    private static final String RECIPE = "net/minecraft/world/item/crafting/Recipe.";
    private static final String BEFORE_HOLDERS = "1.20.2";

    private OldRecipes() {
    }

    // ------------------------------------------------------------ serializers

    /**
     * The serializer a mod's own kind of one from before codecs amounts to, or
     * {@code null} when it is none. Its methods are known by what they take:
     * the names they were compiled with are the mod's affair.
     */
    public static RecipeSerializer<?> serializer(Object old) {
        Method json = method(old.getClass(), Recipe.class, Identifier.class, JsonObject.class);
        Method read = method(old.getClass(), Recipe.class, Identifier.class, FriendlyByteBuf.class);
        Method write = method(old.getClass(), void.class, FriendlyByteBuf.class, Recipe.class);
        return json == null ? null : new RecipeSerializer<>(new Reading(old, json), StreamCodec.of((buffer, recipe) -> {
            buffer.writeIdentifier(id(recipe));
            invoke(write, old, buffer, recipe);
        }, (RegistryFriendlyByteBuf buffer) -> (Recipe<?>) invoke(read, old, buffer.readIdentifier(), buffer)));
    }

    private static Method method(Class<?> type, Class<?> result, Class<?>... takes) {
        Method found = null;

        for (Method method : type.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();

            if (parameters.length != takes.length || !(result == void.class ? method.getReturnType() == void.class
                    : result.isAssignableFrom(method.getReturnType()) || method.getReturnType().isInterface())) {
                continue;
            }

            boolean fits = true;

            for (int i = 0; i < takes.length; i++) {
                fits &= parameters[i].isAssignableFrom(takes[i]);
            }

            // The one compiled for the erased types, where there are two.
            if (fits && parameters[0] != Object.class && (found == null || method.isBridge())) {
                found = method;
            }
        }

        if (found != null) {
            found.setAccessible(true);
        }

        return found;
    }

    private static Object invoke(Method method, Object of, Object... values) {
        try {
            return method.invoke(of, values);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException known ? known : new JsonParseException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The name a recipe has for itself. */
    private static Identifier id(Recipe<?> recipe) {
        for (Method method : recipe.getClass().getMethods()) {
            if (method.getParameterCount() == 0 && method.getReturnType() == Identifier.class) {
                method.setAccessible(true);
                return (Identifier) invoke(method, recipe);
            }
        }

        return Identifier.withDefaultNamespace("unnamed");
    }

    /** Has the serializer read a recipe's JSON, which comes with what the file was and was called. */
    private static final class Reading extends MapCodec<Recipe<?>> {
        private final Object serializer;
        private final Method json;

        Reading(Object serializer, Method json) {
            this.serializer = serializer;
            this.json = json;
        }

        @Override
        public <O> DataResult<Recipe<?>> decode(DynamicOps<O> ops, MapLike<O> input) {
            return OldJson.reading(ops, ops.createMap(input.entries()), object -> {
                JsonElement name = object.remove(DataMigration.RECIPE_ID);
                JsonElement file = object.remove(DataMigration.RECIPE_JSON);
                return (Recipe<?>) invoke(json, serializer,
                        Identifier.parse(name == null ? "octo:unnamed" : name.getAsString()),
                        file == null ? object : JsonParser.parseString(file.getAsString()).getAsJsonObject());
            });
        }

        @Override
        public <O> RecordBuilder<O> encode(Recipe<?> recipe, DynamicOps<O> ops, RecordBuilder<O> prefix) {
            return prefix.withErrorsFrom(DataResult.error(() -> recipe + " is only ever read"));
        }

        @Override
        public <O> Stream<O> keys(DynamicOps<O> ops) {
            return Stream.empty();
        }
    }

    // ------------------------------------------------- what they are read from

    @Instead("net/minecraft/world/item/crafting/Ingredient.fromJson")
    public static Ingredient ingredient(JsonElement json) {
        return ingredient(json, true);
    }

    @Instead("net/minecraft/world/item/crafting/Ingredient.fromJson")
    public static Ingredient ingredient(JsonElement json, boolean allowEmpty) {
        if (json == null || json.isJsonNull()) {
            throw new JsonParseException("Item cannot be null");
        }

        List<HolderSet<Item>> parts = new ArrayList<>();
        collect(json, parts);

        if (parts.isEmpty()) {
            throw new JsonParseException("No item in " + json);
        }

        return Ingredient.of(parts.size() == 1 ? parts.get(0) : new AnyOf(List.copyOf(parts)));
    }

    private static void collect(JsonElement json, List<HolderSet<Item>> into) {
        if (json instanceof JsonArray array) {
            array.forEach(one -> collect(one, into));
        } else if (json instanceof JsonPrimitive name) {
            into.add(OldJson.read(Ingredient.NON_AIR_HOLDER_SET_CODEC, DataMigration.named(name)));
        } else if (json instanceof JsonObject object) {
            // Forge's own kinds: what each is made of, without what else they ask.
            for (String key : new String[] { "item", "items", "tag", "ingredient", "children", "base", "value" }) {
                if (object.has(key)) {
                    JsonElement inner = object.get(key);
                    collect(key.equals("tag") ? new JsonPrimitive("#" + inner.getAsString()) : inner, into);
                    return;
                }
            }
        }
    }

    /** Any of several sets, one of which may be a tag that is not known yet. */
    private static final class AnyOf extends HolderSet.ListBacked<Item> {
        private final List<HolderSet<Item>> parts;

        AnyOf(List<HolderSet<Item>> parts) {
            this.parts = parts;
        }

        @Override
        protected List<Holder<Item>> contents() {
            return parts.stream().flatMap(HolderSet::stream).distinct().toList();
        }

        @Override
        public boolean isBound() {
            return parts.stream().allMatch(HolderSet::isBound);
        }

        @Override
        public com.mojang.datafixers.util.Either<net.minecraft.tags.TagKey<Item>, List<Holder<Item>>> unwrap() {
            return com.mojang.datafixers.util.Either.right(contents());
        }

        @Override
        public boolean contains(Holder<Item> value) {
            return parts.stream().anyMatch(part -> part.contains(value));
        }

        @Override
        public Optional<net.minecraft.tags.TagKey<Item>> unwrapKey() {
            return Optional.empty();
        }
    }

    @Instead("net/minecraft/world/item/crafting/ShapedRecipe.itemStackFromJson")
    public static ItemStack stack(JsonObject json) {
        return OldJson.read(ItemStack.CODEC, DataMigration.stack(json));
    }

    @Instead("net/minecraft/world/item/crafting/ShapedRecipe.itemFromJson")
    public static Item item(JsonObject json) {
        return stack(json).getItem();
    }

    // ------------------------------------------------------ what they match

    /** Whether a recipe is for what is in a container. */
    @Instead(RECIPE + "matches")
    @SuppressWarnings("unchecked")
    public static boolean matches(Recipe<?> recipe, Container container, Level level) {
        try {
            return recipe instanceof ContainerRecipe old ? old.matches(container, level)
                    : ((Recipe<RecipeInput>) recipe).matches(Inputs.input(container, recipe.getType()), level);
        } catch (ClassCastException e) {
            return false;
        }
    }

    @Instead(RECIPE + "assemble")
    @SuppressWarnings("unchecked")
    public static ItemStack assemble(Recipe<?> recipe, Container container, RegistryAccess registries) {
        return recipe instanceof ContainerAssembly old ? old.assemble(container, registries)
                : ((Recipe<RecipeInput>) recipe).assemble(Inputs.input(container, recipe.getType()));
    }

    @Instead(RECIPE + "getRemainingItems")
    public static NonNullList<ItemStack> remaining(Recipe<?> recipe, Container container) {
        if (recipe instanceof ContainerRemains old) {
            return old.getRemainingItems(container);
        }

        if (recipe instanceof CraftingRecipe crafting
                && Inputs.input(container, recipe.getType()) instanceof CraftingInput input) {
            return crafting.getRemainingItems(input);
        }

        NonNullList<ItemStack> left = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);

        for (int i = 0; i < left.size(); i++) {
            left.set(i, Stacks.remainder(container.getItem(i)));
        }

        return left;
    }

    private static Stream<RecipeHolder<?>> matching(RecipeManager recipes, RecipeType<?> type, Container container,
            Level level) {
        return recipes.getRecipes().stream().filter(holder -> holder.value().getType() == type
                && matches(holder.value(), container, level));
    }

    @Instead(MANAGER + "getRecipesFor")
    public static List<?> holders(RecipeManager recipes, RecipeType<?> type, Container container, Level level) {
        return matching(recipes, type, container, level).toList();
    }

    @Instead(MANAGER + "getRecipeFor")
    public static Optional<?> holder(RecipeManager recipes, RecipeType<?> type, Container container, Level level) {
        return matching(recipes, type, container, level).findFirst();
    }

    @Instead(MANAGER + "getRemainingItemsFor")
    public static NonNullList<ItemStack> remaining(RecipeManager recipes, RecipeType<?> type, Container container,
            Level level) {
        Optional<RecipeHolder<?>> found = matching(recipes, type, container, level).findFirst();

        if (found.isPresent()) {
            return remaining(found.get().value(), container);
        }

        NonNullList<ItemStack> same = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);

        for (int i = 0; i < same.size(); i++) {
            same.set(i, container.getItem(i));
        }

        return same;
    }

    // Until 1.20.2 each of these answered the recipe itself.

    @Instead(value = MANAGER + "getRecipesFor", before = BEFORE_HOLDERS)
    public static List<?> recipes(RecipeManager recipes, RecipeType<?> type, Container container, Level level) {
        return matching(recipes, type, container, level).map(RecipeHolder::value).toList();
    }

    @Instead(value = MANAGER + "getRecipeFor", before = BEFORE_HOLDERS)
    public static Optional<?> recipe(RecipeManager recipes, RecipeType<?> type, Container container, Level level) {
        return matching(recipes, type, container, level).findFirst().map(RecipeHolder::value);
    }

    @Instead(value = MANAGER + "getAllRecipesFor", before = BEFORE_HOLDERS)
    public static List<?> recipes(RecipeManager recipes, RecipeType<?> type) {
        List<Recipe<?>> all = new ArrayList<>();
        recipes.getRecipes().forEach(holder -> {
            if (holder.value().getType() == type) {
                all.add(holder.value());
            }
        });
        return all;
    }

    @Instead(value = MANAGER + "getRecipes", before = BEFORE_HOLDERS)
    public static Collection<?> recipes(RecipeManager recipes) {
        return recipes.getRecipes().stream().map(RecipeHolder::value).toList();
    }

    @Instead(value = MANAGER + "byKey", before = BEFORE_HOLDERS)
    public static Optional<?> recipe(RecipeManager recipes, Identifier id) {
        return recipes.byKey(ResourceKey.create(Registries.RECIPE, id)).map(RecipeHolder::value);
    }

    @Instead(value = MANAGER + "createCheck", before = BEFORE_HOLDERS)
    public static RecipeManager.CachedCheck<?, ?> check(RecipeType<?> type) {
        return new Check<>(type);
    }

    @Instead(value = "net/minecraft/world/item/crafting/RecipeManager$CachedCheck.getRecipeFor",
            before = BEFORE_HOLDERS)
    public static Optional<?> recipe(RecipeManager.CachedCheck<?, ?> check, Container container, Level level) {
        return check instanceof Check<?, ?> old && level instanceof ServerLevel server
                ? recipe(server.recipeAccess(), old.type(), container, level) : Optional.empty();
    }

    private record Check<I extends RecipeInput, T extends Recipe<I>>(RecipeType<?> type)
            implements RecipeManager.CachedCheck<I, T> {
        @Override
        @SuppressWarnings("unchecked")
        public Optional<RecipeHolder<T>> getRecipeFor(I input, ServerLevel level) {
            return level.recipeAccess().getRecipeFor((RecipeType<T>) type, input, level);
        }
    }
}
