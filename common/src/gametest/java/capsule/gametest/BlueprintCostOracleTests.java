package capsule.gametest;

import capsule.helpers.Blueprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.ConcretePowderBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SpongeBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static capsule.gametest.CapsuleTestUtils.assertTrue;

/**
 * Checks Blueprint.getBlockItemCosts against the game: every block item of the registry is placed the way a player
 * places it, again and again while it adds to the same block (candles, snow layers, glow lichen faces...), and used on
 * the blocks that take an item (a candle on a cake), then the blocks that appeared must cost exactly the items used. It
 * covers the blocks of future Minecraft versions without a list of blocks to maintain. The blocks of the loaded mods are
 * checked too, but only logged: a mod item can behave differently in the hand of a test player.
 */
public class BlueprintCostOracleTests {
    private static final Logger LOGGER = LogManager.getLogger(BlueprintCostOracleTests.class);
    private static final Pattern ID = Pattern.compile("([a-z0-9_.-]+):[a-z0-9_/.-]+");

    /**
     * Where the blocks are placed, in the empty17 structure; the region around it is cleared between two placements.
     */
    private static final BlockPos TARGET = new BlockPos(8, 4, 8);
    private static final int RADIUS = 2;
    private static final int BELOW = 2;
    private static final int ABOVE = 3;

    /**
     * The blocks that hold up the placed one, by offset from the target, and the first clicks to try, in order.
     */
    private record Scenario(String name, Map<BlockPos, BlockState> supports, List<Click> clicks, boolean enclosed) {
        boolean wet() {
            return supports.containsValue(Blocks.WATER.defaultBlockState());
        }
    }

    /**
     * Blocks that turn into another block in water (concrete, wet sponge): their blueprint asks for that block.
     */
    private static final Predicate<Block> REACTS_WITH_WATER = block -> block instanceof ConcretePowderBlock || block instanceof SpongeBlock;

    /**
     * Items of blocks that survival players make from another block with a tool, and that blueprints ask for instead.
     */
    private static final Map<Item, Item> MADE_FROM = Map.of(
            Items.FARMLAND, Items.DIRT,
            Items.DIRT_PATH, Items.DIRT
    );

    /**
     * A click on the face of the block at an offset from the target.
     */
    private record Click(BlockPos offset, Direction face) {
    }

    private static final Click ON_FLOOR = new Click(BlockPos.ZERO.below(), Direction.UP);

    private static List<Scenario> scenarios() {
        List<Scenario> scenarios = new ArrayList<>();
        for (Block floor : List.of(Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.FARMLAND, Blocks.SOUL_SAND, Blocks.END_STONE,
                Blocks.CLAY, Blocks.MYCELIUM, Blocks.STONE)) {
            scenarios.add(new Scenario("on " + BuiltInRegistries.BLOCK.getKey(floor).getPath(),
                    Map.of(BlockPos.ZERO.below(), floor.defaultBlockState()), List.of(ON_FLOOR), false));
        }
        BlockState water = Blocks.WATER.defaultBlockState();
        // sea grass, kelp, coral, sea pickles: under water
        scenarios.add(new Scenario("under water", Map.of(BlockPos.ZERO.below(), Blocks.SAND.defaultBlockState(),
                BlockPos.ZERO, water, BlockPos.ZERO.above(), water, BlockPos.ZERO.above(2), water), List.of(ON_FLOOR), false));
        // lily pads and frogspawn, placed on the water below like PlaceOnWaterBlockItem does
        scenarios.add(new Scenario("on water", Map.of(BlockPos.ZERO.below(2), Blocks.STONE.defaultBlockState(), BlockPos.ZERO.below(), water),
                List.of(new Click(BlockPos.ZERO, Direction.UP)), false));
        // sugar cane
        scenarios.add(new Scenario("on grass next to water", Map.of(BlockPos.ZERO.below(), Blocks.GRASS_BLOCK.defaultBlockState(),
                BlockPos.ZERO.below().east(), water), List.of(ON_FLOOR), false));
        // hanging blocks
        scenarios.add(new Scenario("under stone", Map.of(BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState()),
                List.of(new Click(BlockPos.ZERO.above(), Direction.DOWN)), false));
        // cocoa and wall blocks
        scenarios.add(new Scenario("on a jungle log side", Map.of(BlockPos.ZERO.east(), Blocks.JUNGLE_LOG.defaultBlockState()),
                List.of(new Click(BlockPos.ZERO.east(), Direction.WEST)), false));
        // multiface blocks and vines, which take a face per item
        Map<BlockPos, BlockState> cell = new HashMap<>();
        for (Direction direction : Direction.values()) {
            cell.put(BlockPos.ZERO.relative(direction), Blocks.STONE.defaultBlockState());
        }
        scenarios.add(new Scenario("in a stone cell", cell, List.of(ON_FLOOR), true));
        return scenarios;
    }

