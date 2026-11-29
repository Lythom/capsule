package capsule.gametest;

import draylar.goml.GetOffMyLawn;
import com.jamieswhiteshirt.rtree3i.Entry;
import draylar.goml.api.Claim;
import draylar.goml.api.ClaimBox;
import draylar.goml.api.ClaimUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The claim of the multiplayer test with Get Off My Lawn (MultiplayerClaims): a makeshift claim anchor placed by the
 * owner in the ground at the center of the chunk, trusted players may build.
 */
class GetOffMyLawnClaim implements MultiplayerClaims.ClaimMod {
    private ServerLevel level;
    private BlockPos anchor;
    private List<Claim> claims;

    @Override
    public BoundingBox claim(ServerLevel level, ChunkPos chunk, int y, ServerPlayer owner) {
        this.level = level;
        anchor = new BlockPos(chunk.getMiddleBlockX(), y, chunk.getMiddleBlockZ());
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("goml", "makeshift_claim_anchor"));
        int radius = GetOffMyLawn.CONFIG.makeshiftRadius;
        GetOffMyLawn.CONFIG.makeshiftRadius = 7;
        try {
            level.setBlockAndUpdate(anchor, block.defaultBlockState());
            block.setPlacedBy(level, anchor, block.defaultBlockState(), owner, new ItemStack(block));
        } finally {
            GetOffMyLawn.CONFIG.makeshiftRadius = radius;
        }
        List<Entry<ClaimBox, Claim>> found = ClaimUtils.getClaimsWithOrigin(level, anchor).collect(Collectors.toList());
        if (found.isEmpty()) throw new IllegalStateException("the anchor claimed nothing");
        claims = found.stream().map(Entry::getValue).toList();
        AABB box = found.getFirst().getKey().minecraftBox();
        return new BoundingBox(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.ceil(box.maxX) - 1, Mth.ceil(box.maxY) - 1, Mth.ceil(box.maxZ) - 1);
    }

    @Override
    public void member(UUID player, String name, boolean member) {
        for (Claim claim : claims) {
            if (member) claim.trust(player);
            else claim.untrust(player);
        }
    }

    @Override
    public void remove() {
        level.setBlockAndUpdate(anchor, Blocks.DIRT.defaultBlockState());
    }
}
