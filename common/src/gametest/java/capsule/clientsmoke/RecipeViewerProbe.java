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
     * How many times the viewer has loaded its plugins, when it tells: 0 otherwise.
     */
    default int loads() {
        return 0;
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
        // EmiProbe is left out of the build until EMI has a 26.x build (common/build.gradle)
        return probes;
    }

    static boolean isCapsule(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(CapsuleMod.MODID);
    }
}