    @GameTest(template = "empty17", timeoutTicks = 400)
    public static void blocksCostTheItemsTheirPlacementUses(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos target = helper.absolutePos(TARGET);
        ServerPlayer player = CapsuleTestUtils.survivalPlayer(helper, TARGET.north(4));
        player.setXRot(30);
        Map<String, String> mismatches = new TreeMap<>();
        Map<String, String> modMismatches = new TreeMap<>();
        Map<String, String> errors = new TreeMap<>();
        List<BlockState> bases = new ArrayList<>();
        int placed = 0;
        try {
            for (Item item : BuiltInRegistries.ITEM) {
                if (!(item instanceof BlockItem blockItem)) continue;
                String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
                for (Scenario scenario : scenarios()) {
                    if (scenario.wet() && REACTS_WITH_WATER.test(blockItem.getBlock())) continue;
                    try {
                        Map<BlockPos, BlockState> before = prepare(level, target, scenario.supports());
                        int used = 0;
                        for (Click click : scenario.clicks()) {
                            used = place(player, blockItem, target, click);
                            if (used > 0) break;
                        }
                        if (used == 0) continue;
                        placed++;
                        if (scenario.name().equals("on grass_block") && !(level.getBlockState(target).getBlock() instanceof EntityBlock)) {
                            bases.add(level.getBlockState(target));
                        }
                        // place it again while it adds to the same block
                        List<Click> again = new ArrayList<>();
                        again.add(new Click(BlockPos.ZERO, Direction.UP));
                        if (scenario.enclosed()) {
                            for (Direction direction : Direction.values()) {
                                again.add(new Click(BlockPos.ZERO.relative(direction), direction.getOpposite()));
                            }
                        }
                        // until it stops adding to it: a block placed next to it (stacked snow, scaffolding) ends the loop
                        long changedAround = changedAround(level, target, before);
                        for (int round = 0; round < 16; round++) {
                            int usedInRound = 0;
                            for (Click click : again) {
                                BlockState was = level.getBlockState(target);
                                long wasAround = changedAround(level, target, before);
                                int usedByClick = place(player, blockItem, target, click);
                                // an item used up without changing a block does not add to it
                                if (level.getBlockState(target) != was || changedAround(level, target, before) != wasAround) {
                                    usedInRound += usedByClick;
                                }
                            }
                            used += usedInRound;
                            if (usedInRound == 0 || changedAround(level, target, before) != changedAround) break;
                        }
                        check(level, target, before, Map.of(MADE_FROM.getOrDefault(item, item), used), itemId + " x" + used + " " + scenario.name(), mismatches);
                    } catch (Exception e) {
                        errors.putIfAbsent(itemId + " " + scenario.name(), e.toString());
                    }
                }
            }

            // block items used on the blocks that take them: a candle on a cake, glowstone in a respawn anchor...
            for (BlockState base : bases) {
                if (!overridesUseItemOn(base.getBlock()) || base.getBlock() instanceof ComposterBlock) continue; // composted items are gone
                for (Item item : BuiltInRegistries.ITEM) {
                    if (!(item instanceof BlockItem)) continue;
                    String what = BuiltInRegistries.ITEM.getKey(item) + " used on " + base;
                    try {
                        Map<BlockPos, BlockState> before = prepare(level, target, Map.of(BlockPos.ZERO.below(), Blocks.GRASS_BLOCK.defaultBlockState(), BlockPos.ZERO, base));
                        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(target).add(0, 0.5, 0), Direction.UP, target, false);
                        ItemInteractionResult result = level.getBlockState(target).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit);
                        if (!result.consumesAction()) continue;
                        int used = player.getMainHandItem().is(item) ? 1 - player.getMainHandItem().getCount() : 1;
                        Map<Item, Integer> expected = new HashMap<>(cost(level, target, base));
                        if (used > 0) expected.merge(item, used, Integer::sum);
                        before.put(target, Blocks.AIR.defaultBlockState()); // the base is paid in expected
                        check(level, target, before, expected, what, mismatches);
                    } catch (Exception e) {
                        errors.putIfAbsent(what, e.toString());
                    }
                }
            }

