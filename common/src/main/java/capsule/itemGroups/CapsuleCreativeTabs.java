package capsule.itemGroups;

import capsule.blocks.CapsuleBlocks;
import capsule.items.CapsuleItem;
import capsule.items.CapsuleItems;
import capsule.platform.Services;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static capsule.items.CapsuleItem.CapsuleState.LINKED;

public class CapsuleCreativeTabs {
    public static final Supplier<CreativeModeTab> CAPSULE_TAB = Services.PLATFORM.register(BuiltInRegistries.CREATIVE_MODE_TAB, "tab", () -> Services.PLATFORM.creativeTabBuilder()
            .icon(() -> {
                ItemStack stack = new ItemStack(CapsuleItems.CAPSULE.get(), 1);
                CapsuleItem.setState(stack, LINKED);
                return stack;
            })
            .title(Component.translatable("itemGroup.capsule"))
            .displayItems((parameters, output) -> {
                output.acceptAll(capsules());
                output.accept(CapsuleBlocks.CAPSULE_MARKER_ITEM.get());
            }).build());

    /**
     * The capsules of the tab, made from the recipes synced to the client: none until the client has read them.
     */
    public static List<ItemStack> capsules() {
        List<ItemStack> capsules = new ArrayList<>(CapsuleItems.capsuleList.keySet());
        capsules.addAll(CapsuleItems.opCapsuleList.keySet());
        if (CapsuleItems.unlabelledCapsule != null) capsules.add(CapsuleItems.unlabelledCapsule.getKey());
        if (CapsuleItems.deployedCapsule != null) capsules.add(CapsuleItems.deployedCapsule.getKey());
        if (CapsuleItems.recoveryCapsule != null) capsules.add(CapsuleItems.recoveryCapsule.getKey());
        if (CapsuleItems.blueprintChangedCapsule != null) capsules.add(CapsuleItems.blueprintChangedCapsule.getKey());
        for (Pair<ItemStack, CraftingRecipe> blueprintCapsule : CapsuleItems.blueprintCapsules) {
            capsules.add(blueprintCapsule.getKey());
        }
        for (Pair<ItemStack, CraftingRecipe> blueprintCapsule : CapsuleItems.blueprintPrefabs) {
            capsules.add(blueprintCapsule.getKey());
        }
        return capsules;
    }

    public static void init() {
    }
}
