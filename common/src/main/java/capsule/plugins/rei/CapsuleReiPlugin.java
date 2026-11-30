package capsule.plugins.rei;

import capsule.itemGroups.CapsuleCreativeTabs;
import capsule.items.CapsuleItems;
import capsule.plugins.RecipeViewerContent;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.registry.ReloadStage;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.plugin.common.displays.DefaultInformationDisplay;
import me.shedaniel.rei.plugin.common.displays.crafting.DefaultCraftingDisplay;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;

/**
 * Loaded by REI through the rei_client entrypoint on Fabric, and through a subclass annotated for REI on NeoForge.
 * The item comparator is in CapsuleReiCommonPlugin: REI asks the common plugins for it.
 * <p>
 * The capsules of the creative tab, the recipes and the information pages come from the recipes the client reads
 * (CapsuleItems.registerRecipesClient). REI reloads when the vanilla recipe packet arrives: on NeoForge, the client
 * reads the recipes afterwards, from NeoForge's recipe payload, so REI's reload of the first join after starting the
 * game found no capsule (always when REI reloads on the client thread, often in its own thread). REI then reloads its
 * recipes again once the client has read them, and the capsules missing from its item list are added at the end of
 * that reload.
 */
public class CapsuleReiPlugin implements REIClientPlugin {
    private static final Logger LOGGER = LogManager.getLogger(CapsuleReiPlugin.class);

    /**
     * The capsule recipes the displays of the current reload were made from, null before REI registered them.
     */
    private static List<Identifier> registeredRecipes = null;

    static {
        CapsuleItems.onClientRecipes(CapsuleReiPlugin::onClientRecipes);
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        List<Identifier> recipes;
        synchronized (CapsuleReiPlugin.class) {
            // read before the lists: CapsuleItems sets it once they are filled
            recipes = CapsuleItems.clientRecipes;
            registeredRecipes = recipes;
        }
        // not read yet: REI reloads again once they are
        if (recipes.isEmpty() || !RecipeViewerContent.isComplete()) return;
        RecipeViewerContent.craftingRecipes().forEach(recipe -> registry.add(DefaultCraftingDisplay.of(recipe)));
        for (RecipeViewerContent.Information page : RecipeViewerContent.informationPages()) {
            registry.add(DefaultInformationDisplay.createFromEntries(EntryIngredients.ofItemStacks(page.stacks()),
                    page.stacks().getFirst().getHoverName()).line(page.text()));
        }
    }

    @Override
    public void preStage(PluginManager<REIClientPlugin> manager, ReloadStage stage) {
        if (stage != ReloadStage.START) return;
        synchronized (CapsuleReiPlugin.class) {
            registeredRecipes = null;
        }
    }

    /**
     * REI lists the content of the creative tabs at the start of its reload, and the capsules of the tab are missing
     * when the client had not read the recipes yet: REI lists the bare capsule item instead. Adds them where it is.
     */
    @Override
    public void postStage(PluginManager<REIClientPlugin> manager, ReloadStage stage) {
        if (stage != ReloadStage.END) return;
        EntryRegistry registry = EntryRegistry.getInstance();
        List<EntryStack<ItemStack>> missing = CapsuleCreativeTabs.capsules().stream()
                .map(capsule -> EntryStack.of(VanillaEntryTypes.ITEM, capsule))
                .filter(stack -> !registry.alreadyContain(stack))
                .toList();
        if (missing.isEmpty()) return;
        EntryStack<ItemStack> bareCapsule = EntryStack.of(VanillaEntryTypes.ITEM, CapsuleItems.CAPSULE.get().getDefaultInstance());
        if (registry.alreadyContain(bareCapsule)) {
            registry.addEntriesAfter(bareCapsule, missing);
            registry.removeEntry(bareCapsule);
        } else {
            registry.addEntries(missing);
        }
    }

    /**
     * Called on the client thread once the client has read the recipes. When REI registered its recipes before, from
     * other capsule recipes or none, asks REI to register them again: on the client thread right away, or in REI's
     * thread after the reload in progress.
     */
    private static void onClientRecipes() {
        synchronized (CapsuleReiPlugin.class) {
            if (registeredRecipes == null || registeredRecipes.equals(CapsuleItems.clientRecipes)) return;
        }
        LOGGER.info("REI registered its recipes before the client read the capsule recipes, reloading them");
        try {
            // REI has no API to ask for a reload: the one its recipe packet handler calls
            Class.forName("me.shedaniel.rei.RoughlyEnoughItemsCoreClient")
                    .getMethod("reloadPlugins", org.apache.commons.lang3.mutable.MutableLong.class, ReloadStage.class)
                    .invoke(null, null, ReloadStage.END);
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.error("Could not reload REI's recipes, the capsules might be missing from REI until the next reload (F3+T)", e);
        }
    }
}
