package capsule.clientsmoke;

import capsule.gametest.NeoForgeGameTests;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

/**
 * Runs the client smoke test when -Dcapsule.clientsmoke=true.
 */
@Mod(value = NeoForgeGameTests.MODID, dist = Dist.CLIENT)
public class NeoForgeClientSmoke {
    private static boolean jeiStarted;

    public NeoForgeClientSmoke() {
        if (!ClientSmokeTest.ENABLED) return;
        ClientSmokeTest.init();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientSmokeTest.onClientTick());
        if (ModList.get().isLoaded("jei")) NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, NeoForgeClientSmoke::startJeiFirst);
    }

    /**
     * JEI before 19.36 starts in a listener of RecipesUpdatedEvent with the normal priority, which FML registers in
     * parallel with Capsule's, so in a modpack it can run before Capsule reads the recipes; JEI 19.36 and later starts
     * last. Forces that order on the first join, before the listeners with the normal priority: hands JEI the recipes,
     * as it reads them from the event, and starts it the way it does when a container screen opens before it started.
     * JEI restarts on its own at the end of the event, so the smoke test checks what JEI had when it first loaded.
     */
    private static void startJeiFirst(RecipesUpdatedEvent event) {
        if (jeiStarted) return;
        jeiStarted = true;
        try {
            Class.forName("mezz.jei.common.Internal").getMethod("setClientSyncedRecipes", List.class)
                    .invoke(null, List.copyOf(event.getRecipeManager().getRecipes()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("JEI has no Internal.setClientSyncedRecipes", e);
        }
        Minecraft minecraft = Minecraft.getInstance();
        Inventory inventory = minecraft.player.getInventory();
        new CraftingScreen(new CraftingMenu(0, inventory), inventory, Component.empty())
                .init(minecraft, minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
    }
}
