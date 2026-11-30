package capsule.clientsmoke;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Dev only: runs the client smoke test when -Dcapsule.clientsmoke=true, a client of the multiplayer test with
 * -Dcapsule.multiplayer.role=A or B.
 */
public class FabricClientSmoke implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        if (MultiplayerClient.ENABLED) {
            MultiplayerClient.init();
            ClientTickEvents.END_CLIENT_TICK.register(client -> MultiplayerClient.onClientTick());
        }
        if (!ClientSmokeTest.ENABLED) return;
        ClientSmokeTest.init();
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientSmokeTest.onClientTick());
    }
}
