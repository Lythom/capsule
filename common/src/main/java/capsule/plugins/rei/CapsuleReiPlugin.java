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
import net.minecraft.client.Minecraft;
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
 * (CapsuleItems.registerRecipesClient). REI reloads when the vanilla recipe packet arrives, and the client can read the
 * recipes afterwards: on NeoForge they come in NeoForge's recipe payload, which follows. The capsules REI did not get
 * then are added once the client has read the recipes: at the end of REI's reload when it is still running, else
 * right away.
 */
public class CapsuleReiPlugin implements REIClientPlugin {
    private static final Logger LOGGER = LogManager.getLogger(CapsuleReiPlugin.class);

    /**
     * The capsule recipes REI's content was made from, null from the start of a reload until it registers the
     * displays. Guarded by the class lock, like inEndStage: REI can reload in its own thread.
     */
    private static List<Identifier> registeredRecipes = null;
    private static boolean inEndStage = false;

    static {
        CapsuleItems.onClientRecipes(CapsuleReiPlugin::onClientRecipes);
    }

    @Override
    public void preStage(PluginManager<REIClientPlugin> manager, ReloadStage stage) {
        if (stage != ReloadStage.START) return;
        synchronized (CapsuleReiPlugin.class) {
            registeredRecipes = null;
            inEndStage = false;
        }
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        List<Identifier> recipes;
        synchronized (CapsuleReiPlugin.class) {
            // read before the lists: CapsuleItems sets it once they are filled
            recipes = CapsuleItems.clientRecipes;
            registeredRecipes = recipes;
            inEndStage = true;
        }
        if (!recipes.isEmpty()) addDisplays(registry);
    }

    /**
     * REI lists the content of the creative tabs at the start of its reload: the capsules of the tab are missing
     * when the client had not read the recipes yet, and REI lists the bare capsule item instead.
     */
    @Override
    public void postStage(PluginManager<REIClientPlugin> manager, ReloadStage stage) {
        if (stage != ReloadStage.END) return;
        List<Identifier> registered;
        synchronized (CapsuleReiPlugin.class) {
            inEndStage = false;
            registered = registeredRecipes;
            if (registered == null || CapsuleItems.clientRecipes.isEmpty() || registered.equals(CapsuleItems.clientRecipes)) {
                registered = null;
            } else {
                registeredRecipes = CapsuleItems.clientRecipes;
            }
        }
        if (registered != null) {
            // the client read the recipes during this reload, after the displays were registered
            catchUp(registered);
        }
        addMissingEntries();
    }

    /**
     * Called on the client thread once the client has read the recipes.
     */
    private static void onClientRecipes() {
        List<Identifier> registered;
        synchronized (CapsuleReiPlugin.class) {
            registered = registeredRecipes;
            // REI did not reload yet, will register them in its reload in progress, or already has them
            if (inEndStage || registered == null || registered.equals(CapsuleItems.clientRecipes)) return;
            registeredRecipes = CapsuleItems.clientRecipes;
        }
        catchUp(registered);
        addMissingEntries();
    }

    /**
     * Adds the displays REI is missing: it registered them from no capsule recipe. If it registered them from other
     * capsule recipes, from another server, asks REI to register them again instead (REI has no API to remove them).
     */
    private static void catchUp(List<Identifier> registered) {
        if (registered.isEmpty()) {
            LOGGER.info("REI loaded before the client read the capsule recipes, adding the capsules to it");
            addDisplays(DisplayRegistry.getInstance());
        } else {
            LOGGER.info("REI loaded with other capsule recipes, reloading its recipes");
            Minecraft.getInstance().execute(CapsuleReiPlugin::reloadDisplays);
        }
    }

    private static void addDisplays(DisplayRegistry registry) {
        if (!RecipeViewerContent.isComplete()) return;
        RecipeViewerContent.craftingRecipes().forEach(recipe -> registry.add(DefaultCraftingDisplay.of(recipe)));
        for (RecipeViewerContent.Information page : RecipeViewerContent.informationPages()) {
            registry.add(DefaultInformationDisplay.createFromEntries(EntryIngredients.ofItemStacks(page.stacks()),
                    page.stacks().getFirst().getHoverName()).line(page.text()));
        }
    }

    /**
     * Adds the capsules of the tab missing from REI's item list where the bare capsule item is, which REI lists when
     * the tab had no capsule.
     */
    private static void addMissingEntries() {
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

    private static void reloadDisplays() {
        try {
            // REI has no API to ask for a reload: the one its recipe packet handler calls
            Class.forName("me.shedaniel.rei.RoughlyEnoughItemsCoreClient")
                    .getMethod("reloadPlugins", org.apache.commons.lang3.mutable.MutableLong.class, ReloadStage.class)
                    .invoke(null, null, ReloadStage.END);
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.error("Could not reload REI's recipes, the capsules might be missing from REI until its next reload", e);
        }
    }
}
