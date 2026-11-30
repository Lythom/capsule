package capsule.plugins.jei;

import capsule.CapsuleMod;
import capsule.itemGroups.CapsuleCreativeTabs;
import capsule.items.CapsuleItems;
import capsule.plugins.RecipeViewerContent;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.vanilla.IJeiIngredientInfoRecipe;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nonnull;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The capsules of the creative tab, the recipes and the information pages come from the recipes the client reads
 * (CapsuleItems.registerRecipesClient). JEI starts once the recipes arrive, after Capsule read them, but when it
 * started before (the recipes arrived late, or JEI started on a screen opening), the capsules, their recipes and
 * information pages are added to its runtime once the client has read the recipes.
 */
@JeiPlugin
public class CapsulePlugin implements IModPlugin {
    private static final Logger LOGGER = LogManager.getLogger(CapsulePlugin.class);

    private static IJeiRuntime runtime;
    /**
     * The capsule recipes JEI's content was made from, null while JEI is not running.
     */
    private static List<Identifier> registeredRecipes;
    private static List<ItemStack> listedCapsules = List.of();
    private static List<RecipeHolder<CraftingRecipe>> craftingRecipes = List.of();
    private static List<IJeiIngredientInfoRecipe> informationPages = List.of();

    static {
        CapsuleItems.onClientRecipes(CapsulePlugin::onClientRecipes);
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration subtypeRegistry) {
        subtypeRegistry.registerSubtypeInterpreter(CapsuleItems.CAPSULE.get(), (stack, context) -> RecipeViewerContent.subtype(stack));
    }

    @Override
    public void registerRecipes(@Nonnull IRecipeRegistration registry) {
        // JEI lists the content of the creative tabs while it starts
        registeredRecipes = CapsuleItems.clientRecipes;
        listedCapsules = CapsuleCreativeTabs.capsules();
        craftingRecipes = List.of();
        informationPages = List.of();
        // not read yet: added once they are
        if (registeredRecipes.isEmpty() || !RecipeViewerContent.isComplete()) return;
        craftingRecipes = RecipeViewerContent.craftingRecipes();
        informationPages = informationPages(registry.getIngredientManager());
        registry.addRecipes(RecipeTypes.CRAFTING, craftingRecipes);
        registry.addRecipes(RecipeTypes.INFORMATION, informationPages);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        registeredRecipes = null;
    }

    /**
     * Called on the client thread once the client has read the recipes. When JEI started from other capsule recipes
     * or none, replaces Capsule's content in its runtime.
     */
    private static void onClientRecipes() {
        IJeiRuntime jei = runtime;
        if (jei == null || registeredRecipes == null || registeredRecipes.equals(CapsuleItems.clientRecipes)) return;
        LOGGER.info("JEI started before the client read the capsule recipes, adding the capsules to it");
        IIngredientManager ingredients = jei.getIngredientManager();
        if (!craftingRecipes.isEmpty()) jei.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, craftingRecipes);
        if (!informationPages.isEmpty()) jei.getRecipeManager().hideRecipes(RecipeTypes.INFORMATION, informationPages);

        List<ItemStack> capsules = CapsuleCreativeTabs.capsules();
        Collection<ItemStack> listed = ingredients.getAllIngredients(VanillaTypes.ITEM_STACK);
        List<ItemStack> removed = listedCapsules.stream().filter(old -> !contains(capsules, old)).toList();
        List<ItemStack> added = capsules.stream().filter(capsule -> !contains(listed, capsule)).toList();
        ItemStack bareCapsule = CapsuleItems.CAPSULE.get().getDefaultInstance();
        if (!added.isEmpty() && !contains(capsules, bareCapsule) && contains(listed, bareCapsule)) {
            // JEI lists the items of no creative tab: the capsule item when the tab had no capsule
            removed = Stream.concat(removed.stream(), Stream.of(bareCapsule)).toList();
        }
        if (!removed.isEmpty()) ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, removed);
        if (!added.isEmpty()) ingredients.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, added);
        listedCapsules = capsules;

        registeredRecipes = CapsuleItems.clientRecipes;
        craftingRecipes = List.of();
        informationPages = List.of();
        if (registeredRecipes.isEmpty() || !RecipeViewerContent.isComplete()) return;
        craftingRecipes = RecipeViewerContent.craftingRecipes();
        informationPages = informationPages(ingredients);
        jei.getRecipeManager().addRecipes(RecipeTypes.CRAFTING, craftingRecipes);
        jei.getRecipeManager().addRecipes(RecipeTypes.INFORMATION, informationPages);
    }

    private static List<IJeiIngredientInfoRecipe> informationPages(IIngredientManager ingredients) {
        return RecipeViewerContent.informationPages().stream()
                .<IJeiIngredientInfoRecipe>map(page -> new InformationPage(page.stacks().stream()
                        .map(stack -> ingredients.createTypedIngredient(VanillaTypes.ITEM_STACK, stack))
                        .flatMap(Optional::stream)
                        .<ITypedIngredient<?>>map(ingredient -> ingredient)
                        .toList(), Arrays.stream(page.text().getString().split("\n")).map(FormattedText::of).toList()))
                .toList();
    }

    private static boolean contains(Collection<ItemStack> stacks, ItemStack stack) {
        return stacks.stream().anyMatch(other -> ItemStack.isSameItemSameComponents(other, stack));
    }

    /**
     * An information page like those of IRecipeRegistration.addIngredientInfo, which can be added to the runtime.
     */
    private record InformationPage(List<ITypedIngredient<?>> getIngredients,
                                   List<FormattedText> getDescription) implements IJeiIngredientInfoRecipe {
    }

    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath(CapsuleMod.MODID, "main");
    }
}
