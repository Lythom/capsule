package capsule.clientsmoke;

import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.plugin.common.BuiltinPlugin;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Predicate;

class ReiProbe implements RecipeViewerProbe {

    @Override
    public String name() {
        return "REI";
    }

    @Override
    public boolean ready() {
        return !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 0;
    }

    @Override
    public long craftingRecipes(ItemStack output) {
        EntryStack<ItemStack> target = EntryStack.of(VanillaEntryTypes.ITEM, output);
        return DisplayRegistry.getInstance().get(BuiltinPlugin.CRAFTING).stream()
                .filter(display -> anyEntry(display.getOutputEntries(), entry -> EntryStacks.equalsExact(entry, target)))
                .count();
    }

    @Override
    public long capsuleInformationPages() {
        return DisplayRegistry.getInstance().get(BuiltinPlugin.INFO).stream()
                .filter(page -> anyEntry(page.getInputEntries(), entry -> entry.getValue() instanceof ItemStack stack && RecipeViewerProbe.isCapsule(stack)))
                .count();
    }

    @Override
    public boolean lists(ItemStack stack) {
        return EntryRegistry.getInstance().getEntryStacks()
                .anyMatch(entry -> entry.getValue() instanceof ItemStack listed && ItemStack.isSameItemSameComponents(listed, stack));
    }

    /**
     * Makes REI reload its plugins on the client thread, as with "Register recipes in another thread" off: REI then
     * always reloads before the client reads the recipes on NeoForge (the capsules of the creative tab, the capsule
     * recipes and information pages come from them), as on the first join after starting the game. In another thread,
     * the reload often ends later, which hides the order.
     */
    @Override
    public void beforeWorld() {
        try {
            Object miscellaneous = field(field(ConfigObject.getInstance(), "advanced"), "miscellaneous");
            miscellaneous.getClass().getField("registerRecipesInAnotherThread").setBoolean(miscellaneous, false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("REI's config has no registerRecipesInAnotherThread", e);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    @Override
    public void showRecipes(ItemStack output) {
        ViewSearchBuilder.builder().addRecipesFor(EntryStack.of(VanillaEntryTypes.ITEM, output)).open();
    }

    @Override
    public void search(String text) {
        if (REIRuntime.getInstance().getSearchTextField() != null) REIRuntime.getInstance().getSearchTextField().setText(text);
    }

    private static boolean anyEntry(List<EntryIngredient> ingredients, Predicate<EntryStack<?>> predicate) {
        return ingredients.stream().flatMap(List::stream).anyMatch(predicate);
    }
}
