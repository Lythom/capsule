package capsule.gametest;

import io.github.flemmli97.flan.api.permission.BuiltinPermission;
import io.github.flemmli97.flan.claim.Claim;
import io.github.flemmli97.flan.claim.ClaimStorage;
import io.github.flemmli97.flan.player.ClaimMode;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import xaero.pac.common.parties.party.member.PartyMemberRank;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.parties.party.api.IServerPartyAPI;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The claims of the multiplayer test (MultiplayerServer): a claim mod gives a chunk to its owner, then makes another
 * player a member (party member, trusted player, claim group) or a stranger again, through the mod's API.
 */
public final class MultiplayerClaims {

    /**
     * A claim of one mod, owned by a player.
     */
    public interface ClaimMod {
        /**
         * Claims the columns of chunk for owner, from the ground at y.
         *
         * @return the claimed box (its x and z span count)
         */
        BoundingBox claim(ServerLevel level, ChunkPos chunk, int y, ServerPlayer owner);

        void member(UUID player, String name, boolean member);

        void remove();
    }

    /**
     * The claim mods by mod id, in the order the test runs them; a loader adds the mods only it has (Get Off My Lawn).
     * Lambdas: a mod's classes load only when its claim is made.
     */
    public static final Map<String, Supplier<ClaimMod>> MODS = new LinkedHashMap<>();

    static {
        MODS.put("openpartiesandclaims", () -> new OpenPartiesAndClaims());
        MODS.put("flan", () -> new Flan());
    }

    private MultiplayerClaims() {
    }

    /**
     * A party of the owner, the claimed chunk; members of the party may build.
     */
    private static final class OpenPartiesAndClaims implements ClaimMod {
        private OpenPACServerAPI api;
        private Identifier dimension;
        private ChunkPos chunk;
        private IServerPartyAPI party;

        @Override
        public BoundingBox claim(ServerLevel level, ChunkPos chunk, int y, ServerPlayer owner) {
            api = OpenPACServerAPI.get(level.getServer());
            dimension = level.dimension().identifier();
            this.chunk = chunk;
            api.getServerClaimsManager().claim(dimension, owner.getUUID(), -1, chunk.x(), chunk.z(), false);
            if (api.getServerClaimsManager().get(dimension, chunk.x(), chunk.z()) == null) throw new IllegalStateException("the chunk was not claimed");
            party = api.getPartyManager().createPartyForOwner(owner);
            return new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ());
        }

        @Override
        public void member(UUID player, String name, boolean member) {
            if (member) party.addMember(player, PartyMemberRank.MEMBER, name);
            else party.removeMember(player);
        }

        @Override
        public void remove() {
            api.getServerClaimsManager().unclaim(dimension, chunk.x(), chunk.z());
            api.getPartyManager().removeParty(party);
        }
    }

    /**
     * A claim given to the owner; the players of its "builders" group may place and break blocks.
     */
    private static final class Flan implements ClaimMod {
        private ServerLevel level;
        private Claim claim;

        @Override
        public BoundingBox claim(ServerLevel level, ChunkPos chunk, int y, ServerPlayer owner) {
            this.level = level;
            ClaimStorage storage = ClaimStorage.get(level);
            claim = storage.createAdminClaim(new BlockPos(chunk.getMinBlockX(), y, chunk.getMinBlockZ()), new BlockPos(chunk.getMaxBlockX(), y, chunk.getMaxBlockZ()), level, false);
            if (!storage.transferOwner(claim, owner.getUUID())) throw new IllegalStateException("the claim was not given to its owner");
            claim.editPerms(owner, "builders", BuiltinPermission.BREAK, 1);
            claim.editPerms(owner, "builders", BuiltinPermission.PLACE, 1);
            return new BoundingBox(chunk.getMinBlockX(), y, chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ());
        }

        @Override
        public void member(UUID player, String name, boolean member) {
            claim.setPlayerGroup(player, member ? "builders" : null, true);
        }

        @Override
        public void remove() {
            ClaimStorage.get(level).deleteClaim(claim, true, ClaimMode.DEFAULT, level);
        }
    }
}
