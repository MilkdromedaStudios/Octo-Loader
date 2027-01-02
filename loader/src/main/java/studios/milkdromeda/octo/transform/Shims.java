package studios.milkdromeda.octo.transform;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.objectweb.asm.Type;
import studios.milkdromeda.octo.transform.bridge.BridgeRelease;

/**
 * Members a library removed, rebuilt from what it has now.
 *
 * <p>Some removals are not renames and have no new shape a call can simply be
 * pointed at, but the old behaviour is a line or two of the new API.
 * DataFixerUpper is the one every mod touches: {@code DataResult.get()},
 * which handed back an {@code Either} of the value or the error, went in 1.20.5
 * along with {@code getOrThrow(boolean, Consumer)} and {@code error(String)},
 * and codec code written before then calls all three. A default there is a
 * null {@code Either} one call later — Jade's config codecs failed on exactly
 * that — where the shim answers what the old method did.
 *
 * <p>A shim is a public static method here. It takes the receiver first, as
 * {@code Object}, for an instance method, and the owner's {@code Class} last
 * for a static one; references are passed as {@code Object} and results come
 * back as {@code Object}, cast to what the caller expects at the call site.
 * The library is reached by reflection, since Octo is not built against it.
 */
public final class Shims {
    private static final String OWNER = "studios/milkdromeda/octo/transform/Shims";

    private static final String ENUM_PROPERTY = "net/minecraft/world/level/block/state/properties/EnumProperty";
    private static final String MAKES_ENUM_PROPERTY = ")L" + ENUM_PROPERTY + ";";

    /** What the mod called, in today's class names, to the shim that answers it. */
    private static final String NBT = "net/minecraft/nbt/";
    private static final String NBT_UTILS = NBT + "NbtUtils";
    private static final String COMPOUND = NBT + "CompoundTag";
    private static final String PROVIDER = "net/minecraft/core/HolderLookup$Provider";
    private static final String CRAFTING = "net/minecraft/world/item/crafting/";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState";
    private static final String INGREDIENT = "net/minecraft/world/item/crafting/Ingredient";
    private static final String SIZED_FLUID = "net/neoforged/neoforge/fluids/crafting/SizedFluidIngredient";
    private static final String CUSTOM_INGREDIENT = "net/neoforged/neoforge/common/crafting/ICustomIngredient";
    private static final String ITEM_PREDICATE = "net/minecraft/advancements/predicates/ItemPredicate$Builder";
    private static final String VOXEL_SHAPE = "net/minecraft/world/phys/shapes/VoxelShape";
    private static final String RECIPE_MANAGER = CRAFTING + "RecipeManager";
    private static final String TOOL_RULE = "net/minecraft/world/item/component/Tool$Rule";
    private static final String MODEL_MANAGER = "net/minecraft/client/resources/model/ModelManager";
    private static final String MODEL_LOCATION = "net/minecraft/client/resources/model/ModelResourceLocation";
    private static final String BLOCK_MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";
    private static final String OLD_BLOCK_MODEL = "net/minecraft/client/renderer/block/model/BlockStateModel";
    private static final String NEO_MODEL_EVENT = "net/neoforged/neoforge/client/event/ModelEvent";
    private static final String FORGE_MODEL_EVENT = "net/minecraftforge/client/event/ModelEvent";
    private static final String QUAD = "net/minecraft/client/resources/model/geometry/BakedQuad";
    private static final String BUFFER_BUILDER = "com/mojang/blaze3d/vertex/BufferBuilder";
    private static final String RENDER_TYPE_NAME = "net/minecraft/client/renderer/rendertype/RenderType";
    private static final String SPRITE = "net/minecraft/client/renderer/texture/TextureAtlasSprite";
    private static final String GUI_LAYERS_EVENT = "net/neoforged/neoforge/client/event/RegisterGuiLayersEvent";
    private static final String TOOLTIP_COMPONENT =
            "net/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent";
    private static final String ID = "Lnet/minecraft/resources/Identifier;";
    private static final String LAYERED_DRAW = "Lnet/minecraft/client/gui/LayeredDraw$Layer;";

