package capsule.gametest;

import capsule.blocks.BlockCapsuleMarker;
import capsule.blocks.BlockEntityCapture;
import capsule.blocks.CapsuleBlocks;
import capsule.helpers.Capsule;
import capsule.helpers.NBTHelper;
import capsule.items.CapsuleItem;
import capsule.items.CapsuleItem.CapsuleState;
import capsule.items.ThrownCapsules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The dedicated server side of the multiplayer test (scripts/multiplayer.sh), enabled with
 * -Dcapsule.multiplayer.role=server: on each server tick, answers the requests of the two clients
 * (capsule.clientsmoke.MultiplayerClient) through MultiplayerBus. A request is a command with arguments; the server sets
 * the scene (blocks, items, positions, claims) and reports what it sees (block states, capsule states), which the
 * clients compare with what they see.
 */
public final class MultiplayerServer {
    private static final Logger LOGGER = LogManager.getLogger();
    public static final boolean ENABLED = MultiplayerBus.enabled() && "server".equals(System.getProperty("capsule.multiplayer.role"));
    /**
     * Ticks a request waiting for a condition may take before it fails.
     */
    private static final int TIMEOUT = 20 * 30;
    /**
     * The capture base of the multiplayer scenario, under the house to capture; the deploys happen further east.
     */
    private static final BlockPos MARKER = new BlockPos(0, 0, 4);

    private static final List<Pending> pending = new ArrayList<>();
    private static int ground = Integer.MIN_VALUE;
    private static final Map<String, MultiplayerClaims.ClaimMod> claims = new HashMap<>();

    private record Pending(String id, Supplier<String> poll, int[] ticks) {
    }

    private MultiplayerServer() {
    }

