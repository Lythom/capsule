package capsule.clientsmoke;

import capsule.gametest.NeoForgeGameTests;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Runs the client smoke test when -Dcapsule.clientsmoke=true, a client of the multiplayer test with
 * -Dcapsule.multiplayer.role=A or B.
 */
@Mod(value = NeoForgeGameTests.MODID, dist = Dist.CLIENT)
public class NeoForgeClientSmoke {

    public NeoForgeClientSmoke() {
        if (MultiplayerClient.ENABLED) {
            MultiplayerClient.init();
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> MultiplayerClient.onClientTick());
        }
        if (!ClientSmokeTest.ENABLED) return;
        ClientSmokeTest.init();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientSmokeTest.onClientTick());
    }
}