    private static final Map<String, String> SHIMS = Map.ofEntries(
            // A Forge mod handing a DeferredRegister its bus: Forge 66 takes a
            // bus group instead, and Octo fills the register itself.
            Map.entry("net/minecraftforge/registries/DeferredRegister.register(Lnet/minecraftforge/eventbus/api/"
                    + "IEventBus;)V", "forgeDeferredRegister"),
            // Forge's channel of 1.13 to 1.20.1, which Octo carries.
            Map.entry("net/minecraftforge/network/NetworkRegistry.newSimpleChannel(Lnet/minecraft/resources/Identifier;"
                    + "Ljava/util/function/Supplier;Ljava/util/function/Predicate;Ljava/util/function/Predicate;)"
                    + "Lnet/minecraftforge/network/simple/SimpleChannel;", "forgeSimpleChannel"),
            Map.entry("net/minecraftforge/network/PacketDistributor$TargetPoint.p(DDDDLnet/minecraft/resources/"
                    + "ResourceKey;)Ljava/util/function/Supplier;", "forgeTargetPoint"),
            Map.entry("net/minecraftforge/network/NetworkDirection.getReceptionSide()"
                    + "Lnet/minecraftforge/fml/LogicalSide;", "forgeReceptionSide"),
            // An entity's synced data, defined on the data itself until 1.20.5.
            Map.entry("net/minecraft/network/syncher/SynchedEntityData.define(Lnet/minecraft/network/syncher/"
                    + "EntityDataAccessor;Ljava/lang/Object;)V", "entityDataDefine"),
            // An effect's attribute modifier, named by a UUID's text and given
            // the attribute itself until 1.20.5; by an id, and its holder, since.
            Map.entry("net/minecraft/world/effect/MobEffect.addAttributeModifier(Lnet/minecraft/world/entity/ai/"
                    + "attributes/Attribute;Ljava/lang/String;DLnet/minecraft/world/entity/ai/attributes/"
                    + "AttributeModifier$Operation;)Lnet/minecraft/world/effect/MobEffect;", "effectAttributeModifier"),
            Map.entry("com/mojang/serialization/DataResult.get()Lcom/mojang/datafixers/util/Either;", "dataResultGet"),
            Map.entry("com/mojang/serialization/DataResult.getOrThrow(ZLjava/util/function/Consumer;)Ljava/lang/Object;",
                    "dataResultGetOrThrow"),
            Map.entry("com/mojang/serialization/DataResult.error(Ljava/lang/String;)"
                    + "Lcom/mojang/serialization/DataResult;", "dataResultError"),
            Map.entry("com/mojang/serialization/DataResult.error(Ljava/lang/String;Ljava/lang/Object;)"
                    + "Lcom/mojang/serialization/DataResult;", "dataResultErrorWithPartial"),
            // DirectionProperty's factories, called on EnumProperty once the
            // class itself has been relinked there.
            Map.entry(ENUM_PROPERTY + ".create(Ljava/lang/String;" + MAKES_ENUM_PROPERTY, "directionProperty"),
            Map.entry(ENUM_PROPERTY + ".create(Ljava/lang/String;Ljava/util/function/Predicate;"
                    + MAKES_ENUM_PROPERTY, "directionPropertyWhere"),
            Map.entry(ENUM_PROPERTY + ".create(Ljava/lang/String;[Lnet/minecraft/core/Direction;"
                    + MAKES_ENUM_PROPERTY, "directionPropertyOf"),
            Map.entry(ENUM_PROPERTY + ".create(Ljava/lang/String;Ljava/util/Collection;" + MAKES_ENUM_PROPERTY,
                    "directionPropertyFrom"),
            // The NBT helpers 1.21.5 dropped for codecs.
            Map.entry(NBT_UTILS + ".writeBlockPos(Lnet/minecraft/core/BlockPos;)L" + NBT + "Tag;", "nbtWriteBlockPos"),
            Map.entry(NBT_UTILS + ".readBlockPos(L" + COMPOUND + ";Ljava/lang/String;)Ljava/util/Optional;",
                    "nbtReadBlockPos"),
            Map.entry(NBT_UTILS + ".createUUID(Ljava/util/UUID;)L" + NBT + "IntArrayTag;", "nbtCreateUuid"),
            Map.entry(NBT_UTILS + ".loadUUID(L" + NBT + "Tag;)Ljava/util/UUID;", "nbtLoadUuid"),
            Map.entry(COMPOUND + ".putUUID(Ljava/lang/String;Ljava/util/UUID;)V", "compoundPutUuid"),
            Map.entry(COMPOUND + ".getUUID(Ljava/lang/String;)Ljava/util/UUID;", "compoundGetUuid"),
            Map.entry(COMPOUND + ".hasUUID(Ljava/lang/String;)Z", "compoundHasUuid"),
            Map.entry(COMPOUND + ".putIntArray(Ljava/lang/String;Ljava/util/List;)V", "compoundPutIntList"),
            Map.entry(NBT + "Tag.getAsString()Ljava/lang/String;", "tagAsString"),
            Map.entry(NBT + "StringTag.getAsString()Ljava/lang/String;", "tagAsString"),
            Map.entry(NBT + "CompoundTag.getAsString()Ljava/lang/String;", "tagAsString"),
            Map.entry(NBT + "TagParser.parseTag(Ljava/lang/String;)L" + COMPOUND + ";", "tagParserParseTag"),
            // Item and fluid stacks, saved and read through their codecs since 1.21.5.
            Map.entry("net/minecraft/world/item/ItemStack.saveOptional(L" + PROVIDER + ";)L" + NBT + "Tag;", "stackSaveOptional"),
            Map.entry("net/minecraft/world/item/ItemStack.save(L" + PROVIDER + ";)L" + NBT + "Tag;", "stackSave"),
            Map.entry("net/minecraft/world/item/ItemStack.save(L" + PROVIDER + ";L" + NBT + "Tag;)L" + NBT + "Tag;", "stackSaveInto"),
            Map.entry("net/minecraft/world/item/ItemStack.parse(L" + PROVIDER + ";L" + NBT + "Tag;)Ljava/util/Optional;", "stackParse"),
            Map.entry("net/minecraft/world/item/ItemStack.parseOptional(L" + PROVIDER + ";L" + COMPOUND + ";)Lnet/minecraft/world/item/ItemStack;", "stackParseOptional"),
            // A tooltip line as mods drew one before 26.x: its height with no
            // font, and its text through a matrix and a buffer source; now each
            // takes the font, and text is drawn into the frame being collected.
            Map.entry(TOOLTIP_COMPONENT + ".getHeight()I", "tooltipHeight"),
            Map.entry(TOOLTIP_COMPONENT + ".renderText(Lnet/minecraft/client/gui/Font;IILorg/joml/Matrix4f;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;)V", "tooltipRenderText"),
            // HUD layers as NeoForge took them before 26.x, drawing on a
            // GuiGraphics: made layers of this version (Create's goggles overlay).
            Map.entry(GUI_LAYERS_EVENT + ".registerAbove(" + ID + ID + LAYERED_DRAW + ")V", "guiLayerRegisterAbove"),
            Map.entry(GUI_LAYERS_EVENT + ".registerBelow(" + ID + ID + LAYERED_DRAW + ")V", "guiLayerRegisterBelow"),
            Map.entry(GUI_LAYERS_EVENT + ".registerAboveAll(" + ID + LAYERED_DRAW + ")V", "guiLayerRegisterAboveAll"),
            Map.entry(GUI_LAYERS_EVENT + ".registerBelowAll(" + ID + LAYERED_DRAW + ")V", "guiLayerRegisterBelowAll"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.saveOptional(L" + PROVIDER + ";)L" + NBT + "Tag;", "stackSaveOptional"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.save(L" + PROVIDER + ";)L" + NBT + "Tag;", "stackSave"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.save(L" + PROVIDER + ";L" + NBT + "Tag;)L" + NBT + "Tag;", "stackSaveInto"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.parse(L" + PROVIDER + ";L" + NBT + "Tag;)Ljava/util/Optional;", "stackParse"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.parseOptional(L" + PROVIDER + ";L" + COMPOUND + ";)Lnet/neoforged/neoforge/fluids/FluidStack;", "stackParseOptional"),
            // Recipes, looked up by key and through the level's recipe access since 1.21.2.
            Map.entry("net/minecraft/world/level/Level.getRecipeManager()L" + RECIPE_MANAGER + ";", "levelRecipeManager"),
            Map.entry("net/minecraft/server/level/ServerLevel.getRecipeManager()L" + RECIPE_MANAGER + ";",
                    "levelRecipeManager"),
            Map.entry(CRAFTING + "RecipeHolder.id()Lnet/minecraft/resources/Identifier;", "recipeHolderId"),
            Map.entry(CRAFTING + "RecipeType.simple(Lnet/minecraft/resources/Identifier;)L" + CRAFTING + "RecipeType;",
                    "recipeTypeSimple"),
            Map.entry(RECIPE_MANAGER + ".byKey(Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;",
                    "recipeManagerByKey"),
            Map.entry(RECIPE_MANAGER + ".getAllRecipesFor(L" + CRAFTING + "RecipeType;)Ljava/util/List;",
                    "recipeManagerAllFor"),
            Map.entry(RECIPE_MANAGER + ".getRecipesFor(L" + CRAFTING + "RecipeType;L" + CRAFTING
                    + "RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/List;", "recipeManagerMatching"),
            // NeoForge's own patch to the game: the order its registries were
            // made in, which is the order NeoForge registers mods' content in.
            // Without it the order was alphabetical, blocks came before sound
            // events, and every block that plays its own sound failed.
            Map.entry("net/minecraft/core/registries/BuiltInRegistries.getVanillaRegistrationOrder()Ljava/util/Set;",
                    "vanillaRegistrationOrder"),
            // NeoForge's and Forge's tag factories, patched into the game's tag
            // classes. Every mod tag made through one was a null, and the
            // first block asked whether it was in it ended the server.
            tagFactory("ItemTags"),
            tagFactory("BlockTags"),
            tagFactory("FluidTags"),
            tagFactory("EntityTypeTags"),
            tagFactory("BiomeTags"),
            Map.entry("net/minecraft/world/item/DyeColor.getTag()Lnet/minecraft/tags/TagKey;", "dyeColorTag"),
            // Interaction results became a sealed type in 1.21.2; a right click that
            // succeeded on its side answered sidedSuccess(isClientSide).
            Map.entry("net/minecraft/world/InteractionResult.sidedSuccess(Z)Lnet/minecraft/world/InteractionResult;",
                    "interactionSidedSuccess"),
            // The screen moved from Minecraft to its Gui in 26.1: a mod opening
            // its screen with minecraft.setScreen(...) opened nothing.
            Map.entry("net/minecraft/client/Minecraft.setScreen(Lnet/minecraft/client/gui/screens/Screen;)V",
                    "minecraftSetScreen"),
            // A task queued for the game's thread: tell(task) until 26.x,
            // schedule(task) now. Catnip opens every Create screen this way.
            Map.entry("net/minecraft/util/thread/BlockableEventLoop.tell(Ljava/lang/Runnable;)V", "eventLoopTell"),
            // NeoForge's patch names an order-independent-transparency pipeline
            // set by an Identifier; the game's own builder takes a string.
            // NeoForge's own pipelines are made so, and a null there stopped
            // every NeoForge mod that touches them (Iris) from starting.
            Map.entry("net/minecraft/client/renderer/oit/OitPipelineSet.builder(Lnet/minecraft/resources/Identifier;"
                    + "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline$Builder;)"
                    + "Lnet/minecraft/client/renderer/oit/OitPipelineSet$Builder;", "oitPipelineBuilder"),
            // NeoForge's patch to the game's language manager: the language
            // chosen, as a Java locale. Catnip wraps every line of Create's
            // config with it, and a null there stopped the screen opening.
            Map.entry("net/minecraft/client/resources/language/LanguageManager.getJavaLocale()Ljava/util/Locale;",
                    "languageJavaLocale"),
            // NeoForge's patch gives the game's fluid model a fluid tint source;
            // the game's own model has a block tint source. Sodium tints every
            // fluid with the patched one, and a null drew all water black.
            Map.entry("net/minecraft/client/renderer/block/FluidModel.fluidTintSource()"
                    + "Lnet/neoforged/neoforge/client/fluid/FluidTintSource;", "fluidModelTintSource"),
            // The item renderer, gone in 26.x: Octo carries one that draws the new way.
            Map.entry("net/minecraft/client/Minecraft.getItemRenderer()"
                    + "Lnet/minecraft/client/renderer/entity/ItemRenderer;", "minecraftItemRenderer"),
            // ChatFormatting kept only its legacy codes in 26.x; its colours went to
            // TextColor. Create's railway command read white's at class load, and
            // a null there kept every Create command from registering.
            Map.entry("net/minecraft/ChatFormatting.getColor()Ljava/lang/Integer;", "chatFormattingColor"),
            Map.entry("net/minecraft/ChatFormatting.getById(I)Lnet/minecraft/ChatFormatting;", "chatFormattingById"),
            // An entity's server, gone from entities in 26.x: its level's. Create
            // loads its train network and checks advancements through it, and a
            // null there failed both as every player logged in.
            Map.entry("net/minecraft/world/entity/Entity.getServer()Lnet/minecraft/server/MinecraftServer;",
                    "entityServer"),
            Map.entry("net/minecraft/world/entity/player/Player.getServer()Lnet/minecraft/server/MinecraftServer;",
                    "entityServer"),
            Map.entry("net/minecraft/server/level/ServerPlayer.getServer()Lnet/minecraft/server/MinecraftServer;",
                    "entityServer"),
            // Armour's item properties, made by its material until 1.21.5 and by
            // the properties themselves since. The ArmorItem added back from
            // 1.21.3 builds its item so, and a null there failed every armour
            // item Create has: diving gear, backtanks, cardboard armour.
            Map.entry("net/minecraft/world/item/equipment/ArmorMaterial.humanoidProperties("
                    + "Lnet/minecraft/world/item/Item$Properties;Lnet/minecraft/world/item/equipment/ArmorType;)"
                    + "Lnet/minecraft/world/item/Item$Properties;", "armorHumanoidProperties"),
            // The render thread's tesselator, which Octo carries for 26.x.
            Map.entry("com/mojang/blaze3d/systems/RenderSystem.renderThreadTesselator()"
                    + "Lcom/mojang/blaze3d/vertex/Tesselator;", "renderThreadTesselator"),
            Map.entry("net/minecraft/client/Minecraft.tell(Ljava/lang/Runnable;)V", "eventLoopTell"),
            Map.entry("net/minecraft/server/MinecraftServer.tell(Ljava/lang/Runnable;)V", "eventLoopTell"),
            // Tool rules named a block tag until 26.x, which takes the blocks themselves.
            Map.entry(TOOL_RULE + ".minesAndDrops(Lnet/minecraft/tags/TagKey;F)L" + TOOL_RULE + ";",
                    "toolRuleMinesAndDrops"),
            Map.entry(TOOL_RULE + ".deniesDrops(Lnet/minecraft/tags/TagKey;)L" + TOOL_RULE + ";", "toolRuleDeniesDrops"),
            // And the blocks themselves, as a list: every sword's cobweb rule.
            Map.entry(TOOL_RULE + ".minesAndDrops(Ljava/util/List;F)L" + TOOL_RULE + ";", "toolRuleMinesAndDropsList"),
            Map.entry(TOOL_RULE + ".overrideSpeed(Lnet/minecraft/tags/TagKey;F)L" + TOOL_RULE + ";",
                    "toolRuleOverrideSpeed"),
            // NeoForge's and Forge's creative tab builder, patched in beside
            // the game's, which wants a row and column: mods' tabs go in the
            // top row, and the loader's tab sorting places them.
            Map.entry("net/minecraft/world/item/CreativeModeTab.builder()Lnet/minecraft/world/item/CreativeModeTab$Builder;",
                    "creativeTabBuilder"),
            // The block layers a block entity renderer drew moving parts in;
            // 26.x keeps their equivalents for moving blocks in RenderTypes.
            blockLayer("solid", "renderTypeSolid"),
            blockLayer("cutout", "renderTypeCutout"),
            blockLayer("cutoutMipped", "renderTypeCutout"),
            blockLayer("translucent", "renderTypeTranslucent"),
            blockLayer("tripwire", "renderTypeTranslucent"),
            // A pose turned by a quaternion: 26.x turns about a point instead.
            Map.entry("com/mojang/blaze3d/vertex/PoseStack.mulPose(Lorg/joml/Quaternionf;)V", "poseStackRotate"),
            Map.entry("com/mojang/blaze3d/vertex/PoseStack.mulPose(Lorg/joml/Quaternionfc;)V", "poseStackRotate"),
            // And the list of them, which mods build a buffer per layer from.
            Map.entry(RENDER_TYPE_NAME + ".chunkBufferLayers()Ljava/util/List;", "renderTypeLayers"),
            // The game's block renderer, gone with 26.x's models; the one
            // added back from the mod's release is answered by LegacyModels.
            Map.entry("net/minecraft/client/Minecraft.getBlockRenderer()"
                    + "Lnet/minecraft/client/renderer/block/BlockRenderDispatcher;", "blockRenderer"),
            // Models asked for by name, and every baked model by its location:
            // answered from what ExtraModels loaded with the game's models.
            Map.entry(MODEL_MANAGER + ".getModel(L" + MODEL_LOCATION + ";)L" + BLOCK_MODEL + ";", "modelManagerModel"),
            Map.entry(MODEL_MANAGER + ".getModel(Lnet/minecraft/resources/Identifier;)L" + BLOCK_MODEL + ";",
                    "modelManagerModel"),
            Map.entry(MODEL_MANAGER + ".getMissingModel()L" + BLOCK_MODEL + ";", "modelManagerMissing"),
            // A registry as a lookup: since 1.21.2 a registry is one itself.
            Map.entry("net/minecraft/core/Registry.asLookup()Lnet/minecraft/core/HolderLookup$RegistryLookup;",
                    "registryAsLookup"),
            Map.entry("net/minecraft/core/DefaultedRegistry.asLookup()Lnet/minecraft/core/HolderLookup$RegistryLookup;",
                    "registryAsLookup"),
            Map.entry("net/minecraft/core/WritableRegistry.asLookup()Lnet/minecraft/core/HolderLookup$RegistryLookup;",
                    "registryAsLookup"),
            // Saved data made from a factory and a name, as it was until
            // 1.21.5: a SavedDataType made from them (SavedDataFactories).
            savedData("SavedDataStorage", "computeIfAbsent", "savedDataComputeIfAbsent"),
            savedData("DimensionDataStorage", "computeIfAbsent", "savedDataComputeIfAbsent"),
            savedData("SavedDataStorage", "get", "savedDataGet"),
            savedData("DimensionDataStorage", "get", "savedDataGet"),
            // Entity types built from a name and made without a reason, as
            // before 1.21.2: every older mod's entities came out null.
            Map.entry("net/minecraft/world/entity/EntityType$Builder.build(Ljava/lang/String;)"
                    + "Lnet/minecraft/world/entity/EntityType;", "entityTypeBuild"),
            Map.entry("net/minecraft/world/entity/EntityType.create(Lnet/minecraft/world/level/Level;)"
                    + "Lnet/minecraft/world/entity/Entity;", "entityTypeCreate"),
            // Shapes worked out per state: a map until 1.21.2, a function since.
            Map.entry("net/minecraft/world/level/block/Block.getShapeForEachState(Ljava/util/function/Function;)"
                    + "Lcom/google/common/collect/ImmutableMap;", "blockShapesByState"),
            // A state's occlusion shapes, asked of a level and position until
            // 1.21.2. The new forms read a cache filled once the block is
            // registered; a block asking in its own constructor (Copycats+)
            // got null, so these work it out from the block when it is empty.
            Map.entry(STATE + ".getOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)"
                    + "L" + VOXEL_SHAPE + ";", "stateOcclusionShape"),
            Map.entry(STATE + ".getFaceOcclusionShape(Lnet/minecraft/world/level/BlockGetter;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)L" + VOXEL_SHAPE + ";",
                    "stateFaceOcclusionShape"),
            // A palette asked for an id without saying what to do when full:
            // 26.x wants a resize callback. Defaulted, every block of a saved
            // Create contraption was entry 0 of an empty palette.
            Map.entry("net/minecraft/world/level/chunk/HashMapPalette.idFor(Ljava/lang/Object;)I", "paletteIdFor"),
            // An item predicate's items or tag, looked up in a registry the
            // caller now names; the game's own item registry is that one.
            Map.entry(ITEM_PREDICATE + ".of([Lnet/minecraft/world/level/ItemLike;)L" + ITEM_PREDICATE + ";",
                    "itemPredicateOfItems"),
            Map.entry(ITEM_PREDICATE + ".of(Lnet/minecraft/tags/TagKey;)L" + ITEM_PREDICATE + ";",
                    "itemPredicateOfTag"),
            // NeoForge's patch to the shaped pattern: a larger grid allowed.
            Map.entry("net/minecraft/world/item/crafting/ShapedRecipePattern.setCraftingSize(II)V", "craftingSize"),
            // Ingredients made the 1.21.1 way, from stacks or an item tag; and
            // NeoForge's sized fluid ingredients from a tag or a fluid stack.
            // Defaulted, Create's sequenced assembly recipes were each a
            // compound of nulls, and none of them loaded.
            Map.entry(INGREDIENT + ".of([Lnet/minecraft/world/item/ItemStack;)L" + INGREDIENT + ";",
                    "ingredientOfStacks"),
            Map.entry(INGREDIENT + ".of(Lnet/minecraft/tags/TagKey;)L" + INGREDIENT + ";", "ingredientOfTag"),
            // NeoForge's patch to the ingredient: a custom one inside it, and
            // the stacks it accepts as an array, as 1.21.1 had them.
            Map.entry(INGREDIENT + ".<init>(L" + CUSTOM_INGREDIENT + ";)V", "newCustomIngredient"),
            Map.entry(INGREDIENT + ".getCustomIngredient()L" + CUSTOM_INGREDIENT + ";", "ingredientCustom"),
            Map.entry("net/minecraft/core/cauldron/CauldronInteraction.newInteractionMap(Ljava/lang/String;)"
                    + "Lnet/minecraft/core/cauldron/CauldronInteraction$InteractionMap;", "cauldronNewMap"),
            Map.entry("net/minecraft/core/cauldron/CauldronInteraction.newInteractionMap(Ljava/lang/String;)"
                    + "Lnet/minecraft/core/cauldron/CauldronInteraction$Dispatcher;", "cauldronNewMap"),
            Map.entry(INGREDIENT + ".isCustom()Z", "ingredientIsCustom"),
            Map.entry(INGREDIENT + ".isSimple()Z", "ingredientIsSimple"),
            Map.entry(INGREDIENT + ".hasNoItems()Z", "ingredientHasNoItems"),
            Map.entry(INGREDIENT + ".getItems()[Lnet/minecraft/world/item/ItemStack;", "ingredientStacks"),
            Map.entry(INGREDIENT + ".items()[Lnet/minecraft/world/item/ItemStack;", "ingredientStacks"),
            Map.entry(SIZED_FLUID + ".of(Lnet/minecraft/tags/TagKey;I)L" + SIZED_FLUID + ";", "sizedFluidOfTag"),
            Map.entry(SIZED_FLUID + ".of(Lnet/neoforged/neoforge/fluids/FluidStack;)L" + SIZED_FLUID + ";",
                    "sizedFluidOfStack"),
            // NeoForge's public way to name a command argument's class.
            Map.entry("net/minecraft/commands/synchronization/ArgumentTypeInfos.registerByClass(Ljava/lang/Class;"
                    + "Lnet/minecraft/commands/synchronization/ArgumentTypeInfo;)"
                    + "Lnet/minecraft/commands/synchronization/ArgumentTypeInfo;", "argumentRegisterByClass"),
            // NeoForge's patch to the block entity type: the blocks it is for.
            Map.entry("net/minecraft/world/level/block/entity/BlockEntityType.getValidBlocks()Ljava/util/Set;",
                    "blockEntityValidBlocks"),
            // NeoForge's patch to the model location, which the class added
            // back from the game alone does not have: a loose model's location.
            Map.entry(MODEL_LOCATION + ".standalone(Lnet/minecraft/resources/Identifier;)L" + MODEL_LOCATION + ";",
                    "modelLocationStandalone"),
            // The same, named as 1.21.5 to 1.21.11 had the model type, which is
            // where code added back from those releases' tables points.
            Map.entry(MODEL_MANAGER + ".getModel(L" + MODEL_LOCATION + ";)L" + OLD_BLOCK_MODEL + ";",
                    "modelManagerModel"),
            Map.entry(MODEL_MANAGER + ".getMissingModel()L" + OLD_BLOCK_MODEL + ";", "modelManagerMissing"),
            Map.entry("net/minecraft/client/resources/model/ModelBakery.getBakedTopLevelModels()Ljava/util/Map;",
                    "bakedModels"),
            Map.entry(NEO_MODEL_EVENT + "$BakingCompleted.getModels()Ljava/util/Map;", "bakedModels"),
            Map.entry(NEO_MODEL_EVENT + "$ModifyBakingResult.getModels()Ljava/util/Map;", "bakedModels"),
            Map.entry(FORGE_MODEL_EVENT + "$BakingCompleted.getModels()Ljava/util/Map;", "bakedModels"),
            Map.entry(FORGE_MODEL_EVENT + "$ModifyBakingResult.getModels()Ljava/util/Map;", "bakedModels"),
            Map.entry(NEO_MODEL_EVENT + "$RegisterAdditional.register(L" + MODEL_LOCATION + ";)V", "registerModel"),
            Map.entry(NEO_MODEL_EVENT + "$RegisterAdditional.register(Lnet/minecraft/resources/Identifier;)V",
                    "registerModel"),
            Map.entry(FORGE_MODEL_EVENT + "$RegisterAdditional.register(Lnet/minecraft/resources/Identifier;)V",
                    "registerModel"),
            // A baked quad as its vertex data, which 26.x made a record of
            // positions and a material; read and made by LegacyQuads.
            Map.entry(QUAD + ".getVertices()[I", "quadVertices"),
            Map.entry(QUAD + ".getSprite()L" + SPRITE + ";", "quadSprite"),
            Map.entry(QUAD + ".getTintIndex()I", "quadTint"),
            Map.entry(QUAD + ".isTinted()Z", "quadTinted"),
            Map.entry(QUAD + ".isShade()Z", "quadShade"),
            Map.entry(QUAD + ".hasAmbientOcclusion()Z", "quadAmbientOcclusion"),
            Map.entry(QUAD + ".getDirection()Lnet/minecraft/core/Direction;", "quadDirection"),
            Map.entry(QUAD + ".<init>([IILnet/minecraft/core/Direction;L" + SPRITE + ";Z)V", "newQuad"),
            Map.entry(QUAD + ".<init>([IILnet/minecraft/core/Direction;L" + SPRITE + ";ZZ)V", "newQuadWithOcclusion"),
            // A buffer builder made with the draw mode, which 26.x calls a primitive topology.
            Map.entry(BUFFER_BUILDER + ".<init>(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;"
                    + "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;Lcom/mojang/renderpearl/api/vertex/VertexFormat;)V",
                    "newBufferBuilder"),
            Map.entry(BUFFER_BUILDER + ".<init>(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;"
                    + "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;Lcom/mojang/blaze3d/vertex/VertexFormat;)V",
                    "newBufferBuilder"));



    private static final String RENDER_TYPE = "net/minecraft/client/renderer/rendertype/RenderType";

    private static Map.Entry<String, String> blockLayer(String layer, String shim) {
        return Map.entry(RENDER_TYPE + "." + layer + "()L" + RENDER_TYPE + ";", shim);
    }

    private static Map.Entry<String, String> tagFactory(String tags) {
        return Map.entry("net/minecraft/tags/" + tags + ".create(Lnet/minecraft/resources/Identifier;)"
                + "Lnet/minecraft/tags/TagKey;", "tagsCreate");
    }

    private Shims() {
    }

    /** @return the shim's name for this member, or {@code null} when there is none */
    private static final String ITEM = "net/minecraft/world/item/";
    private static final String TIER_D = "L" + ITEM + "Tier;";
    private static final String ITEM_PROPERTIES_D = "L" + ITEM + "Item$Properties;";
    private static final String TOOL_NEW = "(L" + ITEM + "ToolMaterial;FF" + ITEM_PROPERTIES_D + ")V";
    private static final String STACK_D = "Lnet/minecraft/world/item/ItemStack;";
    private static final String INGREDIENT_D = "L" + CRAFTING + "Ingredient;";
    private static final String IDENTIFIER_D = "Lnet/minecraft/resources/Identifier;";
    private static final String COMMON_D = "L" + CRAFTING + "Recipe$CommonInfo;";
    private static final String TEMPLATE_D = "Lnet/minecraft/world/item/ItemStackTemplate;";
    private static final String CRAFTING_BOOK_D = "L" + CRAFTING + "CraftingRecipe$CraftingBookInfo;";
    private static final String COOKING_BOOK_D = "L" + CRAFTING + "AbstractCookingRecipe$CookingBookInfo;";
    private static final String COOKING_NEW = "(" + COMMON_D + COOKING_BOOK_D + INGREDIENT_D + TEMPLATE_D + "FI)V";
    private static final String COOKING_OLD = "(Ljava/lang/String;L" + CRAFTING + "CookingBookCategory;" + INGREDIENT_D
            + STACK_D + "FI)V";

    /**
     * Constructors whose old arguments are made into the new ones', so that
     * a subclass's {@code super(...)} reaches the game's constructor with
     * every field it reads set: the recipes 1.21.1 built from a group, a
     * book category and a result stack, which 26.x builds from records.
     * Each entry is the converter, then the constructor it feeds.
     */
    private static final Map<String, String[]> CONVERSIONS = Map.ofEntries(
            // Tools as mods built them from a tier until 1.21.2: 26.x's take a
            // material, which the tier is made into.
            Map.entry(ITEM + "AxeItem.<init>(" + TIER_D + "FF" + ITEM_PROPERTIES_D + ")V",
                    new String[] { "toolArguments", TOOL_NEW }),
            Map.entry(ITEM + "AxeItem.<init>(" + TIER_D + "IF" + ITEM_PROPERTIES_D + ")V",
                    new String[] { "toolArgumentsWhole", TOOL_NEW }),
            Map.entry(ITEM + "ShovelItem.<init>(" + TIER_D + "FF" + ITEM_PROPERTIES_D + ")V",
                    new String[] { "toolArguments", TOOL_NEW }),
            Map.entry(ITEM + "HoeItem.<init>(" + TIER_D + "IF" + ITEM_PROPERTIES_D + ")V",
                    new String[] { "toolArgumentsWhole", TOOL_NEW }),
            // Forge's stairs took the block they are cut from as a supplier of
            // its state; the game's take the state.
            Map.entry("net/minecraft/world/level/block/StairBlock.<init>(Ljava/util/function/Supplier;"
                    + "Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;)V",
                    new String[] { "stairArguments", "(Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/world/level/block/state/BlockBehaviour$Properties;)V" }),
            Map.entry(CRAFTING + "ShapedRecipe.<init>(Ljava/lang/String;L" + CRAFTING + "CraftingBookCategory;L"
                    + CRAFTING + "ShapedRecipePattern;" + STACK_D + "Z)V", new String[] { "shapedArguments",
                            "(" + COMMON_D + CRAFTING_BOOK_D + "L" + CRAFTING + "ShapedRecipePattern;" + TEMPLATE_D + ")V" }),
            Map.entry(CRAFTING + "ShapedRecipe.<init>(Ljava/lang/String;L" + CRAFTING + "CraftingBookCategory;L"
                    + CRAFTING + "ShapedRecipePattern;" + STACK_D + ")V", new String[] { "shapedArgumentsShown",
                            "(" + COMMON_D + CRAFTING_BOOK_D + "L" + CRAFTING + "ShapedRecipePattern;" + TEMPLATE_D + ")V" }),
            Map.entry(CRAFTING + "ShapelessRecipe.<init>(Ljava/lang/String;L" + CRAFTING + "CraftingBookCategory;"
                    + STACK_D + "Lnet/minecraft/core/NonNullList;)V", new String[] { "shapelessArguments",
                            "(" + COMMON_D + CRAFTING_BOOK_D + TEMPLATE_D + "Ljava/util/List;)V" }),
            Map.entry(CRAFTING + "SmeltingRecipe.<init>" + COOKING_OLD, new String[] { "cookingArguments", COOKING_NEW }),
            Map.entry(CRAFTING + "BlastingRecipe.<init>" + COOKING_OLD, new String[] { "cookingArguments", COOKING_NEW }),
            Map.entry(CRAFTING + "SmokingRecipe.<init>" + COOKING_OLD, new String[] { "cookingArguments", COOKING_NEW }),
            Map.entry(CRAFTING + "CampfireCookingRecipe.<init>" + COOKING_OLD,
                    new String[] { "cookingArguments", COOKING_NEW }),
            // The classes those extend, which mods' own kinds extend too: their
            // type and serializer were arguments as well (LeftOver).
            Map.entry(CRAFTING + "AbstractCookingRecipe.<init>(L" + CRAFTING + "RecipeType;" + COOKING_OLD.substring(1),
                    new String[] { "typedCookingArguments", COOKING_NEW }),
            Map.entry(CRAFTING + "AbstractCookingRecipe.<init>(L" + CRAFTING + "RecipeType;" + IDENTIFIER_D
                    + COOKING_OLD.substring(1), new String[] { "namedCookingArguments", COOKING_NEW }),
            Map.entry(CRAFTING + "SingleItemRecipe.<init>(L" + CRAFTING + "RecipeType;L" + CRAFTING
                    + "RecipeSerializer;Ljava/lang/String;" + INGREDIENT_D + STACK_D + ")V",
                    new String[] { "typedSingleItemArguments", "(" + COMMON_D + INGREDIENT_D + TEMPLATE_D + ")V" }),
            Map.entry(CRAFTING + "SingleItemRecipe.<init>(L" + CRAFTING + "RecipeType;L" + CRAFTING
                    + "RecipeSerializer;" + IDENTIFIER_D + "Ljava/lang/String;" + INGREDIENT_D + STACK_D + ")V",
                    new String[] { "namedSingleItemArguments", "(" + COMMON_D + INGREDIENT_D + TEMPLATE_D + ")V" }),
            Map.entry(CRAFTING + "StonecutterRecipe.<init>(Ljava/lang/String;" + INGREDIENT_D + STACK_D + ")V",
                    new String[] { "singleItemArguments", "(" + COMMON_D + INGREDIENT_D + TEMPLATE_D + ")V" }),
            // An item's particles were made from a stack until 26.x, from an item
            // or a template now: Create's millstone made them from a null.
            Map.entry("net/minecraft/core/particles/ItemParticleOption.<init>(Lnet/minecraft/core/particles/ParticleType;"
                    + STACK_D + ")V", new String[] { "itemParticleArguments",
                            "(Lnet/minecraft/core/particles/ParticleType;Lnet/minecraft/world/item/Item;)V" }),
            // Armour as 1.21.1 made it, from a material in a registry that is
            // gone and an armour type that was ArmorItem's own: the material if
            // it is one this version knows, and the same type by name, so the
            // item knows where it is worn.
            Map.entry("net/minecraft/world/item/ArmorItem.<init>(Lnet/minecraft/core/Holder;"
                    + "Lnet/minecraft/world/item/ArmorItem$Type;Lnet/minecraft/world/item/Item$Properties;)V",
                    new String[] { "armorItemArguments", "(Lnet/minecraft/world/item/equipment/ArmorMaterial;"
                            + "Lnet/minecraft/world/item/equipment/ArmorType;Lnet/minecraft/world/item/Item$Properties;)V" }));

    /**
     * What every recipe answered until 1.21.2, asked of the game's recipe
     * classes: its result, its ingredients, the result for a given input
     * with the registries, and what is left in the grid. Checked before any
     * near match, since the near matches answer something else now.
     */
    private static final Map<String, String> RECIPE_SHIMS = recipeShims();

    private static Map<String, String> recipeShims() {
        Map<String, String> out = new java.util.HashMap<>();
        String provider = "Lnet/minecraft/core/HolderLookup$Provider;";

        // A level's recipe manager: the server's, as before; on a client, which
        // keeps no recipes since 1.21.2, the integrated server's or an empty
        // one, never the client's container cast to what it is not. Create's
        // millstone looks its recipe up on the client every tick.
        for (String level : List.of("net/minecraft/world/level/Level", "net/minecraft/server/level/ServerLevel",
                "net/minecraft/client/multiplayer/ClientLevel")) {
            for (String name : List.of("getRecipeManager", "recipeAccess")) {
                out.put(level + "." + name + "()Lnet/minecraft/world/item/crafting/RecipeManager;",
                        "levelRecipeManager");
            }
        }

        for (String owner : List.of("Recipe", "CraftingRecipe", "SmithingRecipe", "NormalCraftingRecipe",
                "ShapedRecipe", "ShapelessRecipe", "CustomRecipe", "SingleItemRecipe", "AbstractCookingRecipe",
                "SmeltingRecipe", "BlastingRecipe", "SmokingRecipe", "CampfireCookingRecipe", "StonecutterRecipe",
                "SmithingTransformRecipe", "SmithingTrimRecipe")) {
            String type = CRAFTING + owner;
            out.put(type + ".getResultItem(" + provider + ")" + STACK_D, "recipeResult");
            out.put(type + ".getIngredients()Lnet/minecraft/core/NonNullList;", "recipeIngredients");
            out.put(type + ".getGroup()Ljava/lang/String;", "recipeGroup");

            for (String input : List.of("RecipeInput", "CraftingInput", "SingleRecipeInput", "SmithingRecipeInput")) {
                out.put(type + ".assemble(L" + CRAFTING + input + ";" + provider + ")" + STACK_D, "recipeAssemble");
                out.put(type + ".getRemainingItems(L" + CRAFTING + input + ";)Lnet/minecraft/core/NonNullList;",
                        "recipeRemaining");
            }
        }

        return Map.copyOf(out);
    }

    /** {@code NetworkRegistry.newSimpleChannel(name, version, clientAccepts, serverAccepts)}. */
    public static Object forgeSimpleChannel(Object name, Object version, Object clientAccepts, Object serverAccepts,
            Class<?> owner) {
        try {
            return Class.forName("net.minecraftforge.network.simple.SimpleChannel", true, owner.getClassLoader())
                    .getConstructor(Object.class).newInstance(name);
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Forge's simple channel could not be made for " + name, e);
        }
    }

    /** A point messages were sent near: the channel Octo carries hands them to the one client there is. */
    public static Object forgeTargetPoint(double x, double y, double z, double radius, Object dimension,
            Class<?> owner) {
        return (Supplier<Object>) () -> null;
    }

    /** {@code direction.getReceptionSide()}: the side a message going that way arrives on. */
    public static Object forgeReceptionSide(Object direction) {
        return String.valueOf(direction).contains("CLIENTBOUND") ? net.minecraftforge.fml.LogicalSide.CLIENT
                : net.minecraftforge.fml.LogicalSide.SERVER;
    }

    /** {@code entityData.define(key, value)}, from an entity's old {@code defineSynchedData()}. */
    public static void entityDataDefine(Object entityData, Object key, Object value) {
        studios.milkdromeda.octo.bridge.EntityData.define(entityData, key, value);
    }

    /** {@code deferredRegister.register(modEventBus)}: kept, and filled when registration runs. */
    public static void forgeDeferredRegister(Object register, Object bus) {
        studios.milkdromeda.octo.bridge.forge.ForgeRegistration.attach(register, bus);
    }

    public static Object forgeRegistryFeatures(Class<?> owner) {
        return forgeRegistryView(owner, "FEATURE");
    }

    public static Object forgeRegistryCarvers(Class<?> owner) {
        return forgeRegistryView(owner, "CARVER");
    }

    public static Object forgeRegistrySchedules(Class<?> owner) {
        return forgeRegistryView(owner, "SCHEDULE");
    }

    private static boolean hasField(Class<?> owner, String name) {
        try {
            owner.getField(name);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    /**
     * One of the game's registries, seen as Forge's {@code IForgeRegistry}:
     * which registry it is, and what is in it, read from the game's own.
     */
    private static Object forgeRegistryView(Class<?> owner, String name) {
        try {
            ClassLoader loader = owner.getClassLoader();
            Class<?> view = Class.forName("net.minecraftforge.registries.IForgeRegistry", true, loader);
            Class<?> registryType = Class.forName("net.minecraft.core.Registry", true, loader);
            Object foundKey;
            Object foundRegistry;

            try {
                Class<?> keys = Class.forName("net.minecraft.core.registries.Registries", true, loader);
                Class<?> registries = Class.forName("net.minecraft.core.registries.BuiltInRegistries", true, loader);
                // A kind of feature, since 26.4 a feature is the kind and its settings.
                String field = name.equals("FEATURE") && hasField(registries, "FEATURE_TYPE") ? "FEATURE_TYPE" : name;
                foundKey = keys.getField(field).get(null);
                foundRegistry = registries.getField(field).get(null);
            } catch (NoSuchFieldException e) {
                // The game no longer keeps such a registry: features are
                // registered as codecs since 1.21.9, not as themselves. The
                // view names a registry of its own that nothing fills, so
                // what the mod registers is still made and handed back to it.
                Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", true, loader);
                foundKey = Class.forName("net.minecraft.resources.ResourceKey", true, loader)
                        .getMethod("createRegistryKey", identifier).invoke(null,
                                identifier.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null,
                                        "forge", "legacy_" + name.toLowerCase(java.util.Locale.ROOT)));
                foundRegistry = List.of();
            }

            Object key = foundKey;
            Object registry = foundRegistry;

            return java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[] { view }, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getRegistryKey":
                        return key;
                    case "getRegistryName":
                        return key.getClass().getMethod("identifier").invoke(key);
                    case "iterator":
                        return ((Iterable<?>) registry).iterator();
                    case "getValues":
                        java.util.List<Object> values = new ArrayList<>();
                        ((Iterable<?>) registry).forEach(values::add);
                        return values;
                    case "getKeys":
                        return registryType.isInstance(registry) ? registryType.getMethod("keySet").invoke(registry)
                                : java.util.Set.of();
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    case "toString":
                        return "Forge's view of " + key;
                    default:
                        break;
                }

                // Anything else the game's registry answers under the same name.
                for (Method candidate : registryType.isInstance(registry) ? registryType.getMethods() : new Method[0]) {
                    if (candidate.getName().equals(method.getName())
                            && candidate.getParameterCount() == method.getParameterCount()) {
                        try {
                            return candidate.invoke(registry, args);
                        } catch (IllegalArgumentException e) {
                            // Another overload's turn.
                        }
                    }
                }

                if (method.isDefault()) {
                    return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                }

                throw new UnsupportedOperationException("Forge's " + method.getName() + " on " + key
                        + " is not available under Octo");
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("the game's " + name + " registry could not be shown as Forge's", e);
        }
    }

    private static final Map<Object, Object> TOOL_MATERIALS = java.util.Collections.synchronizedMap(
            new java.util.IdentityHashMap<>());

    /**
     * A tool tier as mods declared one until 1.21.2, made into the material
     * 26.x's tools are built from: its durability, speed, damage bonus and
     * enchantability carried over, what it cannot mine taken from its level.
     * What repaired it was an ingredient and is a tag now, which a mod from
     * then has none for, so nothing repairs it.
     */
    public static Object toolMaterial(Object tier) {
        if (tier == null) {
            return null;
        }

        Object made = TOOL_MATERIALS.get(tier);

        if (made != null) {
            return made;
        }

        try {
            ClassLoader loader = tier.getClass().getClassLoader();
            Class<?> material = Class.forName("net.minecraft.world.item.ToolMaterial", true, loader);

            if (material.isInstance(tier)) {
                return tier;
            }

            int level = 2;

            try {
                Method getLevel = tier.getClass().getMethod("getLevel");
                getLevel.setAccessible(true);
                level = ((Number) getLevel.invoke(tier)).intValue();
            } catch (ReflectiveOperationException | RuntimeException e) {
                // A tier from 1.20.5 on has no level; iron's is the middle.
            }

            String[] incorrect = { "INCORRECT_FOR_WOODEN_TOOL", "INCORRECT_FOR_STONE_TOOL", "INCORRECT_FOR_IRON_TOOL",
                    "INCORRECT_FOR_DIAMOND_TOOL", "INCORRECT_FOR_NETHERITE_TOOL" };
            Object blocks = staticField(Class.forName("net.minecraft.tags.BlockTags", true, loader),
                    incorrect[Math.max(0, Math.min(level, incorrect.length - 1))]);
            Class<?> tagKey = Class.forName("net.minecraft.tags.TagKey", true, loader);
            Class<?> resourceKey = Class.forName("net.minecraft.resources.ResourceKey", true, loader);
            Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", true, loader);
            Object itemRegistry = staticField(Class.forName("net.minecraft.core.registries.Registries", true, loader),
                    "ITEM");
            Object nothing = tagKey.getMethod("create", resourceKey, identifier).invoke(null, itemRegistry,
                    identifier.getMethod("fromNamespaceAndPath", String.class, String.class)
                            .invoke(null, "octoloader", "repairs_nothing"));
            made = material.getConstructor(tagKey, int.class, float.class, float.class, int.class, tagKey)
                    .newInstance(blocks, tierNumber(tier, "getUses").intValue(),
                            tierNumber(tier, "getSpeed").floatValue(),
                            tierNumber(tier, "getAttackDamageBonus").floatValue(),
                            tierNumber(tier, "getEnchantmentValue").intValue(), nothing);
            TOOL_MATERIALS.put(tier, made);
            return made;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("the tool tier " + tier + " could not be made a tool material", e);
        }
    }

    private static Number tierNumber(Object tier, String name) throws ReflectiveOperationException {
        Method method = tier.getClass().getMethod(name);
        method.setAccessible(true);
        return (Number) method.invoke(tier);
    }

    public static Object[] toolArguments(Object tier, float attackDamage, float attackSpeed, Object properties,
            Class<?> owner) {
        return new Object[] { toolMaterial(tier), attackDamage, attackSpeed, properties };
    }

    public static Object[] toolArgumentsWhole(Object tier, int attackDamage, float attackSpeed, Object properties,
            Class<?> owner) {
        return new Object[] { toolMaterial(tier), (float) attackDamage, attackSpeed, properties };
    }

    public static Object[] stairArguments(Object state, Object properties, Class<?> owner) {
        return new Object[] { ((Supplier<?>) state).get(), properties };
    }

    /** {@code effect.addAttributeModifier(attribute, uuidText, amount, operation)}, as until 1.20.5. */
    public static Object effectAttributeModifier(Object effect, Object attribute, Object uuid, double amount,
            Object operation) {
        try {
            ClassLoader loader = effect.getClass().getClassLoader();
            Class<?> holder = Class.forName("net.minecraft.core.Holder", true, loader);
            Class<?> identifier = Class.forName("net.minecraft.resources.Identifier", true, loader);
            Object held = attribute;

            if (!holder.isInstance(attribute)) {
                Object registry = staticField(Class.forName("net.minecraft.core.registries.BuiltInRegistries", true,
                        loader), "ATTRIBUTE");
                held = Class.forName("net.minecraft.core.Registry", true, loader)
                        .getMethod("wrapAsHolder", Object.class).invoke(registry, attribute);
            }

            String path = String.valueOf(uuid).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
            Object id = identifier.getMethod("fromNamespaceAndPath", String.class, String.class)
                    .invoke(null, "octoloader", path);

            for (Method method : Class.forName("net.minecraft.world.effect.MobEffect", true, loader).getMethods()) {
                if (method.getName().equals("addAttributeModifier") && method.getParameterCount() == 4
                        && method.getParameterTypes()[0] == holder) {
                    return method.invoke(effect, held, id, amount, operation);
                }
            }

            return effect;
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException runtime ? runtime : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the effect's attribute modifier could not be added", e);
        }
    }

    static String preferredShimFor(String owner, String name, String descriptor) {
        return RECIPE_SHIMS.get(filed(owner + "." + name + descriptor));
    }

    /** {@code recipe.getResultItem(registries)}: the recipe's own, if it has one; else its result, made. */
    public static Object recipeResult(Object recipe, Object registries) {
        Method own = declaredUpTo(recipe.getClass(), "getResultItem", 1);

        if (own != null) {
            return invoke(own, recipe, registries);
        }

        for (Class<?> type = recipe.getClass(); type != null; type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                String fieldType = field.getType().getName();

                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || !fieldType.equals("net.minecraft.world.item.ItemStackTemplate")
                                && !fieldType.equals("net.minecraft.world.item.ItemStack")) {
                    continue;
                }

                try {
                    field.setAccessible(true);
                    Object value = field.get(recipe);

                    if (value != null) {
                        return fieldType.endsWith("Template") ? stackOf(value)
                                : callWith(value, "copy", new Class<?>[0]);
                    }
                } catch (IllegalAccessException | RuntimeException e) {
                    // Not readable: the next.
                }
            }
        }

