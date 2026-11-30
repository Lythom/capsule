package capsule.items;

import capsule.CapsuleMod;
import capsule.helpers.NBTHelper;
import capsule.items.CapsuleItem.CapsuleState;
import capsule.platform.Services;
import capsule.recipes.BlueprintCapsuleRecipe;
import capsule.recipes.BlueprintChangeRecipe;
import capsule.recipes.PrefabsBlueprintAggregatorRecipe;
import capsule.recipes.RecoveryCapsuleRecipe;
import capsule.recipes.UpgradeCapsuleRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class CapsuleItems {

    public static final int UPGRADE_STEP = 2;

    public static final Supplier<CapsuleItem> CAPSULE = Services.PLATFORM.register(BuiltInRegistries.ITEM, "capsule",
            () -> new CapsuleItem(new Item.Properties().setId(CapsuleMod.itemKey("capsule"))));

    public static ItemStack withState(CapsuleState state) {
        ItemStack capsule = new ItemStack(CapsuleItems.CAPSULE.get(), 1);
        CapsuleItem.setState(capsule, state);
        return capsule;
    }

    public static TreeMap<ItemStack, CraftingRecipe> capsuleList = new TreeMap<>(Comparator.comparingDouble(CapsuleItems::compare));
    public static TreeMap<ItemStack, CraftingRecipe> opCapsuleList = new TreeMap<>(Comparator.comparingDouble(CapsuleItems::compare));
    public static List<Pair<ItemStack, CraftingRecipe>> blueprintCapsules = new ArrayList<>();
    public static List<Pair<ItemStack, CraftingRecipe>> blueprintPrefabs = new ArrayList<>();
    public static Pair<ItemStack, CraftingRecipe> unlabelledCapsule = null;
    public static Pair<ItemStack, CraftingRecipe> deployedCapsule = null;
    public static Pair<ItemStack, RecoveryCapsuleRecipe> recoveryCapsule = null;
    public static Pair<ItemStack, BlueprintChangeRecipe> blueprintChangedCapsule = null;
    public static Pair<ItemStack, UpgradeCapsuleRecipe> upgradedCapsule = null;

    private static double compare(ItemStack capsule) {
        return CapsuleItem.getSize(capsule) + CapsuleItem.getMaterialColor(capsule) * 0.000000000001D;
    }

    /**
     * Ids of the capsule recipes the lists above were made from, set once they are all filled: empty until the client
     * read the recipes.
     */
    public static volatile List<Identifier> clientRecipes = List.of();
    private static final List<Runnable> clientRecipesListeners = new CopyOnWriteArrayList<>();

    /**
     * Runs the listener on the client thread each time the client has read the recipes into the lists above.
     */
    public static void onClientRecipes(Runnable listener) {
        clientRecipesListeners.add(listener);
    }

    /**
     * Reads the recipes the client received. The client smoke test reads them later, as when they arrive after the
     * recipe viewers loaded.
     */
    public static Consumer<Runnable> clientRecipesReader = Runnable::run;

    /**
     * Fills the capsule lists of the creative tab and of the recipe viewers from the crafting recipes: on the client,
     * those the server sent (NeoForge RecipesReceivedEvent, Fabric ClientRecipeSynchronizedEvent).
     */
    public static void registerRecipesClient(Iterable<? extends RecipeHolder<?>> recipes) {
        List<RecipeHolder<?>> received = new ArrayList<>();
        recipes.forEach(received::add);
        clientRecipesReader.accept(() -> readRecipesClient(received));
    }

    /**
     * Builds new lists and replaces the old ones, as a recipe viewer can read them in its own thread meanwhile.
     */
    private static void readRecipesClient(List<RecipeHolder<?>> recipes) {
        List<Identifier> ids = new ArrayList<>();
        List<Pair<ItemStack, CraftingRecipe>> blueprints = new ArrayList<>();
        List<Pair<ItemStack, CraftingRecipe>> prefabs = new ArrayList<>();
        TreeMap<ItemStack, CraftingRecipe> capsules = new TreeMap<>(Comparator.comparingDouble(CapsuleItems::compare));
        TreeMap<ItemStack, CraftingRecipe> opCapsules = new TreeMap<>(Comparator.comparingDouble(CapsuleItems::compare));
        Pair<ItemStack, RecoveryCapsuleRecipe> recovery = null;
        Pair<ItemStack, BlueprintChangeRecipe> blueprintChanged = null;
        Pair<ItemStack, UpgradeCapsuleRecipe> upgraded = null;

        // create reference ItemStacks from json recipes
        // used for creative tab and JEI, disabled recipes should not raise here
        for (RecipeHolder<?> recipeHolder : recipes) {
            var recipe = recipeHolder.value();
            if (recipeHolder.id().identifier().getNamespace().equals("capsule") && hasNoEmptyTagsIngredient(recipe)) {
                ids.add(recipeHolder.id().identifier());
                if (recipe instanceof BlueprintCapsuleRecipe blueprint) {
                    blueprints.add(Pair.of(blueprint.getResultItem(), blueprint));
                } else if (recipe instanceof RecoveryCapsuleRecipe recoveryRecipe) {
                    recovery = Pair.of(recoveryRecipe.getResultItem(), recoveryRecipe);
                } else if (recipe instanceof UpgradeCapsuleRecipe upgrade) {
                    upgraded = Pair.of(upgrade.getResultItem(), upgrade);
                } else if (recipe instanceof BlueprintChangeRecipe blueprintChange) {
                    blueprintChanged = Pair.of(blueprintChange.getResultItem(), blueprintChange);
                } else if (recipe instanceof PrefabsBlueprintAggregatorRecipe agg) {
                    for (PrefabsBlueprintAggregatorRecipe.PrefabsBlueprintCapsuleRecipe aggregatorRecipe : agg.recipes) {
                        prefabs.add(Pair.of(aggregatorRecipe.getResultItem(), aggregatorRecipe.recipe));
                    }
                } else if (recipe instanceof ShapedRecipe shaped) {
                    ItemStack output = shaped.assemble(CraftingInput.EMPTY);
                    if (output.getItem() instanceof CapsuleItem) {
                        if (CapsuleItem.isOverpowered(output)) {
                            opCapsules.put(output, shaped);
                        } else {
                            capsules.put(output, shaped);
                        }
                    }
                }
            }
        }

        blueprintCapsules = blueprints;
        blueprintPrefabs = prefabs;
        capsuleList = capsules;
        opCapsuleList = opCapsules;
        recoveryCapsule = recovery;
        blueprintChangedCapsule = blueprintChanged;
        upgradedCapsule = upgraded;
        unlabelledCapsule = capsules.isEmpty() ? null : Pair.of(getUnlabelledCapsule(capsules.firstKey()), null);
        deployedCapsule = capsules.isEmpty() ? null : Pair.of(getDeployedCapsule(capsules.firstKey()), null);
        clientRecipes = List.copyOf(ids);
        clientRecipesListeners.forEach(Runnable::run);
    }

    /**
     * False when an ingredient of the recipe matches no item, an empty tag for example (a material no mod adds).
     */
    public static boolean hasNoEmptyTagsIngredient(Recipe<?> recipe) {
        List<Ingredient> ingredients;
        if (recipe instanceof ShapedRecipe shaped) {
            ingredients = shaped.getIngredients().stream().flatMap(Optional::stream).toList();
        } else if (recipe instanceof RecoveryCapsuleRecipe recovery) {
            ingredients = recovery.ingredients;
        } else if (recipe instanceof UpgradeCapsuleRecipe upgrade) {
            ingredients = List.of(upgrade.upgradeIngredient);
        } else {
            ingredients = recipe.placementInfo().ingredients();
        }
        return ingredients.stream().noneMatch(Ingredient::isEmpty);
    }

    public static ItemStack getUnlabelledCapsule(ItemStack capsule) {
        ItemStack unlabelledCapsule = capsule.copy();
        CapsuleItem.setState(unlabelledCapsule, CapsuleState.LINKED);
        CapsuleItem.setStructureName(unlabelledCapsule, "config/capsule/rewards/example");
        return unlabelledCapsule;
    }

    public static ItemStack getDeployedCapsule(ItemStack capsule) {
        ItemStack unlabelledCapsule = capsule.copy();
        CapsuleItem.setState(unlabelledCapsule, CapsuleState.DEPLOYED);
        CapsuleItem.setStructureName(unlabelledCapsule, "config/capsule/rewards/example");
        return unlabelledCapsule;
    }

    public static ItemStack getUpgradedCapsule(ItemStack ironCapsule, int upLevel) {
        ItemStack capsuleUp = ironCapsule.copy();
        CapsuleItem.setSize(capsuleUp, CapsuleItem.getSize(ironCapsule) + upLevel * UPGRADE_STEP);
        CapsuleItem.setUpgradeLevel(capsuleUp, upLevel);
        NBTHelper.addTagElement(capsuleUp, "upgraded", IntTag.valueOf(upLevel));
        return capsuleUp;
    }

    public static void init() {
    }
}