            // the upper half of a two-block-high block is paid by its lower half, also for the grown ones no item places
            for (Block block : BuiltInRegistries.BLOCK) {
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
                        Map<Item, Integer> cost = cost(level, target, state);
                        if (!cost.isEmpty()) {
                            mismatches.putIfAbsent(BuiltInRegistries.BLOCK.getKey(block) + " upper half", "expected {} got " + cost);
                        }
                    }
                }
            }
        } finally {
            prepare(level, target, Map.of());
            CapsuleTestUtils.removePlayer(player);
        }

        mismatches.keySet().removeIf(what -> {
            if (ID.matcher(what).results().allMatch(id -> id.group(1).equals("minecraft"))) return false;
            modMismatches.put(what, mismatches.get(what));
            return true;
        });
        LOGGER.info("Blueprint cost oracle: {} placements, {} block items used on blocks, {} mismatches", placed, bases.size(), mismatches.size());
        errors.forEach((what, error) -> LOGGER.debug("Blueprint cost oracle could not try {}: {}", what, error));
        mismatches.forEach((what, mismatch) -> LOGGER.error("Blueprint cost mismatch: {}: {}", what, mismatch));
        modMismatches.forEach((what, mismatch) -> LOGGER.warn("Blueprint cost mismatch of a mod block: {}: {}", what, mismatch));
        assertTrue(helper, placed > 500, "most block items should be placed, got " + placed);
        assertTrue(helper, mismatches.isEmpty(), mismatches.size() + " blueprint costs differ from the items used: " + mismatches);
        helper.succeed();
    }

    /**
     * Clears the region around the target and puts the supports, returns the states of the region.
     */
    private static Map<BlockPos, BlockState> prepare(ServerLevel level, BlockPos target, Map<BlockPos, BlockState> supports) {
        Map<BlockPos, BlockState> states = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(target.offset(-RADIUS, -BELOW, -RADIUS), target.offset(RADIUS, ABOVE, RADIUS))) {
            level.setBlock(pos, supports.getOrDefault(pos.subtract(target), Blocks.AIR.defaultBlockState()), 2 | 16 | 32);
            states.put(pos.immutable(), level.getBlockState(pos));
        }
        return states;
    }

    private static long changedAround(ServerLevel level, BlockPos target, Map<BlockPos, BlockState> before) {
        return before.entrySet().stream().filter(e -> !e.getKey().equals(target) && level.getBlockState(e.getKey()) != e.getValue()).count();
    }

    /**
     * Places one item with a click, returns the number of items used.
     */
    private static int place(ServerPlayer player, BlockItem item, BlockPos target, Click click) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        BlockPos clicked = target.offset(click.offset());
        Vec3 location = Vec3.atCenterOf(clicked).add(click.face().getStepX() * 0.5, click.face().getStepY() * 0.5, click.face().getStepZ() * 0.5);
        BlockPlaceContext context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), new BlockHitResult(location, click.face(), clicked, false));
        if (!item.place(context).consumesAction()) return 0;
        return player.getMainHandItem().is(item) ? 1 - player.getMainHandItem().getCount() : 1;
    }

    /**
     * Compares what the blocks of the region that changed since before cost with expected.
     */
    private static void check(ServerLevel level, BlockPos target, Map<BlockPos, BlockState> before, Map<Item, Integer> expected, String what, Map<String, String> mismatches) {
        Map<Item, Integer> cost = new HashMap<>();
        List<BlockState> placed = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
            BlockState now = level.getBlockState(entry.getKey());
            if (now == entry.getValue()) continue;
            placed.add(now);
            cost(level, entry.getKey(), now).forEach((item, count) -> cost.merge(item, count, Integer::sum));
            cost(level, entry.getKey(), entry.getValue()).forEach((item, count) -> cost.merge(item, -count, Integer::sum));
        }
        cost.remove(Items.WATER_BUCKET); // the water of the scenario, taken by a waterlogged block
        cost.values().removeIf(count -> count == 0);
        Map<Item, Integer> wanted = new HashMap<>(expected);
        wanted.values().removeIf(count -> count == 0);
        if (!cost.equals(wanted)) {
            mismatches.putIfAbsent(what, "expected " + wanted + " got " + cost + " for " + placed);
        }
    }

    private static Map<Item, Integer> cost(ServerLevel level, BlockPos pos, BlockState state) {
        Map<Item, Integer> cost = new HashMap<>();
        List<ItemStack> stacks = Blueprint.getBlockItemCosts(new StructureTemplate.StructureBlockInfo(pos, state, null), level);
        if (stacks == null) {
            cost.put(Items.BARRIER, 1000); // no cost: reported as a mismatch
            return cost;
        }
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) cost.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        return cost;
    }

    private static boolean overridesUseItemOn(Block block) {
        for (Class<?> type = block.getClass(); type != Block.class && type != BlockBehaviour.class && type != null; type = type.getSuperclass()) {
            for (var method : type.getDeclaredMethods()) {
                if (method.getName().equals("useItemOn") && method.getParameterCount() == 7) return true;
            }
        }
        return false;
    }

    /**
     * The blocks the oracle cannot reach with block items: full cauldrons are filled with a bucket, grown two-block
     * plants are paid by their lower half.
     */
    @GameTest(template = "empty")
    public static void filledAndGrownBlocksCostWhatMakesThem(GameTestHelper helper) {
        assertCost(helper, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), List.of(new ItemStack(Items.CAULDRON), new ItemStack(Items.WATER_BUCKET)));
        assertCost(helper, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1), List.of(new ItemStack(Items.CAULDRON)));
        assertCost(helper, Blocks.LAVA_CAULDRON.defaultBlockState(), List.of(new ItemStack(Items.CAULDRON), new ItemStack(Items.LAVA_BUCKET)));
        assertCost(helper, Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, 4), List.of(new ItemStack(Items.RESPAWN_ANCHOR), new ItemStack(Items.GLOWSTONE, 4)));
        assertCost(helper, Blocks.TALL_SEAGRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), List.of(new ItemStack(Items.SEAGRASS)));
        assertCost(helper, Blocks.TALL_SEAGRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), List.of(ItemStack.EMPTY));
        assertCost(helper, Blocks.DIRT_PATH.defaultBlockState(), List.of(new ItemStack(Items.DIRT)));
        helper.succeed();
    }

    private static void assertCost(GameTestHelper helper, BlockState state, List<ItemStack> expected) {
        List<ItemStack> cost = Blueprint.getBlockItemCosts(new StructureTemplate.StructureBlockInfo(BlockPos.ZERO, state, null), helper.getLevel());
        assertTrue(helper, cost != null && ItemStack.listMatches(cost, expected), state + " should cost " + expected + ", got " + cost);
    }
}