        return staticField(game(recipe.getClass(), "net.minecraft.world.item.ItemStack"), "EMPTY");
    }

    /** {@code recipe.getIngredients()}: the old list of ingredients, an empty one for each empty slot. */
    public static Object recipeIngredients(Object recipe) {
        Method own = declaredUpTo(recipe.getClass(), "getIngredients", 0);
        Class<?> nonNullList = game(recipe.getClass(), "net.minecraft.core.NonNullList");

        if (own != null && nonNullList.isAssignableFrom(own.getReturnType())) {
            return invoke(own, recipe);
        }

        // A shaped recipe's own list keeps every slot of its grid, an empty
        // one for each gap, which is what the old list was; the placement
        // info has only the slots that take something.
        if (own == null) {
            try {
                Method slots = recipe.getClass().getMethod("getIngredients");
                own = List.class.isAssignableFrom(slots.getReturnType()) ? slots : null;
            } catch (NoSuchMethodException e) {
                own = null;
            }
        }

        List<?> found;
        Object shaped = own == null ? null : invoke(own, recipe);

        if (shaped instanceof List<?> list) {
            found = list;
        } else {
            Object placement = callWith(recipe, "placementInfo", new Class<?>[0]);
            found = (List<?>) callWith(placement, "ingredients", new Class<?>[0]);
        }

        @SuppressWarnings("unchecked")
        List<Object> out = (List<Object>) callStatic(nonNullList, "create", new Class<?>[0]);

        for (Object entry : found) {
            Object ingredient = entry instanceof Optional<?> optional ? optional.orElse(null) : entry;
            out.add(ingredient != null ? ingredient : ingredientEmpty(game(recipe.getClass(), INGREDIENT.replace('/', '.'))));
        }

        return out;
    }

    public static Object recipeGroup(Object recipe) {
        Method own = declaredUpTo(recipe.getClass(), "getGroup", 0);
        return own != null ? invoke(own, recipe) : callWith(recipe, "group", new Class<?>[0]);
    }

    /** {@code recipe.assemble(input, registries)}: the recipe's own, if it kept that form; else this one's. */
    public static Object recipeAssemble(Object recipe, Object input, Object registries) {
        Method own = declaredUpTo(recipe.getClass(), "assemble", 2);

        if (own != null) {
            return invoke(own, recipe, input, registries);
        }

        return invoke(oneArgument(recipe.getClass(), "assemble", input), recipe, input);
    }

    /**
     * {@code recipe.getRemainingItems(input)}: the recipe's own, where it has
     * one; else what {@code Recipe}'s default answered until 26.x took it
     * away, each item's crafting remainder in its slot (a bucket for a milk
     * bucket), and nothing in the others.
     */
    public static Object recipeRemaining(Object recipe, Object input) {
        try {
            return invoke(oneArgument(recipe.getClass(), "getRemainingItems", input), recipe, input);
        } catch (IllegalStateException e) {
            return defaultRemaining(input);
        }
    }

    private static Object defaultRemaining(Object input) {
        int size = (int) call(input, "size");
        Class<?> stackType = game(input.getClass(), "net.minecraft.world.item.ItemStack");
        Object empty = staticField(stackType, "EMPTY");
        Object list = callStatic(game(input.getClass(), "net.minecraft.core.NonNullList"), "withSize",
                new Class<?>[] { int.class, Object.class }, size, empty);

        for (int i = 0; i < size; i++) {
            Object stack = callWith(input, "getItem", new Class<?>[] { int.class }, i);
            Object template = stack == null ? null : call(call(stack, "getItem"), "getCraftingRemainder");

            if (template != null) {
                callWith(list, "set", new Class<?>[] { int.class, Object.class }, i, call(template, "create"));
            }
        }

        return list;
    }

    /**
     * A public method of this name and arity that is not a bridge, declared by
     * the recipe's own classes rather than the game's: a mod's recipe that
     * still answers the old way.
     */
    private static Method declaredUpTo(Class<?> type, String name, int arity) {
        for (Class<?> at = type; at != null && !at.getName().startsWith("net.minecraft."); at = at.getSuperclass()) {
            for (Method method : at.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == arity && !method.isBridge()
                        && java.lang.reflect.Modifier.isPublic(method.getModifiers())) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }

        return null;
    }

    /** The most specific public method of this name taking the one argument given. */
    private static Method oneArgument(Class<?> type, String name, Object argument) {
        Method best = null;

        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isInstance(argument)
                    && (best == null || best.getParameterTypes()[0].isAssignableFrom(method.getParameterTypes()[0]))) {
                best = method;
            }
        }

        if (best == null) {
            throw new IllegalStateException(type.getName() + " has no " + name + " for " + argument);
        }

        best.setAccessible(true);
        return best;
    }

    /** The converter and the constructor it feeds, for a constructor this version no longer has. */
    static String[] constructorConversion(String owner, String descriptor) {
        return CONVERSIONS.get(filed(owner + ".<init>" + descriptor));
    }

    /** A converter's descriptor: the old arguments by the convention above, the new ones as an array. */
    static String conversionDescriptor(String descriptor) {
        StringBuilder out = new StringBuilder("(");

        for (Type argument : Type.getArgumentTypes(descriptor)) {
            out.append(erased(argument));
        }

        return out.append("Ljava/lang/Class;)[Ljava/lang/Object;").toString();
    }

    public static Object[] shapedArguments(Object group, Object category, Object pattern, Object result,
            boolean showNotification, Class<?> owner) {
        return new Object[] { commonInfo(owner, showNotification), craftingBook(owner, category, group), pattern,
                template(owner, result) };
    }

    public static Object[] shapedArgumentsShown(Object group, Object category, Object pattern, Object result,
            Class<?> owner) {
        return shapedArguments(group, category, pattern, result, true, owner);
    }

    public static Object[] shapelessArguments(Object group, Object category, Object result, Object ingredients,
            Class<?> owner) {
        return new Object[] { commonInfo(owner, true), craftingBook(owner, category, group), template(owner, result),
                List.copyOf((java.util.Collection<?>) ingredients) };
    }

    public static Object[] cookingArguments(Object group, Object category, Object ingredient, Object result,
            float experience, int cookingTime, Class<?> owner) {
        Class<?> categoryType = game(owner, "net.minecraft.world.item.crafting.CookingBookCategory");
        Object book = construct(game(owner, "net.minecraft.world.item.crafting.AbstractCookingRecipe$CookingBookInfo"),
                new Class<?>[] { categoryType, String.class }, category != null ? category
                        : staticField(categoryType, "MISC"), group == null ? "" : group);
        return new Object[] { commonInfo(owner, true), book, ingredient, template(owner, result), experience,
                cookingTime };
    }

    public static Object[] typedCookingArguments(Object type, Object group, Object category, Object ingredient,
            Object result, float experience, int cookingTime, Class<?> owner) {
        return cookingArguments(group, category, ingredient, result, experience, cookingTime, owner);
    }

    public static Object[] namedCookingArguments(Object type, Object id, Object group, Object category,
            Object ingredient, Object result, float experience, int cookingTime, Class<?> owner) {
        return cookingArguments(group, category, ingredient, result, experience, cookingTime, owner);
    }

    public static Object[] typedSingleItemArguments(Object type, Object serializer, Object group, Object ingredient,
            Object result, Class<?> owner) {
        return singleItemArguments(group, ingredient, result, owner);
    }

    public static Object[] namedSingleItemArguments(Object type, Object serializer, Object id, Object group,
            Object ingredient, Object result, Class<?> owner) {
        return singleItemArguments(group, ingredient, result, owner);
    }

    /** {@code new ItemParticleOption(type, stack)}: the stack's item; stone for an empty one, which has none. */
    public static Object[] itemParticleArguments(Object type, Object stack, Class<?> owner) {
        Object item = stack == null || Boolean.TRUE.equals(call(stack, "isEmpty")) ? null : call(stack, "getItem");

        if (item == null) {
            item = staticField(game(owner, "net.minecraft.world.item.Items"), "STONE");
        }

        return new Object[] { type, item };
    }

    /** {@code component.getHeight()}: its height in the game's font. */
    public static int tooltipHeight(Object component) {
        Object font = minecraftFont(component.getClass());
        return (int) callWith(component, "getHeight",
                new Class<?>[] { game(component.getClass(), "net.minecraft.client.gui.Font") }, font);
    }

    /** {@code component.renderText(font, x, y, matrix, buffers)}: drawn into the frame being collected. */
    public static void tooltipRenderText(Object component, Object font, int x, int y, Object matrix, Object buffers) {
        Class<?> graphics = game(component.getClass(), "net.minecraft.client.gui.GuiGraphics");
        Class<?> componentType = game(component.getClass(),
                "net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent");
        callStatic(graphics, "octo$tooltipText", new Class<?>[] { componentType,
                game(component.getClass(), "net.minecraft.client.gui.Font"), int.class, int.class,
                game(component.getClass(), "org.joml.Matrix4f") }, component, font, x, y, matrix);
    }

    private static Object minecraftFont(Class<?> context) {
        Object minecraft = callStatic(game(context, "net.minecraft.client.Minecraft"), "getInstance", new Class<?>[0]);

        try {
            return minecraft.getClass().getField("font").get(minecraft);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the game has no font", e);
        }
    }

    public static void guiLayerRegisterAbove(Object event, Object other, Object id, Object layer) {
        registerGuiLayer(event, "registerAbove", other, id, layer);
    }

    public static void guiLayerRegisterBelow(Object event, Object other, Object id, Object layer) {
        registerGuiLayer(event, "registerBelow", other, id, layer);
    }

    public static void guiLayerRegisterAboveAll(Object event, Object id, Object layer) {
        registerGuiLayer(event, "registerAboveAll", null, id, layer);
    }

    public static void guiLayerRegisterBelowAll(Object event, Object id, Object layer) {
        registerGuiLayer(event, "registerBelowAll", null, id, layer);
    }

    /**
     * {@code event.registerAbove(other, id, layer)} and its kin, for a layer of
     * before 26.x. A game layer that has since been renamed reaches here as
     * nothing, or one this version lacks; then the layer goes above or below
     * all the others, which is near where it was.
     */
    private static void registerGuiLayer(Object event, String how, Object other, Object id, Object layer) {
        Class<?> layerType = game(event.getClass(), "net.neoforged.neoforge.client.gui.GuiLayer");
        Class<?> identifier = game(event.getClass(), "net.minecraft.resources.Identifier");
        Object adapted = studios.milkdromeda.octo.bridge.client.ModHudLayers.legacy(layer, layerType);
        String all = how.startsWith("registerBelow") ? "registerBelowAll" : "registerAboveAll";

        if (other != null && !how.endsWith("All")) {
            try {
                callWith(event, how, new Class<?>[] { identifier, identifier, layerType }, other, id, adapted);
                return;
            } catch (IllegalArgumentException e) {
                // Ordered against a layer this version does not have.
            }
        }

        callWith(event, all, new Class<?>[] { identifier, layerType }, id, adapted);
    }

    /** {@code new ArmorItem(materialHolder, type, properties)}: the material, if it is one, and the type by name. */
    public static Object[] armorItemArguments(Object holder, Object type, Object properties, Class<?> owner) {
        Class<?> materialType = game(owner, "net.minecraft.world.item.equipment.ArmorMaterial");
        Object material = null;

        try {
            Object value = holder == null ? null : call(holder, "value");
            material = materialType.isInstance(value) ? value : null;
        } catch (RuntimeException e) {
            // Its registry is gone, and the holder was never bound.
        }

        Object armorType = null;

        if (type instanceof Enum<?> old) {
            for (Object constant : game(owner, "net.minecraft.world.item.equipment.ArmorType").getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(old.name())) {
                    armorType = constant;
                }
            }
        }

        return new Object[] { material, armorType, properties };
    }

    public static Object[] singleItemArguments(Object group, Object ingredient, Object result, Class<?> owner) {
        return new Object[] { commonInfo(owner, true), ingredient, template(owner, result) };
    }

    private static Object commonInfo(Class<?> context, boolean showNotification) {
        return construct(game(context, "net.minecraft.world.item.crafting.Recipe$CommonInfo"),
                new Class<?>[] { boolean.class }, showNotification);
    }

    private static Object craftingBook(Class<?> context, Object category, Object group) {
        Class<?> categoryType = game(context, "net.minecraft.world.item.crafting.CraftingBookCategory");
        return construct(game(context, "net.minecraft.world.item.crafting.CraftingRecipe$CraftingBookInfo"),
                new Class<?>[] { categoryType, String.class },
                category != null ? category : staticField(categoryType, "MISC"), group == null ? "" : group);
    }

    /**
     * The stacks made from a recipe's template, each kept with the template it
     * was made from; a stack is its own identity, as it has no equals.
     */
    private static final Map<Object, Object> TEMPLATES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * A recipe's result template as a stack, made without the check
     * {@code create()} makes: while recipes are read, items do not have their
     * components yet, every stack of more than one failed the check and came
     * out empty, and a recipe that went on to be built from it lost its
     * result. The template is remembered, and is what the stack becomes again.
     */
    private static Object stackOf(Object template) {
        Class<?> context = template.getClass();
        Object stack = construct(game(context, "net.minecraft.world.item.ItemStack"),
                new Class<?>[] { game(context, "net.minecraft.core.Holder"), int.class,
                        game(context, "net.minecraft.core.component.DataComponentPatch") },
                callWith(template, "item", new Class<?>[0]), callWith(template, "count", new Class<?>[0]),
                callWith(template, "components", new Class<?>[0]));
        TEMPLATES.put(stack, template);
        return stack;
    }

    /** A recipe's result as 26.x keeps it: what the stack is, not the stack. */
    private static Object template(Class<?> context, Object stack) {
        if (stack == null) {
            throw new IllegalArgumentException("a recipe's result was not given");
        }

        Object kept = TEMPLATES.get(stack);

        if (kept != null) {
            return kept;
        }

        Class<?> stackType = game(context, "net.minecraft.world.item.ItemStack");
        return callStatic(game(context, "net.minecraft.world.item.ItemStackTemplate"), "fromNonEmptyStack",
                new Class<?>[] { stackType }, stack);
    }

    static String shimFor(String owner, String name, String descriptor) {
        String exact = SHIMS.get(filed(owner + "." + name + descriptor));

        if (exact != null) {
            return exact;
        }

        // By arity, where the argument types moved too: NeoForge's ModelData
        // changed package with the methods taking it.
        String[] byArity = BY_ARITY.get(filed(owner) + "." + name + "/" + Type.getArgumentTypes(descriptor).length);
        return byArity != null && byArity[1].equals(descriptorFor(descriptor, false)) ? byArity[0] : null;
    }

    private static final String MODEL = "net/minecraft/client/renderer/block/dispatch/BlockStateModel";

    /** Instance methods matched by owner, name and number of arguments, with the shim's erased descriptor. */
    private static final Map<String, String[]> BY_ARITY = Map.ofEntries(
            // A block model's NeoForge half from before 26.x: its layers, its
            // data and its quads, answered from this game's model.
            Map.entry(MODEL + ".getRenderTypes/3", new String[] { "modelRenderTypes",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;" }),
            Map.entry(MODEL + ".getModelData/4", new String[] { "modelData", "(Ljava/lang/Object;Ljava/lang/Object;"
                    + "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;" }),
            Map.entry(MODEL + ".getQuads/3", new String[] { "modelQuads",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;" }),
            Map.entry(MODEL + ".getQuads/5", new String[] { "modelQuadsOfLayer", "(Ljava/lang/Object;Ljava/lang/Object;"
                    + "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;" }),
            // A quad written with a tint, light and overlay, which 26.x writes through a QuadInstance.
            Map.entry("com/mojang/blaze3d/vertex/VertexConsumer.putBulkData/8", new String[] { "putBulkData",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFII)V" }),
            Map.entry("com/mojang/blaze3d/vertex/BufferBuilder.putBulkData/8", new String[] { "putBulkData",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFII)V" }),
            // NeoForge's forms: with whether to read the quad's own colour,
            // and with a brightness and a light for each corner.
            Map.entry("com/mojang/blaze3d/vertex/VertexConsumer.putBulkData/9", new String[] { "putBulkDataReading",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFIIZ)V" }),
            Map.entry("com/mojang/blaze3d/vertex/BufferBuilder.putBulkData/9", new String[] { "putBulkDataReading",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFIIZ)V" }),
            Map.entry("com/mojang/blaze3d/vertex/VertexConsumer.putBulkData/10", new String[] { "putBulkDataCorners",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFLjava/lang/Object;IZ)V" }),
            Map.entry("com/mojang/blaze3d/vertex/BufferBuilder.putBulkData/10", new String[] { "putBulkDataCorners",
                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;FFFFLjava/lang/Object;IZ)V" }));

    /**
     * Static fields removed, rebuilt the same way: a shim taking the owner's
     * {@code Class} and answering the value.
     */
    private static final String CAPABILITIES = "net/neoforged/neoforge/capabilities/";

    private static final String SERIALIZERS = "net/minecraft/network/syncher/EntityDataSerializers";
    private static final String SERIALIZER = "net/minecraft/network/syncher/EntityDataSerializer";

    private static final String FORGE_REGISTRIES = "net/minecraftforge/registries/ForgeRegistries";
    private static final String FORGE_REGISTRY_D = ":Lnet/minecraftforge/registries/IForgeRegistry;";

    private static final Map<String, String> FIELD_SHIMS = Map.ofEntries(
            // Forge's views of the game's registries that Forge 66 no longer
            // keeps; a DeferredRegister made from one only asks it which
            // registry it is.
            Map.entry(FORGE_REGISTRIES + ".FEATURES" + FORGE_REGISTRY_D, "forgeRegistryFeatures"),
            Map.entry(FORGE_REGISTRIES + ".WORLD_CARVERS" + FORGE_REGISTRY_D, "forgeRegistryCarvers"),
            Map.entry(FORGE_REGISTRIES + ".SCHEDULES" + FORGE_REGISTRY_D, "forgeRegistrySchedules"),
            // NeoForge 26 kept only FluidIngredient.CODEC; Create builds every
            // processing recipe's codec on the map codec, and without it not
            // one of its machine recipes could be read.
            Map.entry("net/neoforged/neoforge/fluids/crafting/FluidIngredient.MAP_CODEC_NONEMPTY:"
                    + "Lcom/mojang/serialization/MapCodec;", "fluidIngredientMapCodec"),
            // An ingredient of nothing, which this game's ingredients cannot
            // be: one that accepts nothing, for mods that still start with it.
            // The game's cauldron interactions, on their own class since 1.21.9.
            cauldron("EMPTY", "CauldronInteraction$InteractionMap"), cauldron("EMPTY", "CauldronInteraction$Dispatcher"),
            cauldron("WATER", "CauldronInteraction$InteractionMap"), cauldron("WATER", "CauldronInteraction$Dispatcher"),
            cauldron("LAVA", "CauldronInteraction$InteractionMap"), cauldron("LAVA", "CauldronInteraction$Dispatcher"),
            cauldron("POWDER_SNOW", "CauldronInteraction$InteractionMap"),
            cauldron("POWDER_SNOW", "CauldronInteraction$Dispatcher"),
            Map.entry(INGREDIENT + ".EMPTY:L" + INGREDIENT + ";", "ingredientEmpty"),
            Map.entry(INGREDIENT + ".LIST_CODEC_NONEMPTY:Lcom/mojang/serialization/Codec;", "ingredientListCodec"),
            Map.entry("net/neoforged/neoforge/fluids/FluidStack.FLUID_NON_EMPTY_CODEC:Lcom/mojang/serialization/Codec;",
                    "fluidHolderCodec"),
            // The capabilities NeoForge 26 replaced with its transfer API.
            // Balm hands them to every mod built on it from its constructor,
            // and a null there stopped Waystones and the rest of them.
            capability("ItemHandler", "BLOCK", "Block", "legacyItemBlock"),
            capability("ItemHandler", "ENTITY", "Entity", "legacyItemEntity"),
            capability("ItemHandler", "ENTITY_AUTOMATION", "Entity", "legacyItemEntityAutomation"),
            capability("ItemHandler", "ITEM", "Item", "legacyItemItem"),
            capability("FluidHandler", "BLOCK", "Block", "legacyFluidBlock"),
            capability("FluidHandler", "ENTITY", "Entity", "legacyFluidEntity"),
            capability("FluidHandler", "ITEM", "Item", "legacyFluidItem"),
            capability("EnergyStorage", "BLOCK", "Block", "legacyEnergyBlock"),
            capability("EnergyStorage", "ENTITY", "Entity", "legacyEnergyEntity"),
            capability("EnergyStorage", "ITEM", "Item", "legacyEnergyItem"),
            // Entity data kinds 1.21.5 removed: an optional UUID (an owner, a
            // controller) and a compound tag. Create's contraptions define
            // theirs in their static initialiser, and a null there kept every
            // contraption, seat and glue entity from being registered.
            Map.entry(SERIALIZERS + ".OPTIONAL_UUID:L" + SERIALIZER + ";", "serializerOptionalUuid"),
            Map.entry(SERIALIZERS + ".COMPOUND_TAG:L" + SERIALIZER + ";", "serializerCompoundTag"),
            // The player condition an advancement trigger reads: a context
            // predicate until 1.21.2, a loot condition since. Read as a null,
            // every trigger Create made — and every advancement under one —
            // failed to load.
            Map.entry("net/minecraft/advancements/predicates/entity/EntityPredicate.ADVANCEMENT_CODEC:"
                    + "Lcom/mojang/serialization/Codec;", "advancementPlayerCodec"),
            Map.entry("net/minecraft/advancements/critereon/EntityPredicate.ADVANCEMENT_CODEC:"
                    + "Lcom/mojang/serialization/Codec;", "advancementPlayerCodec"),
            // The game's own recipe serializers, each on its recipe class since
            // RecipeSerializer became a record; mods build theirs on them.
            Map.entry(CRAFTING + "RecipeSerializer.SHAPED_RECIPE:L" + CRAFTING + "RecipeSerializer;",
                    "recipeSerializerShaped"),
            Map.entry(CRAFTING + "RecipeSerializer.SHAPELESS_RECIPE:L" + CRAFTING + "RecipeSerializer;",
                    "recipeSerializerShapeless"),
            // The title panorama screens drew behind themselves, the game
            // renderer's since 26.1 (Octo carries the old class over it).
            Map.entry("net/minecraft/client/gui/screens/Screen.PANORAMA:"
                    + "Lnet/minecraft/client/renderer/PanoramaRenderer;", "screenPanorama"),
            Map.entry("net/minecraft/client/gui/screens/TitleScreen.PANORAMA:"
                    + "Lnet/minecraft/client/renderer/PanoramaRenderer;", "screenPanorama"));


    private static Map.Entry<String, String> capability(String group, String field, String kind, String shim) {
        return Map.entry(CAPABILITIES + "Capabilities$" + group + "." + field + ":L" + CAPABILITIES + kind
                + "Capability;", shim);
    }

    /**
     * Instance fields a removal moved behind another object, read through a
     * shim taking the field's owner: {@code minecraft.screen}, the screen
     * showing, has been {@code minecraft.gui.screen()} since 26.1, and every
     * mod asking whether its own screen was open was told none was.
     */
    private static final Map<String, String> INSTANCE_FIELD_SHIMS = Map.of(
            "net/minecraft/client/Minecraft.screen:Lnet/minecraft/client/gui/screens/Screen;", "minecraftScreen");

    /** @return the shim's name for reading this instance field, or {@code null} when there is none */
    static String instanceFieldShimFor(String owner, String name, String descriptor) {
        return INSTANCE_FIELD_SHIMS.get(filed(owner + "." + name + ":" + descriptor));
    }

    private static volatile Object panorama;

    /** {@code Screen.PANORAMA}: one panorama renderer, drawing the game's. */
    public static Object screenPanorama(Class<?> owner) {
        Object current = panorama;

        if (current == null) {
            try {
                Class<?> type = game(owner, "net.minecraft.client.renderer.PanoramaRenderer");
                current = type.getConstructor(game(owner, "net.minecraft.client.renderer.CubeMap"))
                        .newInstance((Object) null);
                panorama = current;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("no panorama renderer could be made", e);
            }
        }

        return current;
    }

    /** {@code minecraft.screen}: the screen its Gui shows. */
    public static Object minecraftScreen(Object minecraft) {
        return minecraft == null ? null : call(gui(minecraft), "screen");
    }

    /** {@code minecraft.setScreen(screen)}: shown by its Gui. */
    public static void minecraftSetScreen(Object minecraft, Object screen) {
        Object gui = gui(minecraft);

        for (Method method : gui.getClass().getMethods()) {
            if (method.getName().equals("setScreen") && method.getParameterCount() == 1) {
                try {
                    method.invoke(gui, screen);
                    return;
                } catch (InvocationTargetException e) {
                    throw sneakyThrow(e.getCause());
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }

        throw new IllegalStateException("this Minecraft's Gui cannot set a screen");
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneakyThrow(Throwable e) throws T {
        throw (T) e;
    }

    /** {@code languageManager.getJavaLocale()}: the chosen language's code, "en_us", as a locale. */
    public static Object languageJavaLocale(Object languageManager) {
        Object code = languageManager == null ? null : call(languageManager, "getSelected");

        if (!(code instanceof String text) || text.isEmpty()) {
            return java.util.Locale.getDefault();
        }

        return java.util.Locale.forLanguageTag(text.replace('_', '-'));
    }

    /** {@code model.fluidTintSource()}: the model's own tint as NeoForge's fluid tint, or none (white). */
    public static Object fluidModelTintSource(Object model) {
        Class<?> sources = game(model.getClass(), "net.neoforged.neoforge.client.fluid.FluidTintSources");
        Object tint = call(model, "tintSource");

        if (tint == null) {
            return callStatic(sources, "constant", new Class<?>[] { int.class }, -1);
        }

        return callStatic(sources, "of", new Class<?>[] {
                game(model.getClass(), "net.minecraft.client.color.block.BlockTintSource") }, tint);
    }

    /** {@code minecraft.getItemRenderer()}: the item renderer Octo carries for 26.x. */
    public static Object minecraftItemRenderer(Object minecraft) {
        return callStatic(game(minecraft.getClass(), "net.minecraft.client.renderer.entity.ItemRenderer"),
                "octo$instance", new Class<?>[0]);
    }

    /** {@code formatting.getColor()}: its {@code TextColor}'s value, or null for a format that is no colour. */
    public static Object chatFormattingColor(Object formatting) {
        if (formatting == null) {
            return null;
        }

        Class<?> type = formatting.getClass().isEnum() ? formatting.getClass()
                : formatting.getClass().getSuperclass();
        Object color = callStatic(game(type, "net.minecraft.network.chat.TextColor"), "fromLegacyFormat",
                new Class<?>[] { type }, formatting);
        return color == null ? null : call(color, "getValue");
    }

    /** {@code ChatFormatting.getById(id)}: the colours were 0 to 15 in their order, and a negative id was reset. */
    public static Object chatFormattingById(int id, Class<?> owner) {
        Object[] values = owner.getEnumConstants();

        if (id < 0) {
            for (Object value : values) {
                if (((Enum<?>) value).name().equals("RESET")) {
                    return value;
                }
            }

            return null;
        }

        return id < Math.min(16, values.length) ? values[id] : null;
    }

    /** {@code entity.getServer()}: {@code entity.level().getServer()}, null on the client as it was. */
    public static Object entityServer(Object entity) {
        Object level = entity == null ? null : call(entity, "level");
        return level == null ? null : call(level, "getServer");
    }

    /**
     * {@code material.humanoidProperties(properties, type)}: {@code properties.humanoidArmor(material, type)}.
     *
     * <p>A material from before 1.21.2 is a registry entry of another shape,
     * which reaches here as nothing. Then the item is made from its properties
     * and is worn in its type's slot, without the material's protection.
     */
    public static Object armorHumanoidProperties(Object material, Object properties, Object type) {
        if (properties == null) {
            return null;
        }

        for (Method method : properties.getClass().getMethods()) {
            if (method.getName().equals("humanoidArmor") && method.getParameterCount() == 2
                    && method.getParameterTypes()[0].isInstance(material)
                    && method.getParameterTypes()[1].isInstance(type)) {
                return invoke(method, properties, material, type);
            }
        }

        if (ARMOR_WITHOUT_MATERIAL.compareAndSet(false, true)) {
            studios.milkdromeda.octo.util.OctoLog.of(Shims.class).warn("an armour item's material is from an older "
                    + "Minecraft and has no counterpart here; such items are worn, but give no protection");
        }

        Object slot = null;

        try {
            slot = type == null ? null : call(type, "getSlot");
        } catch (RuntimeException e) {
            // Not a type that says where it is worn.
        }

        return slot instanceof Enum<?> worn
                ? callWith(properties, "equippable", new Class<?>[] { worn.getDeclaringClass() }, worn)
                : properties;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean ARMOR_WITHOUT_MATERIAL =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** {@code OitPipelineSet.builder(id, base)}: the game's builder, named after the whole identifier. */
    public static Object oitPipelineBuilder(Object id, Object base, Class<?> owner) {
        String name = String.valueOf(id).replace(':', '/');
        return callStatic(owner, "builder", new Class<?>[] { String.class,
                game(owner, "com.mojang.renderpearl.api.pipeline.RenderPipeline$Builder") }, name, base);
    }

    /** {@code RenderSystem.renderThreadTesselator()}: the one tesselator. */
    public static Object renderThreadTesselator(Class<?> owner) {
        return callStatic(game(owner, "com.mojang.blaze3d.vertex.Tesselator"), "getInstance", new Class<?>[0]);
    }

    /** {@code loop.tell(task)}: queued to run on the loop's thread, as it was. */
    public static void eventLoopTell(Object loop, Object task) {
        for (Class<?> type = loop.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals("schedule") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isInstance(task)) {
                    try {
                        method.setAccessible(true);
                        method.invoke(loop, task);
                        return;
                    } catch (InvocationTargetException e) {
                        throw sneakyThrow(e.getCause());
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
        }

        ((java.util.concurrent.Executor) loop).execute((Runnable) task);
    }

    private static Object gui(Object minecraft) {
        try {
            return minecraft.getClass().getField("gui").get(minecraft);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("this Minecraft has no Gui", e);
        }
    }

    /** @return the shim's name for this static field, or {@code null} when there is none */
    static String fieldShimFor(String owner, String name, String descriptor) {
        return FIELD_SHIMS.get(filed(owner + "." + name + ":" + descriptor));
    }

    static String owner() {
        return OWNER;
    }

    /** The shim's own descriptor, by the convention above. */
    static String descriptorFor(String descriptor, boolean isStatic) {
        StringBuilder out = new StringBuilder("(");

        if (!isStatic) {
            out.append("Ljava/lang/Object;");
        }

        for (Type argument : Type.getArgumentTypes(descriptor)) {
            out.append(erased(argument));
        }

        if (isStatic) {
            out.append("Ljava/lang/Class;");
        }

        return out.append(')').append(erased(Type.getReturnType(descriptor))).toString();
    }

    /** A constructor shim's descriptor: the arguments by the convention above, the object made as the result. */
    static String constructorDescriptor(String descriptor) {
        StringBuilder out = new StringBuilder("(");

        for (Type argument : Type.getArgumentTypes(descriptor)) {
            out.append(erased(argument));
        }

        return out.append(")Ljava/lang/Object;").toString();
    }

    private static String erased(Type type) {
        return type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY ? "Ljava/lang/Object;"
                : type.getDescriptor();
    }

    // ------------------------------------------------------------ DataFixerUpper

    /** {@code DataResult.get()}: the value on the left, or the error on the right. */
    public static Object dataResultGet(Object result) {
        Optional<?> value = (Optional<?>) call(result, "result");

        if (value.isPresent()) {
            return either(result, "left", value.get());
        }

        Optional<?> error = (Optional<?>) call(result, "error");
        return either(result, "right", error.orElse(null));
    }

    /**
     * {@code DataResult.getOrThrow(allowPartial, onError)}: the value, or the
     * error reported and then the partial value if allowed, or an exception.
     */
    @SuppressWarnings("unchecked")
    public static Object dataResultGetOrThrow(Object result, boolean allowPartial, Object onError) {
        Optional<?> value = (Optional<?>) call(result, "result");

        if (value.isPresent()) {
            return value.get();
        }

        Optional<?> error = (Optional<?>) call(result, "error");
        String message = error.map(found -> String.valueOf(call(found, "message"))).orElse("unknown error");

        if (onError instanceof Consumer<?> consumer) {
            ((Consumer<String>) consumer).accept(message);
        }

        if (allowPartial && error.isPresent()) {
            Optional<?> partial = (Optional<?>) call(error.get(), "partialValue");

            if (partial.isPresent()) {
                return partial.get();
            }
        }

        throw new RuntimeException(message);
    }

    /** {@code DataResult.error(String)}, now {@code error(Supplier)}. */
    public static Object dataResultError(Object message, Class<?> owner) {
        return callStatic(owner, "error", new Class<?>[] { Supplier.class },
                (Supplier<String>) () -> String.valueOf(message));
    }

    /** {@code DataResult.error(String, partial)}, now {@code error(Supplier, partial)}. */
    public static Object dataResultErrorWithPartial(Object message, Object partial, Class<?> owner) {
        return callStatic(owner, "error", new Class<?>[] { Supplier.class, Object.class },
                (Supplier<String>) () -> String.valueOf(message), partial);
    }

    private static Object either(Object context, String side, Object value) {
        try {
            Class<?> either = Class.forName("com.mojang.datafixers.util.Either", false,
                    context.getClass().getClassLoader());
            return either.getMethod(side, Object.class).invoke(null, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("DataFixerUpper's Either is not reachable", e);
        }
    }

    // ------------------------------------------------------ block state properties

    /**
     * {@code DirectionProperty.create(name)}, every direction. DirectionProperty
     * went in 1.21.2, when a property of directions became an
     * {@code EnumProperty<Direction>} like any other; restored, it would extend
     * a class that is final now. Its factories are EnumProperty's with the enum
     * class filled in.
     */
    public static Object directionProperty(Object name, Class<?> owner) {
        return callStatic(owner, "create", new Class<?>[] { String.class, Class.class }, name, direction(owner));
    }

    /** {@code DirectionProperty.create(name, filter)}. */
    public static Object directionPropertyWhere(Object name, Object filter, Class<?> owner) {
        return callStatic(owner, "create", new Class<?>[] { String.class, Class.class, Predicate.class }, name,
                direction(owner), filter);
    }

    /** {@code DirectionProperty.create(name, directions...)}. */
    public static Object directionPropertyOf(Object name, Object directions, Class<?> owner) {
        return callStatic(owner, "create", new Class<?>[] { String.class, Class.class, Enum[].class }, name,
                direction(owner), directions);
    }

    /** {@code DirectionProperty.create(name, directions)}, from any collection. */
    public static Object directionPropertyFrom(Object name, Object directions, Class<?> owner) {
        return callStatic(owner, "create", new Class<?>[] { String.class, Class.class, List.class }, name,
                direction(owner), new ArrayList<>((Collection<?>) directions));
    }

    private static Class<?> direction(Class<?> context) {
        try {
            return Class.forName("net.minecraft.core.Direction", false, context.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("the game's Direction is not reachable", e);
        }
    }

    // ------------------------------------------------------------------- NBT

    /** {@code NbtUtils.writeBlockPos(pos)}: the position as an int array of x, y and z. */
    public static Object nbtWriteBlockPos(Object pos, Class<?> owner) {
        return intArrayTag(owner, new int[] { (int) call(pos, "getX"), (int) call(pos, "getY"),
                (int) call(pos, "getZ") });
    }

    /** {@code NbtUtils.readBlockPos(tag, key)}: the position written that way, if there is one. */
    public static Object nbtReadBlockPos(Object tag, Object key, Class<?> owner) {
        Optional<?> array = (Optional<?>) callWith(tag, "getIntArray", new Class<?>[] { String.class }, key);
        return array.filter(found -> ((int[]) found).length == 3).map(found -> {
            int[] xyz = (int[]) found;
            return construct(game(owner, "net.minecraft.core.BlockPos"),
                    new Class<?>[] { int.class, int.class, int.class }, xyz[0], xyz[1], xyz[2]);
        });
    }

    /** {@code NbtUtils.createUUID(uuid)}: the four ints of it. */
    public static Object nbtCreateUuid(Object uuid, Class<?> owner) {
        return intArrayTag(owner, uuidInts(owner, uuid));
    }

    /** {@code NbtUtils.loadUUID(tag)}: the UUID in an int array tag, or null. */
    public static Object nbtLoadUuid(Object tag, Class<?> owner) {
        return uuidOf(owner, tag);
    }

    /** {@code CompoundTag.putUUID(key, uuid)}. */
    public static void compoundPutUuid(Object tag, Object key, Object uuid) {
        callWith(tag, "putIntArray", new Class<?>[] { String.class, int[].class }, key,
                uuidInts(tag.getClass(), uuid));
    }

    /** {@code CompoundTag.getUUID(key)}: the UUID put there, or null. */
    public static Object compoundGetUuid(Object tag, Object key) {
        return uuidOf(tag.getClass(), callWith(tag, "get", new Class<?>[] { String.class }, key));
    }

    /** {@code CompoundTag.hasUUID(key)}. */
    public static boolean compoundHasUuid(Object tag, Object key) {
        return compoundGetUuid(tag, key) != null;
    }

    /** {@code CompoundTag.putIntArray(key, list)}. */
    public static void compoundPutIntList(Object tag, Object key, Object values) {
        int[] array = ((List<?>) values).stream().mapToInt(value -> ((Number) value).intValue()).toArray();
        callWith(tag, "putIntArray", new Class<?>[] { String.class, int[].class }, key, array);
    }

    /** {@code Tag.getAsString()}: a string tag's string, and anything else as written in commands. */
    public static Object tagAsString(Object tag) {
        Optional<?> string = (Optional<?>) call(tag, "asString");
        return string.isPresent() ? string.get() : String.valueOf(tag);
    }

    /** {@code TagParser.parseTag(text)}, now {@code parseCompoundFully}. */
    public static Object tagParserParseTag(Object text, Class<?> owner) {
        return callStatic(owner, "parseCompoundFully", new Class<?>[] { String.class }, text);
    }

    private static Object intArrayTag(Class<?> context, int[] values) {
        return construct(game(context, "net.minecraft.nbt.IntArrayTag"), new Class<?>[] { int[].class },
                (Object) values);
    }

    private static int[] uuidInts(Class<?> context, Object uuid) {
        return (int[]) callStatic(game(context, "net.minecraft.core.UUIDUtil"), "uuidToIntArray",
                new Class<?>[] { java.util.UUID.class }, uuid);
    }

    private static Object uuidOf(Class<?> context, Object tag) {
        if (tag == null || !tag.getClass().getName().equals("net.minecraft.nbt.IntArrayTag")) {
            return null;
        }

        int[] values = (int[]) call(tag, "getAsIntArray");
        return values.length != 4 ? null : callStatic(game(context, "net.minecraft.core.UUIDUtil"),
                "uuidFromIntArray", new Class<?>[] { int[].class }, (Object) values);
    }

    private static Class<?> game(Class<?> context, String name) {
        BridgeRelease release = bridged;

        try {
            return Class.forName(release == null ? name
                    : release.nameNow(name.replace('.', '/')).replace('/', '.'), true, context.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("the game's " + name + " is not reachable", e);
        }
    }

    /** The release everything here is written for, when the game is a later one. */
    private static volatile BridgeRelease bridged;

    /** Has the shims looked up and answered for a game past the release they are written for. */
    public static void bridgeFrom(BridgeRelease release) {
        bridged = release;
    }

    /** What a shim is filed under, for a member as the running game's names spell it. */
    private static String filed(String member) {
        BridgeRelease release = bridged;
        return release == null ? member : release.then(member).orElse(member);
    }

    private static Object construct(Class<?> type, Class<?>[] parameters, Object... arguments) {
        try {
            return type.getConstructor(parameters).newInstance(arguments);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException runtime ? runtime : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getName() + " could not be made", e);
        }
    }

    /** A public method with parameters, on the receiver's class. */
    private static Object callWith(Object target, String name, Class<?>[] parameters, Object... arguments) {
        try {
            Method method = target.getClass().getMethod(name, parameters);
            method.setAccessible(true);
            return invoke(method, target, arguments);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(target.getClass().getName() + " has no " + name, e);
        }
    }

    // -------------------------------------------------------------- NeoForge

    private static volatile Object[] legacySerializers;

    public static Object serializerOptionalUuid(Class<?> owner) {
        return legacySerializers(owner)[0];
    }

    public static Object serializerCompoundTag(Class<?> owner) {
        return legacySerializers(owner)[1];
    }

    /**
     * Both made and registered together, the first time either is asked
     * for, so a client and a server agree on the numbers they are sent by.
     */
    private static Object[] legacySerializers(Class<?> owner) {
        Object[] made = legacySerializers;

        if (made != null) {
            return made;
        }

        synchronized (Shims.class) {
            if (legacySerializers == null) {
                Class<?> serializers = game(owner, SERIALIZERS.replace('/', '.'));
                Class<?> serializer = game(owner, SERIALIZER.replace('/', '.'));
                Class<?> codecs = game(owner, "net.minecraft.network.codec.ByteBufCodecs");
                Class<?> streamCodec = game(owner, "net.minecraft.network.codec.StreamCodec");
                Object uuids = callStatic(codecs, "optional", new Class<?>[] { streamCodec },
                        staticField(game(owner, "net.minecraft.core.UUIDUtil"), "STREAM_CODEC"));
                Object[] out = {
                        callStatic(serializer, "forValueType", new Class<?>[] { streamCodec }, uuids),
                        callStatic(serializer, "forValueType", new Class<?>[] { streamCodec },
                                staticField(codecs, "COMPOUND_TAG")) };

                for (Object each : out) {
                    callStatic(serializers, "registerSerializer", new Class<?>[] { serializer }, each);
                }

                legacySerializers = out;
            }

            return legacySerializers;
        }
    }

    /** {@code FluidStack.FLUID_NON_EMPTY_CODEC}: a fluid, by its registry name. */
    public static Object fluidHolderCodec(Class<?> owner) {
        Object fluids = staticField(game(owner, "net.minecraft.core.registries.BuiltInRegistries"), "FLUID");
        return callWith(fluids, "holderByNameCodec", new Class<?>[0]);
    }

    /** {@code FluidIngredient.MAP_CODEC_NONEMPTY}: its codec, read as a map. */
    public static Object fluidIngredientMapCodec(Class<?> owner) {
        Object codec = staticField(owner, "CODEC");
        Class<?> codecType = game(owner, "com.mojang.serialization.Codec");
        return callStatic(game(owner, "com.mojang.serialization.MapCodec"), "assumeMapUnsafe",
                new Class<?>[] { codecType }, codec);
    }

    // -------------------------------------------------------------- registries

    /** {@code BuiltInRegistries.getVanillaRegistrationOrder()}: every registry's name, in the order it was made. */
    public static Object vanillaRegistrationOrder(Class<?> owner) {
        Object root = staticField(owner, "REGISTRY");
        java.util.Set<Object> out = new java.util.LinkedHashSet<>();

        for (Object registry : (Iterable<?>) root) {
            Object key = callWith(root, "getKey", new Class<?>[] { Object.class }, registry);

            if (key != null) {
                out.add(key);
            }
        }

        return out;
    }

    // ------------------------------------------------------------------- tags

    /** {@code ItemTags.create(id)} and its kin: a tag key of the registry the owner's tags are for. */
    public static Object tagsCreate(Object id, Class<?> owner) {
        String registry = switch (owner.getSimpleName()) {
            case "BlockTags" -> "BLOCK";
            case "FluidTags" -> "FLUID";
            case "EntityTypeTags" -> "ENTITY_TYPE";
            case "BiomeTags" -> "BIOME";
            default -> "ITEM";
        };
        return tagKey(owner, registry, id);
    }

    /** {@code DyeColor.getTag()}: the common tag for dyes of that colour, {@code c:dyes/red}. */
    /** {@code InteractionResult.sidedSuccess(client)}: a success, swinging the arm on the client as it did. */
    public static Object interactionSidedSuccess(boolean client, Class<?> owner) {
        return staticField(owner, client ? "SUCCESS" : "SUCCESS_SERVER");
    }

    public static Object dyeColorTag(Object color) {
        Class<?> identifier = game(color.getClass(), "net.minecraft.resources.Identifier");
        Object id = callStatic(identifier, "fromNamespaceAndPath", new Class<?>[] { String.class, String.class }, "c",
                "dyes/" + call(color, "getName"));
        return tagKey(color.getClass(), "ITEM", id);
    }

    public static Object toolRuleMinesAndDrops(Object tag, float speed, Class<?> owner) {
        return callStatic(owner, "minesAndDrops", new Class<?>[] { game(owner, "net.minecraft.core.HolderSet"),
                float.class }, blocksOf(owner, tag), speed);
    }

    public static Object toolRuleMinesAndDropsList(Object blocks, float speed, Class<?> owner) {
        Class<?> holderSet = game(owner, "net.minecraft.core.HolderSet");
        java.util.function.Function<Object, Object> holder = block -> callWith(block, "builtInRegistryHolder",
                new Class<?>[0]);
        Object set = callStatic(holderSet, "direct", new Class<?>[] { java.util.function.Function.class,
                java.util.Collection.class }, holder, blocks);
        return callStatic(owner, "minesAndDrops", new Class<?>[] { holderSet, float.class }, set, speed);
    }

    public static Object toolRuleDeniesDrops(Object tag, Class<?> owner) {
        return callStatic(owner, "deniesDrops", new Class<?>[] { game(owner, "net.minecraft.core.HolderSet") },
                blocksOf(owner, tag));
    }

    public static Object toolRuleOverrideSpeed(Object tag, float speed, Class<?> owner) {
        return callStatic(owner, "overrideSpeed", new Class<?>[] { game(owner, "net.minecraft.core.HolderSet"),
                float.class }, blocksOf(owner, tag), speed);
    }

    private static Object tagKey(Class<?> context, String registry, Object id) {
        Class<?> registries = game(context, "net.minecraft.core.registries.Registries");
        Class<?> resourceKey = game(context, "net.minecraft.resources.ResourceKey");
        return callStatic(game(context, "net.minecraft.tags.TagKey"), "create",
                new Class<?>[] { resourceKey, game(context, "net.minecraft.resources.Identifier") },
                staticField(registries, registry), id);
    }

    /** The blocks of a tag, as items are given them while they are made: bound once tags load. */
    private static Object blocksOf(Class<?> context, Object tag) {
        Class<?> builtIn = game(context, "net.minecraft.core.registries.BuiltInRegistries");
        Class<?> registry = game(context, "net.minecraft.core.Registry");
        Object lookup = callStatic(builtIn, "acquireBootstrapRegistrationLookup", new Class<?>[] { registry },
                staticField(builtIn, "BLOCK"));
        return callWith(lookup, "getOrThrow", new Class<?>[] { game(context, "net.minecraft.tags.TagKey") }, tag);
    }

    /** {@code CreativeModeTab.builder()}: a builder for the top row, as the loaders' own makes. */
    public static Object creativeTabBuilder(Class<?> owner) {
        Class<?> row = game(owner, "net.minecraft.world.item.CreativeModeTab$Row");
        return callStatic(owner, "builder", new Class<?>[] { row, int.class }, staticField(row, "TOP"), 0);
    }

    // --------------------------------------------------------------- rendering

    /** {@code poseStack.mulPose(quaternion)}: the same turn, about the origin. */
    public static void poseStackRotate(Object poseStack, Object quaternion) {
        callWith(poseStack, "rotateAround", new Class<?>[] { game(poseStack.getClass(), "org.joml.Quaternionfc"),
                float.class, float.class, float.class }, quaternion, 0f, 0f, 0f);
    }

    /** {@code RenderType.chunkBufferLayers()}: the layers the block layer shims above hand out, once each. */
    public static Object renderTypeLayers(Class<?> owner) {
        java.util.LinkedHashSet<Object> layers = new java.util.LinkedHashSet<>();
        layers.add(renderTypeSolid(owner));
        layers.add(renderTypeCutout(owner));
        layers.add(renderTypeTranslucent(owner));
        layers.remove(null);
        return List.copyOf(layers);
    }

    public static Object renderTypeSolid(Class<?> owner) {
        return renderTypes(owner, "solidMovingBlock");
    }

    public static Object renderTypeCutout(Class<?> owner) {
        return renderTypes(owner, "cutoutMovingBlock");
    }

    public static Object renderTypeTranslucent(Class<?> owner) {
        return renderTypes(owner, "translucentMovingBlock");
    }

    public static void putBulkDataReading(Object consumer, Object pose, Object quad, float red, float green, float blue,
            float alpha, int light, int overlay, boolean readAlpha) {
        studios.milkdromeda.octo.bridge.client.LegacyModels.putBulkData(consumer, pose, quad, red, green, blue, alpha,
                light, overlay);
    }

    /** The per-corner form: the corners' average brightness and the first corner's light, which a flat quad shares. */
    public static void putBulkDataCorners(Object consumer, Object pose, Object quad, Object brightness, float red,
            float green, float blue, float alpha, Object lights, int overlay, boolean readAlpha) {
        float shade = 1f;

        if (brightness instanceof float[] values && values.length > 0) {
            shade = 0f;

            for (float value : values) {
                shade += value;
            }

            shade /= values.length;
        }

        int light = lights instanceof int[] values && values.length > 0 ? values[0] : 0xF000F0;
        studios.milkdromeda.octo.bridge.client.LegacyModels.putBulkData(consumer, pose, quad, red * shade,
                green * shade, blue * shade, alpha, light, overlay);
    }

    /** {@code new BufferBuilder(bytes, mode, format)}: the draw mode becomes the topology of the same name. */
    public static Object newBufferBuilder(Object bytes, Object mode, Object format) {
        Class<?> builder = game(bytes.getClass(), "com.mojang.blaze3d.vertex.BufferBuilder");
        Class<?> topology = game(bytes.getClass(), "com.mojang.renderpearl.api.pipeline.PrimitiveTopology");
        String name = mode instanceof Enum<?> value ? value.name() : "QUADS";

        if (name.equals("LINE_STRIP")) {
            name = "DEBUG_LINE_STRIP";
        }

        Object primitive = staticField(topology, name);
        format = oldLayout(bytes.getClass(), format);

        for (java.lang.reflect.Constructor<?> constructor : builder.getConstructors()) {
            Class<?>[] parameters = constructor.getParameterTypes();

            if (parameters.length == 3 && parameters[1] == topology && parameters[2].isInstance(format)) {
                try {
                    return constructor.newInstance(bytes, primitive, format);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("could not make a buffer builder", e);
                }
            }
        }

        throw new IllegalStateException("no buffer builder takes " + format);
    }

    private static volatile Object oldBlockFormat;

    /**
     * The block format laid out as code from before 26.x reads it back. 26.x
     * dropped the normal from its block vertices — 28 bytes, where 1.21 had
     * 32 — and code that copies vertex data out of a buffer it built, Catnip's
     * template meshes among it, reads each vertex at the old offsets and runs
     * off the end. A buffer such code builds in the block format gets the
     * old layout back: position, colour, texture, light, normal.
     */
    static Object oldLayout(Class<?> anchor, Object format) {
        try {
            Class<?> defaults = game(anchor, "com.mojang.blaze3d.vertex.DefaultVertexFormat");

            if (format != staticField(defaults, "BLOCK")) {
                return format;
            }

            Object built = oldBlockFormat;

            if (built == null) {
                Class<?> vertexFormat = game(anchor, "com.mojang.renderpearl.api.vertex.VertexFormat");
                Class<?> gpuFormat = game(anchor, "com.mojang.renderpearl.api.GpuFormat");
                Object builder = callStatic(vertexFormat, "builder", new Class<?>[] { int.class }, 0);
                java.lang.reflect.Method add = builder.getClass().getMethod("addAttribute", String.class, gpuFormat);
                add.invoke(builder, "Position", staticField(gpuFormat, "RGB32_FLOAT"));
                add.invoke(builder, "Color", staticField(gpuFormat, "RGBA8_UNORM"));
                add.invoke(builder, "UV0", staticField(gpuFormat, "RG32_FLOAT"));
                add.invoke(builder, "UV2", staticField(gpuFormat, "RG16_SINT"));
                add.invoke(builder, "Normal", staticField(gpuFormat, "RGBA8_SNORM"));
                built = builder.getClass().getMethod("build").invoke(builder);
                oldBlockFormat = built;
            }

            return built;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return format;
        }
    }

    public static Object quadVertices(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.vertices(quad);
    }

    public static Object quadSprite(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.sprite(quad);
    }

    public static int quadTint(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.tintIndex(quad);
    }

    public static boolean quadTinted(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.tintIndex(quad) != -1;
    }

    public static boolean quadShade(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.shade(quad);
    }

    public static boolean quadAmbientOcclusion(Object quad) {
        return true;
    }

    public static Object quadDirection(Object quad) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.direction(quad);
    }

    public static Object newQuad(Object vertices, int tintIndex, Object direction, Object sprite, boolean shade) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.make((int[]) vertices, tintIndex, direction, sprite,
                shade);
    }

    public static Object newQuadWithOcclusion(Object vertices, int tintIndex, Object direction, Object sprite,
            boolean shade, boolean ambientOcclusion) {
        return studios.milkdromeda.octo.bridge.client.LegacyQuads.make((int[]) vertices, tintIndex, direction, sprite,
                shade, ambientOcclusion);
    }

    /** {@code registry.asLookup()}: the registry, which is its own lookup now. */
    private static Map.Entry<String, String> savedData(String storage, String method, String shim) {
        return Map.entry("net/minecraft/world/level/storage/" + storage + "." + method
                + "(Lnet/minecraft/world/level/saveddata/SavedData$Factory;Ljava/lang/String;)"
                + "Lnet/minecraft/world/level/saveddata/SavedData;", shim);
    }

    public static Object savedDataComputeIfAbsent(Object storage, Object factory, Object name) {
        return studios.milkdromeda.octo.bridge.SavedDataFactories.computeIfAbsent(storage, factory, (String) name);
    }

    public static Object savedDataGet(Object storage, Object factory, Object name) {
        return studios.milkdromeda.octo.bridge.SavedDataFactories.get(storage, factory, (String) name);
    }

    /** {@code Block.getShapeForEachState(shape)}: each of the block's states with its shape. */
    @SuppressWarnings("unchecked")
    public static Object blockShapesByState(Object block, Object shape) {
        Object definition = callWith(block, "getStateDefinition", new Class<?>[0]);
        java.util.Collection<?> states = (java.util.Collection<?>) callWith(definition, "getPossibleStates",
                new Class<?>[0]);
        Map<Object, Object> out = new java.util.LinkedHashMap<>();

        for (Object state : states) {
            Object each = ((java.util.function.Function<Object, Object>) shape).apply(state);

            if (each != null) {
                out.put(state, each);
            }
        }

        return callStatic(game(block.getClass(), "com.google.common.collect.ImmutableMap"), "copyOf",
                new Class<?>[] { Map.class }, out);
    }

    public static Object stateOcclusionShape(Object state, Object level, Object pos) {
        Object cached = callWith(state, "getOcclusionShape", new Class<?>[0]);
        return cached != null ? cached : blockOcclusionShape(state);
    }

    public static Object stateFaceOcclusionShape(Object state, Object level, Object pos, Object side) {
        Class<?> direction = game(state.getClass(), "net.minecraft.core.Direction");

        try {
            Object cached = callWith(state, "getFaceOcclusionShape", new Class<?>[] { direction }, side);

            if (cached != null) {
                return cached;
            }
        } catch (RuntimeException e) {
            // The cache is not there yet.
        }

        Object whole = blockOcclusionShape(state);
        return callWith(whole, "getFaceShape", new Class<?>[] { direction }, side);
    }

    /** {@code block.getOcclusionShape(state)}, worked out rather than read from the state's cache. */
    private static Object blockOcclusionShape(Object state) {
        Object block = callWith(state, "getBlock", new Class<?>[0]);
        Class<?> stateType = game(state.getClass(), STATE.replace('/', '.'));

        for (Class<?> at = block.getClass(); at != null; at = at.getSuperclass()) {
            try {
                Method method = at.getDeclaredMethod("getOcclusionShape", stateType);
                method.setAccessible(true);
                return invoke(method, block, state);
            } catch (NoSuchMethodException e) {
                // Declared higher up.
            }
        }

        throw new IllegalStateException(block.getClass().getName() + " has no getOcclusionShape(BlockState)");
    }

    public static int paletteIdFor(Object palette, Object value) {
        Class<?> resize = game(palette.getClass(), "net.minecraft.world.level.chunk.PaletteResize");
        Object noResize = callStatic(resize, "noResizeExpected", new Class<?>[0]);
        return (int) callWith(palette, "idFor", new Class<?>[] { Object.class, resize }, value, noResize);
    }

    public static Object advancementPlayerCodec(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.world.level.storage.loot.predicates.LootItemCondition"),
                "CODEC");
    }

    public static Object itemPredicateOfItems(Object builder, Object items) {
        Class<?> getter = game(builder.getClass(), "net.minecraft.core.HolderGetter");
        Class<?> itemLikes = game(builder.getClass(), "[Lnet.minecraft.world.level.ItemLike;");
        return callWith(builder, "of", new Class<?>[] { getter, itemLikes }, itemRegistry(builder), items);
    }

    /**
     * {@code ItemPredicate.Builder.of(tag)}: the items of the tag. Mods built
     * advancements as they loaded, before any tag is; until 1.21.2 the
     * registry handed out the tag to be filled in later, and 26.x throws. The
     * tag is then taken the way the registry takes one for registration, so it
     * is filled in with the others when tags load.
     */
    public static Object itemPredicateOfTag(Object builder, Object tag) {
        Class<?> getter = game(builder.getClass(), "net.minecraft.core.HolderGetter");
        Class<?> tagKey = game(builder.getClass(), "net.minecraft.tags.TagKey");

        try {
            return callWith(builder, "of", new Class<?>[] { getter, tagKey }, itemRegistry(builder), tag);
        } catch (IllegalStateException e) {
            Object named = tagForRegistration(itemRegistry(builder), tag);

            if (named == null) {
                throw e;
            }

            try {
                java.lang.reflect.Field items = builder.getClass().getDeclaredField("items");
                items.setAccessible(true);
                items.set(builder, Optional.of(named));
                return builder;
            } catch (ReflectiveOperationException | RuntimeException unreachable) {
                throw e;
            }
        }
    }

    /** The registry's own unbound named set for a tag, bound when tags load; {@code null} if it has none. */
    private static Object tagForRegistration(Object registry, Object tag) {
        for (Class<?> type = registry.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod("getOrCreateTagForRegistration", tag.getClass());
                method.setAccessible(true);
                return method.invoke(registry, tag);
            } catch (NoSuchMethodException e) {
                // Further up.
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }

        return null;
    }

    private static Object itemRegistry(Object context) {
        return staticField(game(context.getClass(), "net.minecraft.core.registries.BuiltInRegistries"), "ITEM");
    }

    public static void craftingSize(int width, int height, Class<?> owner) {
        studios.milkdromeda.octo.bridge.CraftingSize.set(width, height);
    }

    /** {@code Ingredient.of(stacks...)}: an ingredient of the stacks' items. */
    public static Object ingredientOfStacks(Object stacks, Class<?> owner) {
        Class<?> itemLike = game(owner, "net.minecraft.world.level.ItemLike");
        int length = java.lang.reflect.Array.getLength(stacks);
        Object items = java.lang.reflect.Array.newInstance(itemLike, length);

        for (int i = 0; i < length; i++) {
            Object stack = java.lang.reflect.Array.get(stacks, i);
            java.lang.reflect.Array.set(items, i, callWith(stack, "getItem", new Class<?>[0]));
        }

        return callStatic(owner, "of", new Class<?>[] { items.getClass() }, items);
    }

    private static Map.Entry<String, String> cauldron(String field, String type) {
        return Map.entry("net/minecraft/core/cauldron/CauldronInteraction." + field + ":Lnet/minecraft/core/cauldron/"
                + type + ";", "cauldron" + field.charAt(0) + field.substring(1).toLowerCase(java.util.Locale.ROOT)
                        .replace("_snow", "Snow"));
    }

    public static Object cauldronEmpty(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.core.cauldron.CauldronInteractions"), "EMPTY");
    }

    public static Object cauldronWater(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.core.cauldron.CauldronInteractions"), "WATER");
    }

    public static Object cauldronLava(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.core.cauldron.CauldronInteractions"), "LAVA");
    }

    public static Object cauldronPowderSnow(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.core.cauldron.CauldronInteractions"), "POWDER_SNOW");
    }

    /** {@code CauldronInteraction.newInteractionMap(name)}: a dispatcher of its own, empty. */
    public static Object cauldronNewMap(Object name, Class<?> owner) {
        return construct(game(owner, "net.minecraft.core.cauldron.CauldronInteraction$Dispatcher"), new Class<?>[0]);
    }

    /** {@code new Ingredient(custom)}: NeoForge's {@code ICustomIngredient.toVanilla()}. */
    public static Object newCustomIngredient(Object custom) {
        try {
            return studios.milkdromeda.octo.bridge.CustomIngredients.make(custom);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("a custom ingredient could not be made into one this game has", e);
        }
    }

    public static Object ingredientCustom(Object ingredient) {
        return studios.milkdromeda.octo.bridge.CustomIngredients.customOf(ingredient);
    }

    public static boolean ingredientIsCustom(Object ingredient) {
        return ingredientCustom(ingredient) != null;
    }

    public static boolean ingredientIsSimple(Object ingredient) {
        Object custom = ingredientCustom(ingredient);
        return custom == null || (boolean) callWith(custom, "isSimple", new Class<?>[0]);
    }

    public static boolean ingredientHasNoItems(Object ingredient) {
        return ((java.util.stream.Stream<?>) callWith(ingredient, "items", new Class<?>[0])).findAny().isEmpty();
    }

    /** {@code ingredient.getItems()}: a stack of one of each item it accepts. */
    public static Object ingredientStacks(Object ingredient) {
        try {
            return studios.milkdromeda.octo.bridge.CustomIngredients.stacks(ingredient);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("an ingredient's items could not be listed", e);
        }
    }

    public static Object ingredientEmpty(Class<?> owner) {
        try {
            return studios.milkdromeda.octo.bridge.CustomIngredients.empty(owner.getClassLoader());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("an empty ingredient could not be made", e);
        }
    }

    public static Object ingredientListCodec(Class<?> owner) {
        Object codec = staticField(owner, "CODEC");
        return callWith(codec, "listOf", new Class<?>[0]);
    }

    /** {@code Ingredient.of(tag)}: an ingredient of the tag's items, bound once tags load. */
    public static Object ingredientOfTag(Object tag, Class<?> owner) {
        return callStatic(owner, "of", new Class<?>[] { game(owner, "net.minecraft.core.HolderSet") },
                tagSet(owner, "ITEM", tag));
    }

    /** {@code SizedFluidIngredient.of(tag, amount)}. */
    public static Object sizedFluidOfTag(Object tag, int amount, Class<?> owner) {
        Class<?> fluidIngredient = game(owner, "net.neoforged.neoforge.fluids.crafting.FluidIngredient");
        Object ingredient = callStatic(fluidIngredient, "of",
                new Class<?>[] { game(owner, "net.minecraft.core.HolderSet") }, tagSet(owner, "FLUID", tag));
        return construct(owner, new Class<?>[] { fluidIngredient, int.class }, ingredient, amount);
    }

    /** {@code SizedFluidIngredient.of(stack)}: the stack's fluid, in the stack's amount. */
    public static Object sizedFluidOfStack(Object stack, Class<?> owner) {
        Class<?> fluidIngredient = game(owner, "net.neoforged.neoforge.fluids.crafting.FluidIngredient");
        Class<?> fluidType = game(owner, "net.minecraft.world.level.material.Fluid");
        Object fluids = java.lang.reflect.Array.newInstance(fluidType, 1);
        java.lang.reflect.Array.set(fluids, 0, callWith(stack, "getFluid", new Class<?>[0]));
        Object ingredient = callStatic(fluidIngredient, "of", new Class<?>[] { fluids.getClass() }, fluids);
        int amount = (int) callWith(stack, "getAmount", new Class<?>[0]);
        return construct(owner, new Class<?>[] { fluidIngredient, int.class }, ingredient, amount);
    }

    /** A tag's entries in one of the game's built-in registries, as a set bound once tags load. */
    private static Object tagSet(Class<?> context, String registry, Object tag) {
        Class<?> builtIn = game(context, "net.minecraft.core.registries.BuiltInRegistries");
        Class<?> registryType = game(context, "net.minecraft.core.Registry");
        Object lookup = callStatic(builtIn, "acquireBootstrapRegistrationLookup", new Class<?>[] { registryType },
                staticField(builtIn, registry));
        return callWith(lookup, "getOrThrow", new Class<?>[] { game(context, "net.minecraft.tags.TagKey") }, tag);
    }

    /** {@code EntityType.Builder.build(name)}: built under the id it is being registered as. */
    public static Object entityTypeBuild(Object builder, Object name) {
        Class<?> resourceKey = game(builder.getClass(), "net.minecraft.resources.ResourceKey");
        Class<?> identifier = game(builder.getClass(), "net.minecraft.resources.Identifier");
        Object registry = staticField(game(builder.getClass(), "net.minecraft.core.registries.Registries"),
                "ENTITY_TYPE");
        // The name it is given decides; the entry being registered only lends
        // its namespace to a bare name. Registrate builds one entity type
        // while registering another, and taking that one's whole id gave
        // Create's contraption the stationary contraption's.
        Object current = studios.milkdromeda.octo.bridge.RegistrationContext.currentId("entity_type");
        String text = String.valueOf(name).toLowerCase(java.util.Locale.ROOT);

        if (text.indexOf(':') < 0) {
            String namespace = "minecraft";

            if (current != null) {
                String full = current.toString();
                namespace = full.indexOf(':') < 0 ? namespace : full.substring(0, full.indexOf(':'));
            }

            text = namespace + ":" + text;
        }

        Object id = callStatic(identifier, "parse", new Class<?>[] { String.class }, text);

        Object key = callStatic(resourceKey, "create", new Class<?>[] { resourceKey, identifier }, registry, id);
        return callWith(builder, "build", new Class<?>[] { resourceKey }, key);
    }

    /** {@code EntityType.create(level)}: made as an entity read back from the world is. */
    public static Object entityTypeCreate(Object type, Object level) {
        Class<?> levelType = game(type.getClass(), "net.minecraft.world.level.Level");
        Class<?> reason = game(type.getClass(), "net.minecraft.world.entity.EntitySpawnReason");
        return callWith(type, "create", new Class<?>[] { levelType, reason }, level, staticField(reason, "LOAD"));
    }

    public static Object recipeSerializerShaped(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.world.item.crafting.ShapedRecipe"), "SERIALIZER");
    }

    public static Object recipeSerializerShapeless(Class<?> owner) {
        return staticField(game(owner, "net.minecraft.world.item.crafting.ShapelessRecipe"), "SERIALIZER");
    }

    /** {@code ArgumentTypeInfos.registerByClass(type, info)}: the info, filed under its argument's class. */
    @SuppressWarnings("unchecked")
    public static Object argumentRegisterByClass(Object type, Object info, Class<?> owner) {
        try {
            java.lang.reflect.Field field = owner.getDeclaredField("BY_CLASS");
            field.setAccessible(true);

            synchronized (owner) {
                ((Map<Object, Object>) field.get(null)).put(type, info);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Unknown to the game, the argument still parses; it is only not sent to clients.
        }

        return info;
    }

    /** {@code BlockEntityType.getValidBlocks()}: the set the type was made with. */
    public static Object blockEntityValidBlocks(Object type) {
        for (Class<?> at = type.getClass(); at != null; at = at.getSuperclass()) {
            try {
                java.lang.reflect.Field field = at.getDeclaredField("validBlocks");
                field.setAccessible(true);
                return field.get(type);
            } catch (NoSuchFieldException e) {
                // Declared higher up.
            } catch (ReflectiveOperationException | RuntimeException e) {
                break;
            }
        }

        return java.util.Set.of();
    }

    public static Object registryAsLookup(Object registry) {
        return registry;
    }

    /** {@code ModelResourceLocation.standalone(id)}: the location with NeoForge's {@code standalone} variant. */
    public static Object modelLocationStandalone(Object id, Class<?> owner) {
        for (java.lang.reflect.Constructor<?> constructor : owner.getConstructors()) {
            Class<?>[] parameters = constructor.getParameterTypes();

            if (parameters.length == 2 && parameters[1] == String.class && parameters[0].isInstance(id)) {
                try {
                    return constructor.newInstance(id, "standalone");
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("could not make a model location for " + id, e);
                }
            }
        }

        throw new IllegalStateException(owner.getName() + " has no (id, variant) constructor");
    }

    public static Object modelManagerModel(Object manager, Object location) {
        return studios.milkdromeda.octo.bridge.client.ExtraModels.model(manager, location);
    }

    public static Object modelManagerMissing(Object manager) {
        return studios.milkdromeda.octo.bridge.client.ExtraModels.missing(manager);
    }

    public static Object bakedModels(Object owner) {
        return studios.milkdromeda.octo.bridge.client.ExtraModels.models(owner);
    }

    public static void registerModel(Object event, Object location) {
        studios.milkdromeda.octo.bridge.client.ExtraModels.request(location);
    }

    public static Object blockRenderer(Object minecraft) {
        return studios.milkdromeda.octo.bridge.client.LegacyModels.blockRenderer(minecraft);
    }

    public static Object modelRenderTypes(Object model, Object state, Object random, Object data) {
        return studios.milkdromeda.octo.bridge.client.LegacyModels.renderTypes(model, state, random, data);
    }

    public static Object modelData(Object model, Object level, Object pos, Object state, Object data) {
        return studios.milkdromeda.octo.bridge.client.LegacyModels.modelData(model, level, pos, state, data);
    }

    public static Object modelQuads(Object model, Object state, Object side, Object random) {
        return studios.milkdromeda.octo.bridge.client.LegacyModels.quads(model, state, side, random);
    }

    public static Object modelQuadsOfLayer(Object model, Object state, Object side, Object random, Object data,
            Object type) {
        return studios.milkdromeda.octo.bridge.client.LegacyModels.quads(model, state, side, random, data, type);
    }

    public static void putBulkData(Object consumer, Object pose, Object quad, float red, float green, float blue,
            float alpha, int light, int overlay) {
        studios.milkdromeda.octo.bridge.client.LegacyModels.putBulkData(consumer, pose, quad, red, green, blue, alpha,
                light, overlay);
    }

    private static Object renderTypes(Class<?> owner, String name) {
        return callStatic(game(owner, "net.minecraft.client.renderer.rendertype.RenderTypes"), name, new Class<?>[0]);
    }

    // ---------------------------------------------------------- capabilities

    private static final String ITEM_HANDLER = "net.neoforged.neoforge.items.IItemHandler";
    private static final String FLUID_HANDLER = "net.neoforged.neoforge.fluids.capability.IFluidHandler";
    private static final String FLUID_HANDLER_ITEM = "net.neoforged.neoforge.fluids.capability.IFluidHandlerItem";
    private static final String ENERGY_STORAGE = "net.neoforged.neoforge.energy.IEnergyStorage";

    /** {@code Capabilities.ItemHandler.BLOCK}, and the nine below it the same way. */
    public static Object legacyItemBlock(Class<?> owner) {
        return legacyCapability(owner, "Block", "item_handler", ITEM_HANDLER, true);
    }

    public static Object legacyItemEntity(Class<?> owner) {
        return legacyCapability(owner, "Entity", "item_handler", ITEM_HANDLER, false);
    }

    public static Object legacyItemEntityAutomation(Class<?> owner) {
        return legacyCapability(owner, "Entity", "item_handler_automation", ITEM_HANDLER, true);
    }

    public static Object legacyItemItem(Class<?> owner) {
        return legacyCapability(owner, "Item", "item_handler", ITEM_HANDLER, false);
    }

    public static Object legacyFluidBlock(Class<?> owner) {
        return legacyCapability(owner, "Block", "fluid_handler", FLUID_HANDLER, true);
    }

    public static Object legacyFluidEntity(Class<?> owner) {
        return legacyCapability(owner, "Entity", "fluid_handler", FLUID_HANDLER, true);
    }

    public static Object legacyFluidItem(Class<?> owner) {
        return legacyCapability(owner, "Item", "fluid_handler_item", FLUID_HANDLER_ITEM, false);
    }

    public static Object legacyEnergyBlock(Class<?> owner) {
        return legacyCapability(owner, "Block", "energy", ENERGY_STORAGE, true);
    }

    public static Object legacyEnergyEntity(Class<?> owner) {
        return legacyCapability(owner, "Entity", "energy", ENERGY_STORAGE, true);
    }

    public static Object legacyEnergyItem(Class<?> owner) {
        return legacyCapability(owner, "Item", "energy", ENERGY_STORAGE, false);
    }

    /**
     * One of the capabilities NeoForge had before its transfer API, made
     * under a name of Octo's own. NeoForge 26 took {@code neoforge:item_handler}
     * for the new resource handlers and refuses a second capability of the
     * same name and another type; under its own name, every mod built for the
     * old one still finds what the others registered.
     *
     * @param kind  {@code Block}, {@code Entity} or {@code Item}
     * @param sided whether it is asked with a direction, rather than nothing
     */
    private static Object legacyCapability(Class<?> owner, String kind, String name, String type, boolean sided) {
        Class<?> identifier = game(owner, "net.minecraft.resources.Identifier");
        Object id = callStatic(identifier, "fromNamespaceAndPath", new Class<?>[] { String.class, String.class },
                "octo", "legacy/" + name);
        Class<?> typeClass;

        try {
            typeClass = Class.forName(type, false, owner.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            typeClass = Object.class;
        }

        return callStatic(game(owner, "net.neoforged.neoforge.capabilities." + kind + "Capability"),
                sided ? "createSided" : "createVoid", new Class<?>[] { identifier, Class.class }, id, typeClass);
    }

    // ---------------------------------------------------------------- stacks

    /**
     * {@code stack.saveOptional(registries)}: the stack as a tag, an empty
     * compound when it is empty. An item or fluid stack, saved the way the
     * game saves one now — through its codec.
     */
    public static Object stackSaveOptional(Object stack, Object registries) {
        if (Boolean.TRUE.equals(call(stack, "isEmpty"))) {
            return construct(game(stack.getClass(), "net.minecraft.nbt.CompoundTag"), new Class<?>[0]);
        }

        return stackSave(stack, registries);
    }

    /** {@code stack.save(registries)}. */
    public static Object stackSave(Object stack, Object registries) {
        Object result = callWith(staticField(stack.getClass(), "CODEC"), "encodeStart",
                new Class<?>[] { game(stack.getClass(), "com.mojang.serialization.DynamicOps"), Object.class },
                nbtOps(stack.getClass(), registries), stack);
        Optional<?> tag = (Optional<?>) call(result, "result");
        return tag.isPresent() ? tag.get()
                : construct(game(stack.getClass(), "net.minecraft.nbt.CompoundTag"), new Class<?>[0]);
    }

    /** {@code stack.save(registries, into)}: saved into the compound given. */
    public static Object stackSaveInto(Object stack, Object registries, Object into) {
        Object saved = stackSave(stack, registries);
        Class<?> compound = game(stack.getClass(), "net.minecraft.nbt.CompoundTag");

        if (compound.isInstance(into) && compound.isInstance(saved)) {
            callWith(into, "merge", new Class<?>[] { compound }, saved);
            return into;
        }

        return saved;
    }

    /** {@code ItemStack.parse(registries, tag)}: the stack, if the tag holds one. */
    public static Object stackParse(Object registries, Object tag, Class<?> owner) {
        Object result = callWith(staticField(owner, "CODEC"), "parse",
                new Class<?>[] { game(owner, "com.mojang.serialization.DynamicOps"), Object.class },
                nbtOps(owner, registries), tag);
        return call(result, "result");
    }

    /** {@code ItemStack.parseOptional(registries, tag)}: the stack, or the empty one. */
    public static Object stackParseOptional(Object registries, Object tag, Class<?> owner) {
        Object empty = staticField(owner, "EMPTY");

        if (tag == null || Boolean.TRUE.equals(call(tag, "isEmpty"))) {
            return empty;
        }

        Optional<?> stack = (Optional<?>) stackParse(registries, tag, owner);
        return stack.isPresent() ? stack.get() : empty;
    }

    /** The NBT ops a stack is written with: with the registries' context when there are some. */
    private static Object nbtOps(Class<?> context, Object registries) {
        Object ops = staticField(game(context, "net.minecraft.nbt.NbtOps"), "INSTANCE");

        if (registries == null) {
            return ops;
        }

        return callWith(registries, "createSerializationContext",
                new Class<?>[] { game(context, "com.mojang.serialization.DynamicOps") }, ops);
    }

    // ---------------------------------------------------------------- recipes

    /**
     * {@code level.getRecipeManager()}: the server's recipe manager, which
     * a server level's {@code recipeAccess()} is. A client level has only the
     * recipes the server sent it, and no manager: in a single-player game it
     * gets the integrated server's, so a mod looking a recipe up on the
     * client (Create's millstone, every tick) finds it; otherwise none.
     */
    public static Object levelRecipeManager(Object level) {
        Object access = call(level, "recipeAccess");
        Class<?> managerType = game(level.getClass(), "net.minecraft.world.item.crafting.RecipeManager");

        if (managerType.isInstance(access)) {
            return access;
        }

        try {
            Object server = call(level, "getServer");

            if (server != null) {
                return call(server, "getRecipeManager");
            }
        } catch (IllegalStateException e) {
            // A client level has no server of its own.
        }

        try {
            Object minecraft = callStatic(game(level.getClass(), "net.minecraft.client.Minecraft"), "getInstance",
                    new Class<?>[0]);
            Object server = minecraft == null ? null : call(minecraft, "getSingleplayerServer");

            if (server != null) {
                return call(server, "getRecipeManager");
            }
        } catch (RuntimeException e) {
            // No integrated server to ask.
        }

        // A client connected to another server has no recipes at all: an
        // empty manager, so a lookup finds nothing rather than failing.
        return EMPTY_RECIPE_MANAGERS.computeIfAbsent(managerType, ignored -> emptyRecipeManager(managerType));
    }

    private static final Map<Class<?>, Object> EMPTY_RECIPE_MANAGERS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** A recipe manager with no recipes, built over a recipe registry with nothing in it. */
    static Object emptyRecipeManager(Class<?> managerType) {
        ClassLoader loader = managerType.getClassLoader();
        Class<?> provider = game(managerType, "net.minecraft.core.HolderLookup$Provider");
        Class<?> registryLookup = game(managerType, "net.minecraft.core.HolderLookup$RegistryLookup");
        Object recipeKey;

        try {
            recipeKey = game(managerType, "net.minecraft.core.registries.Registries").getField("RECIPE").get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the game has no recipe registry key", e);
        }

        Object empty = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[] { registryLookup },
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "listElements", "listTags", "listElementIds", "listTagIds" -> java.util.stream.Stream.empty();
                    case "get" -> Optional.empty();
                    case "key" -> recipeKey;
                    case "registryLifecycle" -> callStatic(
                            game(managerType, "com.mojang.serialization.Lifecycle"), "stable", new Class<?>[0]);
                    case "toString" -> "Octo's empty recipe registry";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> method.isDefault()
                            ? java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, arguments) : null;
                });
        Object registries = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[] { provider },
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "lookupOrThrow" -> empty;
                    case "lookup" -> Optional.of(empty);
                    case "listRegistryKeys" -> java.util.stream.Stream.of(recipeKey);
                    case "toString" -> "Octo's empty recipe registries";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> method.isDefault()
                            ? java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, arguments) : null;
                });
        return construct(managerType, new Class<?>[] { provider }, registries);
    }

    /**
     * {@code RecipeType.simple(id)}: a recipe type that is nothing but its
     * name. 26.x only makes them through {@code RecipeType.register}, which
     * puts them in the registry itself; a mod registers its own.
     */
    public static Object recipeTypeSimple(Object id, Class<?> owner) {
        String name = String.valueOf(id);
        return java.lang.reflect.Proxy.newProxyInstance(owner.getClassLoader(), new Class<?>[] { owner },
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "toString" -> name;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> method.isDefault()
                            ? java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, arguments) : null;
                });
    }

    /** {@code holder.id()}, which was the recipe's identifier and is its registry key now. */
    public static Object recipeHolderId(Object holder) {
        Object key = call(holder, "id");
        return key == null ? null : call(key, "identifier");
    }

    /** {@code manager.byKey(id)}, which takes the recipe's registry key now. */
    public static Object recipeManagerByKey(Object manager, Object id) {
        Class<?> resourceKey = game(manager.getClass(), "net.minecraft.resources.ResourceKey");
        Object registry = staticField(game(manager.getClass(), "net.minecraft.core.registries.Registries"), "RECIPE");
        Object key = callStatic(resourceKey, "create", new Class<?>[] { resourceKey, id.getClass() }, registry, id);
        return callWith(manager, "byKey", new Class<?>[] { resourceKey }, key);
    }

    /** {@code manager.getAllRecipesFor(type)}: every recipe of that type. */
    public static Object recipeManagerAllFor(Object manager, Object type) {
        List<Object> out = new ArrayList<>();

        for (Object holder : (Collection<?>) call(manager, "getRecipes")) {
            if (call(call(holder, "value"), "getType") == type) {
                out.add(holder);
            }
        }

        return out;
    }

    /** {@code manager.getRecipesFor(type, input, level)}: those of the type that match. */
    public static Object recipeManagerMatching(Object manager, Object type, Object input, Object level) {
        List<Object> out = new ArrayList<>();
        Class<?> inputType = game(manager.getClass(), "net.minecraft.world.item.crafting.RecipeInput");
        Class<?> levelType = game(manager.getClass(), "net.minecraft.world.level.Level");

        for (Object holder : (List<?>) recipeManagerAllFor(manager, type)) {
            Object recipe = call(holder, "value");

            if (Boolean.TRUE.equals(callWith(recipe, "matches", new Class<?>[] { inputType, levelType }, input,
                    level))) {
                out.add(holder);
            }
        }

        return out;
    }

    private static Object staticField(Class<?> owner, String name) {
        try {
            return owner.getField(name).get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(owner.getName() + " has no " + name, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** A public no-argument method, looked up on the public type that declares it. */
    private static Object call(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            Method found = publicMethod(type, name);

            if (found != null) {
                return invoke(found, target);
            }
        }

        throw new IllegalStateException(target.getClass().getName() + " has no " + name + "()");
    }

    private static Method publicMethod(Class<?> type, String name) {
        for (Class<?> iface : type.getInterfaces()) {
            try {
                return iface.getMethod(name);
            } catch (NoSuchMethodException e) {
                Method inherited = publicMethod(iface, name);

                if (inherited != null) {
                    return inherited;
                }
            }
        }

        try {
            Method method = type.getMethod(name);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException | RuntimeException e) {
            return null;
        }
    }

    private static Object callStatic(Class<?> owner, String name, Class<?>[] parameters, Object... arguments) {
        try {
            return invoke(owner.getMethod(name, parameters), null, arguments);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(owner.getName() + " has no " + name, e);
        }
    }

    private static Object invoke(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();

            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }

            if (cause instanceof Error error) {
                throw error;
            }

            throw new IllegalStateException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
