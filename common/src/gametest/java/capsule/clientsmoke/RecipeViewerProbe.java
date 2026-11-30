package capsule.clientsmoke;

import capsule.CapsuleMod;
import capsule.platform.Services;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What a recipe viewer shows, asked by the client smoke test. Implementations only load when their viewer is installed.
 */
interface RecipeViewerProbe {
    String name();

    /**
     * True once the viewer has loaded the plugins, which some viewers do in the background.
     */
    boolean ready();

    long craftingRecipes(ItemStack output);

    long capsuleInformationPages();

    /**
     * True if the item list of the viewer has this stack, with its components.
     */
    boolean lists(ItemStack stack);

    /**
     * What the viewer had once it first loaded its plugins, for a viewer that reloads them later on its own (JEI
     * restarts when the recipes arrive again), which would hide what a player sees until then. Null if not recorded.
     */
    default FirstLoad firstLoad() {
        return null;
    }

    /**
     * The capsule stacks of the item list, the capsule outputs of the crafting recipes and the number of capsule
     * information pages.
     */
    record FirstLoad(List<ItemStack> listed, List<ItemStack> crafted, long informationPages) {
    }

    /**
     * Called on the title screen, before the world is created.
     */
    default void beforeWorld() {
    }

    void showRecipes(ItemStack output);

    /**
     * Filters the item list of the viewer (showcase only).
     */
    default void search(String text) {
    }

    static List<RecipeViewerProbe> installed() {
        List<RecipeViewerProbe> probes = new ArrayList<>();
        if (Services.PLATFORM.isModLoaded("jei")) probes.add(new JeiSmokePlugin());
        if (Services.PLATFORM.isModLoaded("roughlyenoughitems")) probes.add(new ReiProbe());
        if (Services.PLATFORM.isModLoaded("emi")) probes.add(new EmiProbe());
        return probes;
    }

    static boolean isCapsule(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(CapsuleMod.MODID);
    }
}
