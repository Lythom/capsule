package capsule.plugins.rei;

import capsule.itemGroups.CapsuleCreativeTabs;
import capsule.items.CapsuleItems;
import capsule.plugins.RecipeViewerContent;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.registry.ReloadStage;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.plugin.common.displays.DefaultInformationDisplay;
import me.shedaniel.rei.plugin.common.displays.crafting.DefaultCraftingDisplay;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Loaded by REI through the rei_client entrypoint on Fabric, and through a subclass annotated for REI on NeoForge.
 */
public class CapsuleReiPlugin implements REIClientPlugin {

    @Override
    public void registerItemComparators(ItemComparatorRegistry registry) {
        registry.register((context, stack) -> RecipeViewerContent.subtype(stack).hashCode(), CapsuleItems.CAPSULE.get());
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        if (!RecipeViewerContent.isComplete()) return;
        RecipeViewerContent.craftingRecipes().forEach(recipe -> registry.add(DefaultCraftingDisplay.of(recipe)));
        for (RecipeViewerContent.Information page : RecipeViewerContent.informationPages()) {
            registry.add(DefaultInformationDisplay.createFromEntries(EntryIngredients.ofItemStacks(page.stacks()),
                    page.stacks().getFirst().getHoverName()).line(page.text()));
        }
    }

    /**
     * REI lists the content of the creative tabs when it starts reloading, as the recipes arrive and before the client
     * reads them: the capsules of the tab, made from the recipes, are missing on the first join (always when REI reloads
     * on the client thread), and REI lists the bare capsule item instead. Adds them at the end of the reload, which
     * comes after the client read the recipes.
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
        registry.addEntriesAfter(bareCapsule, missing);
        registry.removeEntry(bareCapsule);
    }
}
