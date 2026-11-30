package capsule.helpers;

import capsule.Config;
import capsule.StructureSaver;
import capsule.StructureSaver.ItemStackKey;
import capsule.platform.Services;
import capsule.structure.CapsuleTemplate;
import capsule.structure.CapsuleTemplateManager;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.apache.commons.lang3.tuple.Triple;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.util.TriConsumer;

import javax.annotation.Nullable;
import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

public class Blueprint {
    protected static final Logger LOGGER = LogManager.getLogger(Blueprint.class);

    /**
     * Items needed to place the block, null if they cannot be determined.
     */
    @Nullable
    public static List<ItemStack> getBlockItemCosts(StructureTemplate.StructureBlockInfo blockInfo, @Nullable LevelReader level) {
        BlockState state = blockInfo.state();
        Block block = state.getBlock();
        if (block instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
            return List.of(new ItemStack(Items.FLOWER_POT), new ItemStack(pot.getPotted()));
        }
        if (block instanceof CandleCakeBlock) {
            Block candle = candleOf(state);
            return candle == null ? List.of(new ItemStack(Items.CAKE)) : List.of(new ItemStack(Items.CAKE), new ItemStack(candle));
        }
        Item bucket = FULL_CAULDRON_BUCKETS.get(block);
        if (bucket != null && block instanceof AbstractCauldronBlock cauldron) {
            // only a full cauldron is filled with a bucket: bottles and weather fill the others
            return cauldron.isFull(state) ? List.of(new ItemStack(Items.CAULDRON), new ItemStack(bucket)) : List.of(new ItemStack(Items.CAULDRON));
        }
        ItemStack cost = getBlockItemCost(blockInfo, level);
        if (cost != null && state.hasProperty(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) && state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > 0) {
            return List.of(cost, new ItemStack(Items.GLOWSTONE, state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES)));
        }
        return cost == null ? null : List.of(cost);
    }

    /**
     * The buckets that fill the vanilla cauldrons.
     */
    private static final Map<Block, Item> FULL_CAULDRON_BUCKETS = Map.of(
            Blocks.WATER_CAULDRON, Items.WATER_BUCKET,
            Blocks.LAVA_CAULDRON, Items.LAVA_BUCKET,
            Blocks.POWDER_SNOW_CAULDRON, Items.POWDER_SNOW_BUCKET
    );

    /**
     * Properties holding how many items were placed in the block: candles, sea pickles, turtle eggs, flower and leaf
     * litter segments, snow layers.
     */
    private static final List<IntegerProperty> ITEM_COUNT_PROPERTIES = List.of(
            BlockStateProperties.CANDLES,
            BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS,
            BlockStateProperties.FLOWER_AMOUNT,
            BlockStateProperties.SEGMENT_AMOUNT,
            BlockStateProperties.LAYERS
    );

    @Nullable
    private static Block candleOf(BlockState candleCake) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof CandleBlock candle && CandleCakeBlock.byCandle(candle).is(candleCake.getBlock())) {
                return candle;
            }
        }
        return null;
    }

    /**
     * How many items the block holds: a double slab is two slabs, four candles are four candles, a glow lichen on three
     * faces is three glow lichens...
     */
    private static int itemCount(BlockState state) {
        Block block = state.getBlock();
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            return 2;
        }
        if (block instanceof MultifaceBlock) {
            return Math.max(1, MultifaceBlock.availableFaces(state).size());
        }
        if (block instanceof VineBlock) {
            return Math.max(1, (int) VineBlock.PROPERTY_BY_DIRECTION.values().stream().filter(state::getValue).count());
        }
        for (IntegerProperty property : ITEM_COUNT_PROPERTIES) {
            if (state.hasProperty(property)) {
                return Math.max(1, state.getValue(property));
            }
        }
        return 1;
    }

    public static ItemStack getBlockItemCost(StructureTemplate.StructureBlockInfo blockInfo, @Nullable LevelReader level) {
        final BlockState state = blockInfo.state();
        Block block = state.getBlock();
        CompoundTag blockNBT = blockInfo.nbt();
        try {
            // the blocks of two blocks (doors, tall plants, beds and straw beds) are paid once, by the lower half or the head
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
                return ItemStack.EMPTY;

            } else if (state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) {
                return ItemStack.EMPTY;

            } else if (block instanceof FarmlandBlock || block == Blocks.DIRT_PATH) {
                return new ItemStack(Blocks.DIRT); // made from dirt, their items are not obtainable in survival

            } else if (block instanceof LiquidBlock fblock) {
                if (isLiquidSource(state, fblock)) {
                    ItemStack item = new ItemStack(state.getFluidState().getType().getBucket());
                    return item.isEmpty() ? null : item; // return null to indicate error
                }
                return ItemStack.EMPTY; //flowing liquid is free

            } else if (block instanceof PistonHeadBlock
                    || block instanceof MovingPistonBlock) {
                return ItemStack.EMPTY; // Piston extension is free

            } else if (level != null && !state.isAir() && block.asItem() == Items.AIR) {
                // blocks without item (attached stems, plant bodies...) cost what they are picked as
                ItemStack picked = state.getCloneItemStack(level, BlockPos.ZERO, false);
                return picked.isEmpty() ? picked : picked.copyWithCount(itemCount(state));
            }
            ItemStack item = new ItemStack(block.asItem(), itemCount(state));
            if (blockNBT != null) {
                CompoundTag itemNBT = new CompoundTag();
                JsonObject allowedNBT = Config.getBlueprintAllowedNBT(block);
                for (String key : blockNBT.keySet()) {
                    if (allowedNBT.has(key) && !allowedNBT.get(key).isJsonNull()) {
                        String targetKey = allowedNBT.get(key).getAsString();
                        itemNBT.put(targetKey, blockNBT.get(key));
                    }
                }
                if (itemNBT.size() > 0) {
                    NBTHelper.setTag(item, itemNBT);
                }
            }
            return item;
        } catch (Exception e) {
            // some items require world to have getItem work, here it produces NullPointerException. fallback to default break state of block.
            return new ItemStack(Item.byBlock(block), 1);
        }
    }

    public static boolean isLiquidSource(BlockState state, LiquidBlock block) {
        return state.getFluidState().isSource();
    }

    @Nullable
    public static Map<ItemStackKey, Integer> getMaterialList(ItemStack blueprint, ServerLevel
            worldserver, Player player) {
        CapsuleTemplate blueprintTemplate = StructureSaver.getTemplate(blueprint, worldserver).getRight();
        if (blueprintTemplate == null) return null;

        return getMaterialList(blueprintTemplate, worldserver, player);
    }

    public static Map<ItemStackKey, Integer> getMaterialList(CapsuleTemplate blueprintTemplate, @Nullable LevelReader level, @Nullable Player player) {
        Map<ItemStackKey, Integer> list = new HashMap<>();
        for (StructureTemplate.StructureBlockInfo block : blueprintTemplate.getPalette()) {// Note: tile entities not supported so nbt data is not used here
            List<ItemStack> itemStacks = getBlockItemCosts(block, level);
            if (itemStacks == null) {
                if (player != null) player.sendSystemMessage(Component.translatable("capsule.error.technicalError"));
                if (player != null)
                    LOGGER.error("Unknown item during blueprint undo for " + block.state().getBlock().toString());
                return null;
            }
            for (ItemStack itemStack : itemStacks) {
                if (!itemStack.isEmpty()) {
                    list.merge(new ItemStackKey(itemStack), itemStack.getCount(), Integer::sum);
                }
            }
        }
        // Note: entities not supported so no entities check
        return list;
    }

    public static TreeMap<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> sortTemplatesByIngredients(List<String> prefabsTemplatesList, CapsuleTemplateManager tempManager) {
        TreeMap<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> templatesByIngrendients = new TreeMap<>(Triple::compareTo);
        for (String templateName : prefabsTemplatesList) {
            try {
                CapsuleTemplate template = tempManager.getTemplate(Identifier.parse(templateName));
                if (template != null) {
                    Map<ItemStackKey, Integer> fullList = getMaterialList(template, null, null);
                    if (fullList != null) {
                        ItemStackKey[] list = fullList.entrySet().stream()
                                .sorted(Collections.reverseOrder(Map.Entry.comparingByValue()))
                                .limit(5)
                                .map(Map.Entry::getKey)
                                .toArray(ItemStackKey[]::new);
                        Triple<ItemStackKey, ItemStackKey, ItemStackKey> key = Triple.of(list[0], list.length > 1 ? list[1] : null, list.length > 2 ? list[2] : null);
                        if (templatesByIngrendients.containsKey(key)) {
                            key = Triple.of(list[0], list.length > 2 ? list[2] : null, list.length > 1 ? list[1] : null);
                        }
                        if (templatesByIngrendients.containsKey(key)) {
                            key = Triple.of(list.length > 1 ? list[1] : null, list[0], list.length > 2 ? list[2] : null);
                        }
                        if (templatesByIngrendients.containsKey(key)) {
                            key = Triple.of(list.length > 2 ? list[2] : null, list[0], list.length > 1 ? list[1] : null);
                        }
                        if (templatesByIngrendients.containsKey(key)) {
                            key = Triple.of(list.length > 1 ? list[1] : null, list.length > 2 ? list[2] : null, list[0]);
                        }
                        if (templatesByIngrendients.containsKey(key)) {
                            key = Triple.of(list.length > 2 ? list[2] : null, list.length > 1 ? list[1] : null, list[0]);
                        }
                        templatesByIngrendients.put(key, templateName);

                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return templatesByIngrendients;
    }

    public static Map<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> reduceIngredientCount(TreeMap<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> templatesByIngrendients) {
        Map<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> reduced = new HashMap<>();
        templatesByIngrendients.forEach((ingredients, value) -> {
            Triple<ItemStackKey, ItemStackKey, ItemStackKey> withOneIngredient = Triple.of(ingredients.getLeft(), null, null);
            if (!reduced.containsKey(withOneIngredient)) {
                reduced.put(withOneIngredient, value);
            } else if (ingredients.getMiddle() != null) {
                Triple<ItemStackKey, ItemStackKey, ItemStackKey> withTwoIngredient = Triple.of(ingredients.getLeft(), ingredients.getMiddle(), null);
                if (!reduced.containsKey(withTwoIngredient)) {
                    reduced.put(withTwoIngredient, value);
                } else if (ingredients.getRight() != null) {
                    if (!reduced.containsKey(ingredients)) {
                        reduced.put(ingredients, value);
                    } else {
                        LOGGER.warn("Could not create prefab recipe with 2 ingredients or less.");
                    }
                } else {
                    LOGGER.warn("Could not create prefab recipe with 2 ingredients or less.");
                }
            } else {
                LOGGER.warn("Could not create prefab recipe with 1 ingredient.");
            }
        });
        return reduced;
    }

    public static final String PREFAB_RECIPE_FILE = "prefab_blueprint_recipe.json";

    /**
     * Reads config/capsule/prefab_blueprint_recipe.json and gives parseTemplate, for each prefab, a copy of it whose
     * result is the prefab blueprint. parseTemplate may throw a JsonParseException when the copy is not a valid
     * recipe.
     * A file that cannot be used is reported in one log error, and there is then no prefab recipe: the file is not
     * converted from older formats (it is recreated, in the current format, once deleted).
     *
     * @return false when the file cannot be used: what parseTemplate received must then be dropped
     */
    public static boolean createDynamicPrefabRecipes(ResourceManager resourceManager, List<String> prefabsTemplatesList, TriConsumer<Identifier, JsonObject, Triple<ItemStackKey, ItemStackKey, ItemStackKey>> parseTemplate) {
        File file = new File(Config.getCapsuleConfigDir().toString(), PREFAB_RECIPE_FILE);
        if (!file.exists()) {
            Files.restoreDefaultConfig(file, "initialconfig/root/" + PREFAB_RECIPE_FILE, resourceManager);
        }
        JsonObject referenceRecipe;
        try {
            referenceRecipe = Files.readJSON(file);
        } catch (JsonParseException e) {
            reportInvalidPrefabRecipe(file, "it is not valid json: " + e.getMessage());
            return false;
        }
        if (referenceRecipe == null) {
            reportInvalidPrefabRecipe(file, "it cannot be read");
            return false;
        }
        String formatProblem = prefabRecipeFormatProblem(referenceRecipe);
        if (formatProblem != null) {
            reportInvalidPrefabRecipe(file, formatProblem);
            return false;
        }

        // get the minimum amount of ingredient without conflicts for each recipe
        CapsuleTemplateManager tempManager = new CapsuleTemplateManager(resourceManager, new File("."), DataFixers.getDataFixer());
        List<String> enabledPrefabsTemplatesList = getModEnabledTemplates(prefabsTemplatesList);
        TreeMap<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> templatesByIngrendients = sortTemplatesByIngredients(enabledPrefabsTemplatesList, tempManager);
        Map<Triple<ItemStackKey, ItemStackKey, ItemStackKey>, String> reduced = reduceIngredientCount(templatesByIngrendients);

        try {
            reduced.forEach((ingredients, templateName) -> {
                CapsuleTemplate template = tempManager.getTemplate(Identifier.parse(templateName));
                JsonObject jsonRecipe = Files.copy(referenceRecipe);
                if (ingredients.getLeft() == null && ingredients.getMiddle() == null && ingredients.getRight() == null) {
                    LOGGER.error("template " + templateName + " cannot be turned into recipe because capsule failed to turn any block of the structure into ingredient. Please ensure all the modded blocks you are using in the template have their corresponding mod loaded in a version compatible with the template you are using.");
                } else if (jsonRecipe != null && template != null) {
                    JsonObject customData = jsonRecipe.getAsJsonObject("result").getAsJsonObject("components").getAsJsonObject("minecraft:custom_data");
                    customData.addProperty("structureName", templateName);
                    customData.addProperty("label", Capsule.labelFromPath(templateName));
                    int size = Math.max(template.getSize().getX(), Math.max(template.getSize().getY(), template.getSize().getZ()));
                    customData.addProperty("size", size);
                    parseTemplate.accept(Identifier.parse(templateName), jsonRecipe, ingredients);
                    warnBlocksMissingFromBlueprints(templateName, template);
                }
            });
        } catch (JsonParseException e) {
            reportInvalidPrefabRecipe(file, "it is not a valid shaped recipe: " + e.getMessage());
            return false;
        }
        return true;
    }

    /**
     * What makes the prefab recipe template unusable before it is parsed as a recipe, or null.
     */
    @Nullable
    private static String prefabRecipeFormatProblem(JsonObject recipe) {
        if (!recipe.has("result") || !recipe.get("result").isJsonObject()) {
            return "it has no \"result\" object";
        }
        JsonObject result = recipe.getAsJsonObject("result");
        if (result.has("nbt") || result.has("item")) {
            return "its \"result\" is in the format of Capsule 1.20 and older (\"item\" and \"nbt\" instead of \"id\" and \"components\")";
        }
        if (!result.has("components") || !result.get("components").isJsonObject()
                || !result.getAsJsonObject("components").has("minecraft:custom_data")
                || !result.getAsJsonObject("components").get("minecraft:custom_data").isJsonObject()) {
            return "its \"result\" has no \"components\" object with a \"minecraft:custom_data\" object";
        }
        return null;
    }

    private static void reportInvalidPrefabRecipe(File file, String problem) {
        LOGGER.error("The prefab blueprint recipes are disabled: " + file.getPath() + " cannot be used, " + problem
                + ". Delete this file to restore the default one, in the format of this Capsule version, at the next server start.");
    }

    /**
     * Logs the blocks that the blueprints of a prefab will lack (see CapsuleTemplate.filterFromWhitelist), so that the
     * modpack maker can whitelist them before a player crafts one.
     */
    public static void warnBlocksMissingFromBlueprints(String templateName, CapsuleTemplate template) {
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, Set<String>> nbtKeys = new HashMap<>();
        for (StructureTemplate.StructureBlockInfo block : template.getPalette()) {
            if (CapsuleTemplate.isKeptInBlueprint(block)) continue;
            String id = BuiltInRegistries.BLOCK.getKey(block.state().getBlock()).toString();
            counts.merge(id, 1, Integer::sum);
            Set<String> keys = nbtKeys.computeIfAbsent(id, k -> new TreeSet<>());
            keys.addAll(block.nbt().keySet());
            keys.remove("id"); // the block entity type, given by the block
        }
        if (counts.isEmpty()) return;

        StringBuilder blocks = new StringBuilder();
        counts.forEach((id, count) -> {
            blocks.append("\n* ").append(id);
            if (count > 1) blocks.append(" (").append(count).append(" blocks)");
            Set<String> keys = nbtKeys.get(id);
            blocks.append(", NBT keys: ").append(keys.isEmpty() ? "none" : String.join(", ", keys));
        });
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        LOGGER.warn("Prefab " + templateName + ": its blueprints will lack " + total + (total == 1 ? " block" : " blocks")
                + " with block entity data not listed in config/capsule/blueprint_whitelist.json:" + blocks
                + "\nTo keep a block, add it to blueprint_whitelist.json with the NBT keys its block entity needs to load in \"keepNBT\","
                + " e.g. {\"block\": \"" + counts.keySet().iterator().next() + "\", \"keepNBT\": {\"<key>\": null}}:"
                + " a block listed without keepNBT is deployed with empty block entity data, which crashes some mods."
                + " Never keep the keys holding items, fluids or energy, blueprints would duplicate them."
                + " /capsule reloadWhitelist reloads the file.");
    }

    public static List<String> getModEnabledTemplates(List<String> prefabsTemplatesList) {
        return prefabsTemplatesList.stream().filter(templatePath -> {
            String[] path = templatePath.replaceAll(Config.prefabsTemplatesPath + "/", "").split("/");
            return path.length == 1 || Services.PLATFORM.isModLoaded(path[0]);
        }).collect(Collectors.toList());
    }
}