    public static void tick(MinecraftServer server) {
        if (!ENABLED) return;
        for (String[] request : MultiplayerBus.takeRequests()) {
            String id = request[0];
            String[] words = request[1].trim().split("\\s+");
            LOGGER.info("Multiplayer test request {}: {}", id, request[1].trim());
            try {
                pending.add(new Pending(id, handle(server, words), new int[]{0}));
            } catch (RuntimeException e) {
                LOGGER.error("Multiplayer test request {} failed", id, e);
                MultiplayerBus.post(id, "fail " + e);
            }
        }
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending request = it.next();
            String result;
            try {
                result = request.poll.get();
            } catch (RuntimeException e) {
                LOGGER.error("Multiplayer test request {} failed", request.id, e);
                result = "fail " + e;
            }
            if (result == null && ++request.ticks[0] >= TIMEOUT) result = "fail timed out";
            if (result != null) {
                LOGGER.info("Multiplayer test answer {}: {}", request.id, result.lines().findFirst().orElse(""));
                MultiplayerBus.post(request.id, result);
                it.remove();
            }
        }
    }

    private static Supplier<String> handle(MinecraftServer server, String[] w) {
        ServerLevel level = server.overworld();
        return switch (w[0]) {
            case "setup" -> done(setup(server, level));
            case "prepareCapture" -> done(prepareCapture(server, level));
            case "awaitCaptured" -> () -> level.getBlockState(MARKER.atY(ground + 1)).isAir()
                    && capsuleNear(level, MARKER.atY(ground), 12, s -> CapsuleItem.hasState(s, CapsuleState.LINKED)) != null
                    ? "ok " + CapsuleItem.getStructureName(capsuleNear(level, MARKER.atY(ground), 12, s -> true).getItem())
                    + "\n" + snapshot(level, house(MARKER.atY(ground))) : null;
            case "pickUp" -> done(pickUp(level, player(server, w[1]), Integer.parseInt(w[2])));
            case "tp" -> done(teleport(player(server, w[1]), vec(w, 2), Float.parseFloat(w[5]), Float.parseFloat(w[6]), Boolean.parseBoolean(w[7])));
            case "aim" -> done(aim(player(server, w[1]), vec(w, 2), vec(w, 5), Boolean.parseBoolean(w[8])));
            case "giveEmpty" -> done(give(player(server, w[1]), Integer.parseInt(w[2]),
                    Capsule.newEmptyCapsuleItemStack(DyeColor.LIGHT_BLUE.getTextureDiffuseColor(), 0xFFD700, Integer.parseInt(w[3]), false, null, 0)));
            case "giveBases" -> done(give(player(server, w[1]), Integer.parseInt(w[2]), new ItemStack(CapsuleBlocks.CAPSULE_MARKER_ITEM.get(), Integer.parseInt(w[3]))));
            case "giveLinked" -> done(giveLinked(level, player(server, w[1]), Integer.parseInt(w[2]), "1".equals(w[3])));
            case "awaitDeployed" -> awaitDeployed(level, player(server, w[1]));
            case "awaitSlot" -> awaitSlot(server, w[1], Integer.parseInt(w[2]), CapsuleState.valueOf(w[3]));
            case "awaitAir" -> {
                BoundingBox box = box(w, 1);
                yield () -> BlockPos.betweenClosedStream(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()).allMatch(pos -> level.getBlockState(pos).isAir()) ? "ok\n" + snapshot(level, box) : null;
            }
            case "awaitLabel" -> () -> w[2].equals(labelOf(player(server, w[1]).getMainHandItem())) ? "ok" : null;
            case "awaitDroppedLabel" -> {
                String label = w[1];
                yield () -> ThrownCapsules.in(level).stream().anyMatch(e -> label.equals(labelOf(e.getItem()))) ? "ok" : null;
            }
            case "snapshot" -> done("ok\n" + snapshot(level, box(w, 1)));
            case "claimSetup" -> done(claimSetup(server, level, w[1], Integer.parseInt(w[2])));
            case "claimMember" -> done(claimMember(server, w[1], w[2], Boolean.parseBoolean(w[3])));
            case "claimCleanup" -> {
                claims.remove(w[1]).remove();
                yield done("ok");
            }
            case "awaitBase" -> {
                BlockPos pos = pos(w, 1);
                yield () -> level.getBlockEntity(pos) instanceof BlockEntityCapture base ? "ok " + name(server, base) : null;
            }
            case "buildHouse" -> done(buildHouse(level, pos(w, 1)));
            case "clearCapsules" -> {
                ThrownCapsules.in(level).forEach(ItemEntity::discard);
                yield done("ok");
            }
            case "awaitThrowResult" -> awaitThrowResult(level, pos(w, 1));
            case "loadBase" -> done(loadBase(level, pos(w, 1)));
            case "fire" -> fire(server, level, pos(w, 1));
            case "awaitOnline" -> () -> server.getPlayerList().getPlayerByName(w[1]) != null ? "ok" : null;
            case "awaitOffline" -> () -> server.getPlayerList().getPlayerByName(w[1]) == null ? "ok" : null;
            default -> throw new IllegalArgumentException("unknown command " + w[0]);
        };
    }

    private static Supplier<String> done(String result) {
        return () -> result;
    }

    private static ServerPlayer player(MinecraftServer server, String name) {
        ServerPlayer player = server.getPlayerList().getPlayerByName(name);
        if (player == null) throw new IllegalStateException(name + " is not online");
        return player;
    }

    private static Vec3 vec(String[] w, int from) {
        return new Vec3(Double.parseDouble(w[from]), Double.parseDouble(w[from + 1]), Double.parseDouble(w[from + 2]));
    }

    private static BlockPos pos(String[] w, int from) {
        return new BlockPos(Integer.parseInt(w[from]), Integer.parseInt(w[from + 1]), Integer.parseInt(w[from + 2]));
    }

    private static BoundingBox box(String[] w, int from) {
        return BoundingBox.fromCorners(pos(w, from), pos(w, from + 3));
    }

    /**
     * Noon, clear weather, no mobs (the server is peaceful), both players in creative mode with empty inventories.
     */
    private static String setup(MinecraftServer server, ServerLevel level) {
        ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
        GameRules rules = server.getGameRules();
        rules.set(GameRules.ADVANCE_TIME, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        rules.set(GameRules.SPAWN_MOBS, false, server);
        level.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000);
        server.setWeatherParameters(6000, 0, false, false);
        // no mob in the way of a deploy (a slime of a flat world refused one)
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob) entity.discard();
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
        }
        return "ok " + ground;
    }

    /**
     * The house of the client smoke test on a capture base, the first player in front of it with an empty capsule, the
     * second one aside, looking at both.
     */
    private static String prepareCapture(MinecraftServer server, ServerLevel level) {
        BlockPos marker = MARKER.atY(ground);
        level.setBlockAndUpdate(marker, CapsuleBlocks.CAPSULE_MARKER.get().defaultBlockState().setValue(BlockCapsuleMarker.FACING, Direction.UP));
        for (BlockPos pos : BlockPos.betweenClosed(marker.offset(-2, 1, -2), marker.offset(2, 4, 2))) {
            int dx = pos.getX() - marker.getX(), dy = pos.getY() - marker.getY(), dz = pos.getZ() - marker.getZ();
            boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            BlockState state = dy == 1 ? Blocks.STONE_BRICKS.defaultBlockState()
                    : dy == 4 ? Blocks.OAK_SLAB.defaultBlockState()
                    : corner ? Blocks.OAK_LOG.defaultBlockState()
                    : wall && dx == 0 ? Blocks.GLASS.defaultBlockState()
                    : wall ? Blocks.OAK_PLANKS.defaultBlockState()
                    : Blocks.AIR.defaultBlockState();
            level.setBlock(pos, state, 2 | 16);
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        level.setBlock(marker.offset(0, 2, -2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2 | 16);
        level.setBlock(marker.offset(0, 3, -2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2 | 16);
        level.setBlock(marker.offset(1, 2, 1), Blocks.POTTED_POPPY.defaultBlockState(), 2 | 16);
        return "ok " + ground;
    }

    private static BoundingBox house(BlockPos marker) {
        return BoundingBox.fromCorners(marker.offset(-2, 1, -2), marker.offset(2, 5, 2));
    }

    private static String teleport(ServerPlayer player, Vec3 pos, float yaw, float pitch, boolean fly) {
        player.connection.teleport(pos.x, pos.y, pos.z, yaw, pitch);
        player.getAbilities().flying = fly;
        player.onUpdateAbilities();
        return "ok";
    }

    /**
     * Puts the player at pos (feet), looking at target.
     */
    private static String aim(ServerPlayer player, Vec3 pos, Vec3 target, boolean fly) {
        Vec3 delta = target.subtract(pos.add(0, player.getEyeHeight(), 0));
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90;
        float pitch = (float) -(Mth.atan2(delta.y, delta.horizontalDistance()) * Mth.RAD_TO_DEG);
        return teleport(player, pos, yaw, pitch, fly);
    }

    private static String give(ServerPlayer player, int slot, ItemStack stack) {
        player.getInventory().setItem(slot, stack);
        player.inventoryMenu.broadcastChanges();
        return "ok";
    }

    /**
     * A linked capsule of a 3×3×3 tower captured far away (with Loyalty when asked).
     */
    private static String giveLinked(ServerLevel level, ServerPlayer player, int slot, boolean loyalty) {
        ItemStack capsule = linkedCapsule(level);
        if (loyalty) capsule.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY), 1);
        give(player, slot, capsule);
        return "ok " + CapsuleItem.getStructureName(capsule);
    }

    private static int towers = 0;

    private static ItemStack linkedCapsule(ServerLevel level) {
        BlockPos origin = new BlockPos(-256 + 8 * towers++, ground, -256);
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(2, 2, 2))) {
            int dx = pos.getX() - origin.getX(), dy = pos.getY() - origin.getY(), dz = pos.getZ() - origin.getZ();
            boolean center = dx == 1 && dz == 1;
            level.setBlock(pos, dy == 0 ? Blocks.COBBLESTONE.defaultBlockState()
                    : center ? Blocks.OAK_LOG.defaultBlockState()
                    : dy == 2 && dx != 1 && dz != 1 ? Blocks.GLOWSTONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        ItemStack capsule = Capsule.newEmptyCapsuleItemStack(DyeColor.ORANGE.getTextureDiffuseColor(), 0xB87333, 3, false, null, 0);
        if (!Capsule.captureAtPosition(capsule, null, 3, level, origin)) throw new IllegalStateException("the tower was not captured");
        return capsule;
    }

    private static String pickUp(ServerLevel level, ServerPlayer player, int slot) {
        ItemEntity entity = capsuleNear(level, player.blockPosition(), 48, s -> true);
        if (entity == null) return "fail no capsule lying around";
        give(player, slot, entity.getItem().copy());
        entity.discard();
        return "ok " + CapsuleItem.getState(player.getInventory().getItem(slot));
    }

    @Nullable
    private static ItemEntity capsuleNear(ServerLevel level, BlockPos pos, int range, java.util.function.Predicate<ItemStack> predicate) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(range),
                e -> e.getItem().getItem() instanceof CapsuleItem && predicate.test(e.getItem())).stream().findFirst().orElse(null);
    }

    /**
     * A thrown capsule of the player deployed: its deploy position and the blocks there.
     */
    private static Supplier<String> awaitDeployed(ServerLevel level, ServerPlayer player) {
        return () -> {
            ItemEntity entity = capsuleNear(level, player.blockPosition(), 64, s -> CapsuleItem.hasState(s, CapsuleState.DEPLOYED));
            return entity == null ? null : deployed(level, entity.getItem());
        };
    }

    private static String deployed(ServerLevel level, ItemStack capsule) {
        CompoundTag tag = NBTHelper.getTag(capsule);
        if (tag == null || !tag.contains("spawnPosition")) return "fail no spawn position";
        CompoundTag spawn = tag.getCompoundOrEmpty("spawnPosition");
        BlockPos origin = new BlockPos(spawn.getIntOr("x", 0), spawn.getIntOr("y", 0), spawn.getIntOr("z", 0));
        int size = CapsuleItem.getSize(capsule);
        return "ok " + origin.getX() + " " + origin.getY() + " " + origin.getZ() + " " + size + "\n"
                + snapshot(level, BoundingBox.fromCorners(origin.offset(-1, 0, -1), origin.offset(size, size, size)));
    }

    /**
     * The capsule in a slot of the player reached a state; for a deployed one, its deploy position and the blocks there.
     */
    private static Supplier<String> awaitSlot(MinecraftServer server, String name, int slot, CapsuleState state) {
        return () -> {
            ServerPlayer player = server.getPlayerList().getPlayerByName(name);
            if (player == null) return null;
            ItemStack stack = slot >= 0 ? player.getInventory().getItem(slot) : player.getInventory().getNonEquipmentItems().stream()
                    .filter(s -> s.getItem() instanceof CapsuleItem && CapsuleItem.hasState(s, state)).findFirst().orElse(ItemStack.EMPTY);
            if (!(stack.getItem() instanceof CapsuleItem) || !CapsuleItem.hasState(stack, state)) return null;
            return state == CapsuleState.DEPLOYED ? deployed(player.level(), stack) : "ok " + state;
        };
    }

    static String labelOf(ItemStack stack) {
        if (!(stack.getItem() instanceof CapsuleItem)) return "-";
        String label = NBTHelper.getOrCreateTag(stack).getStringOr("label", "");
        return label.isEmpty() ? "-" : label.replace(' ', '_');
    }

    /**
     * The states of the blocks of box, in BlockPos.betweenClosed order, after a line giving the box.
     */
    public static String snapshot(ServerLevel level, BoundingBox box) {
        StringBuilder out = new StringBuilder("box " + box.minX() + " " + box.minY() + " " + box.minZ() + " " + box.maxX() + " " + box.maxY() + " " + box.maxZ());
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) out.append('\n').append(describe(level.getBlockState(pos)));
        return out.toString();
    }

    /**
     * A block state as both sides see it: the triggered property of capture bases is left out, the client sets it
     * itself to show that a held empty capsule fits (CapsulePreviewHandler).
     */
    public static String describe(BlockState state) {
        String properties = state.getProperties().stream()
                .filter(p -> !(state.getBlock() instanceof BlockCapsuleMarker && p == BlockCapsuleMarker.TRIGGERED))
                .map(p -> p.getName() + "=" + value(state, p))
                .collect(Collectors.joining(","));
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()) + (properties.isEmpty() ? "" : "[" + properties + "]");
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static String name(MinecraftServer server, BlockEntityCapture base) {
        if (base.getPlacer() == null) return "nobody";
        var known = server.services().nameToIdCache().get(base.getPlacer());
        return known.map(n -> n.name()).orElse(base.getPlacer().toString());
    }

    /**
     * Claims the chunk of a claim mod for the first player; positions of the claim scenario, relative to the claimed
     * box: Y (owner's base) and V (member's base) inside, W (stranger's base) just outside its west side, so that its
     * deploy reaches one column into the claim, Z (stranger's base) in the chunk west of it.
     */
    private static String claimSetup(MinecraftServer server, ServerLevel level, String mod, int index) {
        if (!MultiplayerClaims.MODS.containsKey(mod)) return "fail no claim setup for " + mod;
        if (claims.containsKey(mod)) claims.remove(mod).remove();
        ChunkPos chunk = new ChunkPos(4 + 3 * index, 0);
        ServerPlayer owner = player(server, "Alice");
        MultiplayerClaims.ClaimMod claim = MultiplayerClaims.MODS.get(mod).get();
        BoundingBox box = claim.claim(level, chunk, ground - 1, owner);
        claims.put(mod, claim);
        // the thrower stands south of the claim (MultiplayerClient.throwAt)
        int z = chunk.getMinBlockZ() + 3;
        BlockPos y = new BlockPos(box.minX() + 8, ground, z);
        BlockPos v = new BlockPos(box.minX() + 4, ground, z);
        BlockPos wb = new BlockPos(box.minX() - 1, ground, z);
        BlockPos zb = new BlockPos(chunk.getMinBlockX() - 10, ground, z);
        for (BlockPos pos : List.of(y, v, wb, zb)) {
            for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 5, 2))) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        return "ok " + box.minX() + " " + box.minZ() + " " + box.maxX() + " " + box.maxZ() + " " + ground
                + " Y " + str(y) + " V " + str(v) + " W " + str(wb) + " Z " + str(zb);
    }

    private static String str(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static String claimMember(MinecraftServer server, String mod, String name, boolean member) {
        var profile = server.services().nameToIdCache().get(name).orElseThrow();
        claims.get(mod).member(profile.id(), profile.name(), member);
        return "ok";
    }

    /**
     * A 3×3×3 house over the capture base at pos, with an armor stand inside.
     */
    private static String buildHouse(ServerLevel level, BlockPos base) {
        level.getEntitiesOfClass(ArmorStand.class, new AABB(base).inflate(3)).forEach(ArmorStand::discard);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-1, 1, -1), base.offset(1, 3, 1))) {
            int dy = pos.getY() - base.getY();
            boolean center = pos.getX() == base.getX() && pos.getZ() == base.getZ();
            level.setBlock(pos, dy == 1 ? Blocks.STONE_BRICKS.defaultBlockState()
                    : dy == 3 ? Blocks.OAK_SLAB.defaultBlockState()
                    : center ? Blocks.AIR.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState(), 2 | 16);
        }
        ArmorStand stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        stand.snapTo(base.getX() + 0.5, base.getY() + 2, base.getZ() + 0.5, 0, 0);
        level.addFreshEntity(stand);
        return "ok";
    }

    private static BoundingBox around(BlockPos base) {
        return BoundingBox.fromCorners(base.offset(-2, 0, -2), base.offset(2, 4, 2));
    }

    /**
     * A capsule thrown at the capture base at pos lies still, no longer activated: LINKED when it captured, EMPTY when
     * it was refused.
     */
    private static Supplier<String> awaitThrowResult(ServerLevel level, BlockPos base) {
        int[] still = {0};
        int[] ticks = {0};
        return () -> {
            if (++ticks[0] > TIMEOUT - 20) {
                return "fail no thrown capsule lying still near " + base.toShortString() + "; capsules: " + level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(48), e -> true).stream()
                        .map(e -> e.blockPosition().toShortString() + " " + e.getItem() + " " + CapsuleItem.getState(e.getItem()) + " age " + e.tickCount).toList()
                        + "; in inventories: " + level.getServer().getPlayerList().getPlayers().stream().map(p -> p.getName().getString() + " "
                        + p.getInventory().getNonEquipmentItems().stream().filter(i -> i.getItem() instanceof CapsuleItem).map(i -> CapsuleItem.getState(i).toString()).toList()).toList();
            }
            ItemEntity entity = capsuleNear(level, base, 10, s -> true);
            if (entity == null || activated(entity.getItem()) || entity.tickCount < 5) {
                still[0] = 0;
                return null;
            }
            if (++still[0] < 10) return null;
            int stands = level.getEntitiesOfClass(ArmorStand.class, new AABB(base).inflate(2)).size();
            return "ok " + CapsuleItem.getState(entity.getItem()) + " armorStands=" + stands + "\n" + snapshot(level, around(base));
        };
    }

    private static boolean activated(ItemStack capsule) {
        return CapsuleItem.hasState(capsule, CapsuleState.ACTIVATED) || CapsuleItem.hasState(capsule, CapsuleState.EMPTY_ACTIVATED)
                || CapsuleItem.hasState(capsule, CapsuleState.ONE_USE_ACTIVATED);
    }

    /**
     * A linked capsule of a tower in the capture base at pos.
     */
    private static String loadBase(ServerLevel level, BlockPos base) {
        if (!(level.getBlockEntity(base) instanceof BlockEntityCapture entity)) return "fail no capture base at " + base;
        entity.setItem(0, linkedCapsule(level));
        return "ok";
    }

    /**
     * Powers the capture base at pos and reports what it did, as soon as its capsule deployed, or once it had the time
     * to: deployed or refused, whether the player who placed it was online, and the blocks above it.
     */
    private static Supplier<String> fire(MinecraftServer server, ServerLevel level, BlockPos base) {
        if (!(level.getBlockEntity(base) instanceof BlockEntityCapture entity)) return done("fail no capture base at " + base);
        boolean placerOnline = entity.getPlacer() != null && server.getPlayerList().getPlayer(entity.getPlacer()) != null;
        level.setBlockAndUpdate(base.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        int[] ticks = {0};
        return () -> {
            ItemStack capsule = entity.getItem(0);
            boolean deployed = CapsuleItem.hasState(capsule, CapsuleState.DEPLOYED);
            // a refused capsule stays as it was: its base had the time to fire (4 ticks after the signal)
            if (!deployed && ++ticks[0] < 30) return null;
            boolean blocks = BlockPos.betweenClosedStream(base.offset(-1, 1, -1), base.offset(1, 3, 1)).anyMatch(pos -> !level.getBlockState(pos).isAir());
            return "ok " + (deployed ? "deployed" : "refused") + " blocks=" + blocks + " placer=" + name(server, entity) + " placerOnline=" + placerOnline
                    + "\n" + snapshot(level, around(base));
        };
    }
}
