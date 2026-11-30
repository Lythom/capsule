package capsule.clientsmoke;

import capsule.blocks.BlockCapsuleMarker;
import capsule.blocks.BlockEntityCapture;
import capsule.client.CaptureAnimation;
import capsule.client.CapsulePreviewHandler;
import capsule.gametest.MultiplayerBus;
import capsule.gametest.MultiplayerServer;
import capsule.gui.LabelGui;
import capsule.helpers.NBTHelper;
import capsule.helpers.Spacial;
import capsule.items.CapsuleItem;
import capsule.items.CapsuleItem.CapsuleState;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A client of the multiplayer test (scripts/multiplayer.sh), enabled with -Dcapsule.multiplayer.role=A or B: A
 * (Alice) plays the capsules, B (Bob) watches what A does, then both play the claim scenario of each claim mod of
 * -Dcapsule.multiplayer.claims. The clients join the dedicated server at -Dcapsule.multiplayer.server (through the
 * latency proxy), ask it to set the scene and to report what it sees, and wait for each other, through MultiplayerBus.
 * Each client checks what it sees against the server (block states, capsule states, labels) and measures how long it
 * took, from the time of the action of the other client. Report: screenshots/capsule-multiplayer/report.txt (PASS,
 * FAIL and TIME lines), with the screenshots. The game exits with status 1 if a check failed.
 */
public class MultiplayerClient {
    private static final Logger LOGGER = LogManager.getLogger();
    public static final String ROLE = System.getProperty("capsule.multiplayer.role", "");
    public static final boolean ENABLED = MultiplayerBus.enabled() && (ROLE.equals("A") || ROLE.equals("B"));
    private static final String ALICE = "Alice";
    private static final String BOB = "Bob";
    /**
     * Ticks to wait for something the other client or the server does, latency included.
     */
    private static final int WAIT = 20 * 60;
    /**
     * Ticks a client waits for the other one, which may run a whole claim round meanwhile.
     */
    private static final int WAIT_PEER = 20 * 240;

    private static MultiplayerClient instance;

    private final Scenario scenario = new Scenario();
    private final LogWatcher log = LogWatcher.install();
    private final boolean a = ROLE.equals("A");
    private final String me = a ? ALICE : BOB;
    private final String address = System.getProperty("capsule.multiplayer.server", "localhost:25565");
    private final List<String> claimMods = Arrays.stream(System.getProperty("capsule.multiplayer.claims", "").split(","))
            .filter(s -> !s.isBlank()).toList();
    private final AtomicInteger pendingScreenshots = new AtomicInteger();
    private final Map<String, Long> marks = new HashMap<>();
    private int ground;
    private int screenshots = 0;
    private String structure;
    private int animationFrames;
    private BlockPos throwPreview;
    private BlockPos throwPreviewAtPreviousTick;
    private final Set<BlockPos> previewsWhileMoving = new HashSet<>();
    private int movingTicks;
    private int recallSlot = -1;

    public static void init() {
        if (ENABLED) instance = new MultiplayerClient();
    }

    public static void onClientTick() {
        if (instance == null) return;
        mc().gui.toastManager().clear();
        mc().gui.hud.getChat().clearMessages(false);
        instance.scenario.tick();
    }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private MultiplayerClient() {
        scenario.await("title screen", 20 * 600, () -> mc().gui.overlay() == null
                && (mc().gui.screen() instanceof TitleScreen || mc().gui.screen() instanceof AccessibilityOnboardingScreen));
        scenario.run("options", this::options);
        join("join the server");
        scenario.run("joined", () -> MultiplayerBus.post(ROLE + "-joined", me));
        if (a) {
            scenario.await("the other player joined", WAIT_PEER, peer("B-joined"));
            request("setup", "setup");
        }
        scenario.await("setup", WAIT, () -> {
            MultiplayerBus.Event setup = ok("setup");
            if (setup == null) return false;
            ground = Integer.parseInt(setup.values()[0]);
            return true;
        });
        if (!Boolean.getBoolean("capsule.multiplayer.claimsOnly")) {
            captureScenario();
            deployScenario();
            recallScenario();
            labelScenario();
        }
        for (int i = 0; i < claimMods.size(); i++) claimScenario(claimMods.get(i), i);

        scenario.finallyRun("release the keys", KeyMapping::releaseAll)
                .finallyAwait("screenshots saved", 20 * 30, () -> pendingScreenshots.get() == 0)
                .finallyRun("check the log", () -> {
                    synchronized (log.problems) {
                        scenario.check(me + ": no capsule warning, missing model/texture or exception in the log", log.problems.isEmpty(), String.join("\n  ", log.problems));
                    }
                })
                .finallyRun("write the report", this::writeReport)
                .finallyRun("done", () -> MultiplayerBus.post(ROLE + (scenario.failed() ? "-aborted" : "-done"), ""))
                .finallyAwait("the other client is done", WAIT_PEER, () -> MultiplayerBus.event((a ? "B" : "A") + "-done") != null
                        || MultiplayerBus.event((a ? "B" : "A") + "-aborted") != null)
                .finallyRun("leave the server", () -> {
                    if (mc().level != null) mc().disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
                })
                .finallyAwait("left", 20 * 30, () -> mc().level == null)
                .finallyRun("quit", () -> {
                    if (scenario.failed()) System.exit(1);
                    mc().stop();
                });
    }

    private void options() {
        Minecraft mc = mc();
        mc.options.onboardAccessibility = false;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.options.renderDistance().set(6);
        mc.options.simulationDistance().set(5);
        mc.options.guiScale().set(2);
        mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
        mc.options.save();
        mc.resizeGui();
        try {
            FileUtils.deleteDirectory(outputDir().toFile());
            Files.createDirectories(outputDir());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void join(String name) {
        scenario.run(name, () -> ConnectScreen.startConnecting(new TitleScreen(), mc(), ServerAddress.parseString(address),
                        new ServerData("Capsule multiplayer test", address, ServerData.Type.OTHER), false, null))
                .await("in the world", 20 * 120, () -> mc().level != null && mc().player != null && mc().gui.screen() == null)
                .sleep(20);
    }

    private void leave(String name) {
        scenario.run(name, () -> mc().disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE))
                .await("left the server", 20 * 30, () -> mc().level == null && mc().gui.screen() != null);
    }

    // ---- multiplayer scenario: B watches A capture, deploy, recall and label capsules

    private void captureScenario() {
        if (a) {
            request("prepareCapture", "prepareCapture");
            request("aim A for the capture", () -> "tp Alice 0.5 " + (ground + 3) + " -4.5 0 25 true");
            request("aim B for the capture", () -> "aim Bob 6.5 " + (ground + 3) + " -8.5 0.5 " + (ground + 2) + " 0 true");
            requestAndWait("give", "giveEmpty Alice 0 5");
            scenario.run("select it", () -> select(0))
                    .await("empty capsule in hand", WAIT, () -> mainHandIs(CapsuleState.EMPTY))
                    .sleep(40)
                    .run("the capture zone shows on the capture base", () -> {
                        BlockEntityCapture base = base(marker());
                        scenario.check("A sees the capture zone of the capsule A holds", base != null && base.getSize() == 5
                                        && mc().level.getBlockState(marker()).getValue(BlockCapsuleMarker.TRIGGERED),
                                base == null ? "no capture base" : "zone size " + base.getSize());
                    })
                    .run("screenshot", () -> screenshot("capture-zone"))
                    .run("ready", () -> MultiplayerBus.post("A-holds-empty", ""))
                    .await("B looked", WAIT_PEER, peer("B-saw-empty"))
                    .run("activate", () -> {
                        mark("activate");
                        MultiplayerBus.post("A-activate", "");
                        rightClick();
                    })
                    .await("activated", WAIT, () -> mainHandIs(CapsuleState.EMPTY_ACTIVATED))
                    .run("timing", () -> time("A: right click → own capsule activated", "activate"))
                    .await("B saw it", WAIT_PEER, peer("B-saw-activated"))
                    .run("throw", () -> {
                        MultiplayerBus.post("A-throw-capture", "");
                        rightClick();
                    });
            request("captured", "awaitCaptured");
            awaitBlocksMatch("captured", "A-throw-capture", "A: throw → capture seen by the thrower");
            scenario.await("B saw the capture", WAIT_PEER, peer("B-saw-capture"));
            requestAndWait("pick up the captured capsule", "pickUp Alice 0");
            scenario.await("linked capsule in hand", WAIT, () -> mainHandIs(CapsuleState.LINKED))
                    .run("remember its template", () -> structure = CapsuleItem.getStructureName(mc().player.getMainHandItem()));
        } else {
            scenario.await("A holds the empty capsule", WAIT_PEER, peer("A-holds-empty"))
                    .await("A's empty capsule seen in A's hand", WAIT, () -> remoteHandIs(ALICE, CapsuleState.EMPTY))
                    .run("no capture zone of A's capsule on B", () -> {
                        BlockEntityCapture base = base(marker());
                        scenario.check("B does not see the capture zone of the capsule A holds", base != null && base.getSize() == 0
                                        && !mc().level.getBlockState(marker()).getValue(BlockCapsuleMarker.TRIGGERED),
                                base == null ? "no capture base" : "zone size " + base.getSize());
                    })
                    .run("screenshot", () -> screenshot("sees-a-holding-empty-capsule"))
                    .run("looked", () -> MultiplayerBus.post("B-saw-empty", ""))
                    .await("A activates", WAIT_PEER, peer("A-activate"))
                    .await("A's capsule activated in A's hand", WAIT, () -> remoteHandIs(ALICE, CapsuleState.EMPTY_ACTIVATED))
                    .run("timing", () -> {
                        time("B: A's right click → A's capsule activated in A's hand", "A-activate");
                        MultiplayerBus.post("B-saw-activated", "");
                        animationFrames = CaptureAnimation.renderedFrames;
                    })
                    .await("A throws", WAIT_PEER, peer("A-throw-capture"))
                    .await("A's thrown capsule visible", WAIT, () -> capsuleEntityNear(marker(), 16, s -> true) != null)
                    .run("timing", () -> time("B: A's throw → thrown capsule visible", "A-throw-capture"))
                    .sleep(2)
                    .run("screenshot", () -> screenshot("capsule-thrown-by-a"))
                    .await("capture animation", WAIT, () -> CaptureAnimation.renderedFrames > animationFrames)
                    .run("timing", () -> {
                        time("B: A's throw → capture animation", "A-throw-capture");
                        scenario.check("B sees the capture animation of A's capture", true, (CaptureAnimation.renderedFrames - animationFrames) + " frames");
                    })
                    .sleep(4)
                    .run("screenshot", () -> screenshot("capture-animation"));
            awaitBlocksMatch("captured", "A-throw-capture", "B: A's throw → captured blocks gone");
            scenario.sleep(10)
                    .run("screenshot", () -> screenshot("captured"))
                    .run("done", () -> MultiplayerBus.post("B-saw-capture", ""));
        }
    }

    private void deployScenario() {
        if (a) {
            request("aim A for the deploy", () -> "tp Alice 24.5 " + (ground + 3) + " -24.5 0 22 true");
            request("aim B for the deploy", () -> "aim Bob 36.5 " + (ground + 5) + " -30.5 24.5 " + (ground + 2) + " -14 true");
            scenario.sleep(40)
                    .run("activate", () -> {
                        mark("activate-deploy");
                        rightClick();
                    })
                    .await("activated", WAIT, () -> mainHandIs(CapsuleState.ACTIVATED))
                    .run("timing", () -> time("A: right click → own capsule activated", "activate-deploy"))
                    .await("full preview received", WAIT, () -> CapsulePreviewHandler.cachedFullPreview.containsKey(structure))
                    .run("timing", () -> {
                        time("A: right click → deploy preview shown", "activate-deploy");
                        MultiplayerBus.post("A-preview", structure);
                    })
                    .sleep(5)
                    .run("screenshot", () -> screenshot("deploy-preview"))
                    .await("B checked the previews", WAIT_PEER, peer("B-checked-preview"))
                    .run("fly forward", () -> KeyMapping.set(mc().options.keyUp.getDefaultKey(), true))
                    // throw on a tick where the preview drawn now (the current position) and a ray from the position
                    // of the tick before point at different blocks, so that the check below tells them apart
                    .await("flying, the preview moving", 20 * 20, () -> {
                        BlockPos now = previewOrigin(1);
                        BlockPos before = previewOrigin(0);
                        if (now != null) previewsWhileMoving.add(now);
                        if (++movingTicks == 12) screenshot("deploy-preview-flying");
                        if (movingTicks < 20 || now == null || now.equals(before)) return false;
                        throwPreview = now;
                        throwPreviewAtPreviousTick = before;
                        return true;
                    })
                    .run("throw", () -> {
                        MultiplayerBus.post("A-throw-deploy", "");
                        rightClick();
                    })
                    .sleep(1)
                    .run("stop", () -> KeyMapping.set(mc().options.keyUp.getDefaultKey(), false))
                    .run("check", () -> scenario.check("A's deploy preview follows A while flying", previewsWhileMoving.size() > 3,
                            previewsWhileMoving.size() + " preview positions"));
            request("deployed", "awaitDeployed Alice");
            scenario.await("deployed on the server", WAIT, () -> answered("deployed"))
                    .run("check", () -> {
                String[] origin = MultiplayerBus.event("deployed").values();
                BlockPos deployed = new BlockPos(Integer.parseInt(origin[0]), Integer.parseInt(origin[1]), Integer.parseInt(origin[2]));
                scenario.check("A's capsule deploys where its preview was drawn when thrown while flying", deployed.equals(throwPreview),
                        "deployed at " + deployed.toShortString() + ", preview at " + throwPreview.toShortString()
                                + ", from the position of the tick before " + throwPreviewAtPreviousTick.toShortString());
            });
            awaitBlocksMatch("deployed", "A-throw-deploy", "A: throw → deployed blocks seen by the thrower");
            scenario.sleep(10).run("screenshot", () -> screenshot("deployed"))
                    .await("B saw the deploy", WAIT_PEER, peer("B-saw-deploy"));
        } else {
            scenario.await("A's preview", WAIT_PEER, peer("A-preview"))
                    .await("A's activated capsule in A's hand", WAIT, () -> remoteHandIs(ALICE, CapsuleState.ACTIVATED))
                    .run("B has no preview of A's capsule", () -> {
                        String structure = MultiplayerBus.event("A-preview").result();
                        boolean none = !CapsulePreviewHandler.currentPreview.containsKey(structure) && !CapsulePreviewHandler.currentFullPreview.containsKey(structure);
                        scenario.check("B gets no deploy preview of the capsule A aims with (previews are drawn for the local player only)", none,
                                "template " + structure);
                    })
                    .sleep(5)
                    .run("screenshot", () -> screenshot("sees-a-aiming"))
                    .run("checked", () -> MultiplayerBus.post("B-checked-preview", ""))
                    .await("A throws", WAIT_PEER, peer("A-throw-deploy"))
                    .await("A's thrown capsule visible", WAIT, () -> capsuleEntityNear(remotePlayerPos(ALICE), 24, s -> true) != null)
                    .run("timing", () -> time("B: A's throw → thrown capsule visible", "A-throw-deploy"))
                    .sleep(3)
                    .run("screenshot", () -> screenshot("capsule-thrown-by-a-flying"));
            awaitBlocksMatch("deployed", "A-throw-deploy", "B: A's throw → deployed blocks visible");
            scenario.sleep(10).run("screenshot", () -> screenshot("deployed"))
                    .run("done", () -> MultiplayerBus.post("B-saw-deploy", ""));
        }
    }

    /**
     * A throws a Loyalty capsule, which comes back once deployed, and undeploys it from its hand.
     */
    private void recallScenario() {
        if (a) {
            requestAndWait("give a Loyalty capsule", "giveLinked Alice 1 1");
            request("aim A for the recall", () -> "tp Alice 44.5 " + (ground + 3) + " -12.5 0 25 true");
            request("aim B for the recall", () -> "aim Bob 56.5 " + (ground + 5) + " -14.5 44.5 " + (ground + 1) + " -5 true");
            scenario.sleep(40)
                    .run("select it", () -> select(1))
                    .await("in hand", WAIT, () -> mainHandIs(CapsuleState.LINKED))
                    .run("activate", this::rightClick)
                    .await("activated", WAIT, () -> mainHandIs(CapsuleState.ACTIVATED))
                    .sleep(10)
                    .run("throw", () -> {
                        MultiplayerBus.post("A-throw-recall", "");
                        rightClick();
                    });
            request("recalled", "awaitSlot Alice -1 DEPLOYED");
            scenario.await("the deployed capsule came back", WAIT, () -> slotOf(CapsuleState.DEPLOYED) >= 0)
                    .run("timing", () -> {
                        time("A: throw → Loyalty capsule back in the inventory, deployed", "A-throw-recall");
                        recallSlot = slotOf(CapsuleState.DEPLOYED);
                    });
            awaitBlocksMatch("recalled", "A-throw-recall", "A: throw → recalled capsule's blocks seen by the thrower");
            scenario.sleep(10).run("screenshot", () -> screenshot("recall-deployed"))
                    .await("B saw the deploy", WAIT_PEER, peer("B-saw-recall"))
                    .run("select the deployed capsule", () -> select(recallSlot))
                    .await("in hand", WAIT, () -> mainHandIs(CapsuleState.DEPLOYED))
                    .sleep(10)
                    .run("undeploy", () -> {
                        MultiplayerBus.post("A-undeploy", "");
                        rightClick();
                    })
                    .await("linked again", WAIT, () -> mainHandIs(CapsuleState.LINKED))
                    .run("timing", () -> time("A: right click → own capsule undeployed (linked)", "A-undeploy"));
            scenario.await("deploy box known", WAIT, () -> ok("recalled") != null)
                    .run("ask", () -> {
                        String[] v = MultiplayerBus.event("recalled").values();
                        int x = Integer.parseInt(v[0]), y = Integer.parseInt(v[1]), z = Integer.parseInt(v[2]), size = Integer.parseInt(v[3]);
                        MultiplayerBus.request("undeployed", "awaitAir " + x + " " + y + " " + z + " " + (x + size - 1) + " " + (y + size - 1) + " " + (z + size - 1));
                    });
            awaitBlocksMatch("undeployed", "A-undeploy", "A: undeploy → blocks gone for the thrower");
            scenario.await("B saw the undeploy", WAIT_PEER, peer("B-saw-undeploy"));
        } else {
            scenario.await("A throws", WAIT_PEER, peer("A-throw-recall"));
            awaitBlocksMatch("recalled", "A-throw-recall", "B: A's throw → recalled capsule's blocks visible");
            scenario.sleep(10).run("screenshot", () -> screenshot("recall-deployed"))
                    .run("done", () -> {
                        animationFrames = CaptureAnimation.renderedFrames;
                        MultiplayerBus.post("B-saw-recall", "");
                    })
                    .await("A undeploys", WAIT_PEER, peer("A-undeploy"));
            awaitBlocksMatch("undeployed", "A-undeploy", "B: A's undeploy → blocks gone");
            scenario.run("check", () -> scenario.check("B sees the animation of A's undeploy", CaptureAnimation.renderedFrames > animationFrames,
                            (CaptureAnimation.renderedFrames - animationFrames) + " frames"))
                    .sleep(10)
                    .run("screenshot", () -> screenshot("undeployed"))
                    .run("done", () -> MultiplayerBus.post("B-saw-undeploy", ""));
        }
    }

    private static final String LABEL = "Base 42";

    /**
     * A renames the capsule in hand with the label screen, then drops it.
     */
    private void labelScenario() {
        if (a) {
            scenario.run("sneak", () -> KeyMapping.set(mc().options.keyShift.getDefaultKey(), true))
                    .sleep(5)
                    .run("sneak + right click", () -> {
                        mark("label");
                        rightClick();
                    })
                    .await("label screen", WAIT, () -> mc().gui.screen() instanceof LabelGui)
                    .run("timing", () -> {
                        time("A: sneak + right click → label screen", "label");
                        KeyMapping.set(mc().options.keyShift.getDefaultKey(), false);
                        scenario.check("the label screen opens on sneak + right click", true, "");
                    })
                    .sleep(5);
            // the server watches for the label from now on
            request("label", "awaitLabel Alice " + LABEL.replace(' ', '_'));
            for (int i = 0; i < LABEL.length(); i++) {
                char c = LABEL.charAt(i);
                boolean last = i == LABEL.length() - 1;
                scenario.run("type " + c, () -> {
                    mc().gui.screen().charTyped(new CharacterEvent(c));
                    // the label is sent to the server with each character
                    if (last) MultiplayerBus.post("A-label-typed", "");
                }).sleep(1);
            }
            scenario.run("screenshot", () -> screenshot("label-gui"))
                    .sleep(2)
                    .run("enter", () -> mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_RETURN, 0, 0)))
                    .await("closed", WAIT, () -> mc().gui.screen() == null);
            scenario.await("label on the server", WAIT, () -> answered("label"))
                    .run("timing", () -> time("A: label typed → label on the server", "A-label-typed", MultiplayerBus.event("label").time()))
                    .await("own capsule renamed", WAIT, () -> LABEL.equals(label(mc().player.getMainHandItem())))
                    .run("timing", () -> time("A: label typed → own capsule renamed", "A-label-typed"))
                    .await("B saw the label", WAIT_PEER, peer("B-saw-label"))
                    .run("drop", () -> {
                        MultiplayerBus.post("A-drop", "");
                        KeyMapping.click(mc().options.keyDrop.getDefaultKey());
                    });
            request("dropped", "awaitDroppedLabel " + LABEL.replace(' ', '_'));
            scenario.await("B saw the dropped capsule", WAIT_PEER, peer("B-saw-dropped"));
        } else {
            scenario.await("A typed the label", WAIT_PEER, peer("A-label-typed"))
                    .await("A's capsule renamed in A's hand", WAIT, () -> remotePlayer(ALICE) != null && LABEL.equals(label(remotePlayer(ALICE).getMainHandItem())))
                    .run("timing", () -> {
                        time("B: A's label typed → A's capsule renamed in A's hand", "A-label-typed");
                        scenario.check("B sees the label A gave the capsule in A's hand", true, LABEL);
                        MultiplayerBus.post("B-saw-label", "");
                    })
                    .await("A drops it", WAIT_PEER, peer("A-drop"))
                    .await("the dropped capsule has the label", WAIT, () -> capsuleEntityNear(remotePlayerPos(ALICE), 16, s -> LABEL.equals(label(s))) != null)
                    .run("timing", () -> {
                        time("B: A drops the capsule → dropped capsule with its label visible", "A-drop");
                        scenario.check("B sees the label of the capsule A dropped", true, LABEL);
                    })
                    .sleep(10)
                    .run("screenshot", () -> screenshot("label-dropped"))
                    .run("done", () -> MultiplayerBus.post("B-saw-dropped", ""));
        }
        scenario.await("dropped capsule on the server", WAIT, () -> ok("dropped") != null);
    }

    // ---- claim scenario: A owns a claim, B is a stranger, then a member, then a stranger again; capture bases fire while
    // the player who placed them is offline

    private Map<String, BlockPos> claimPositions = new HashMap<>();

    private void claimScenario(String mod, int index) {
        String c = "claim-" + mod;
        if (a) {
            request(c, "claimSetup " + mod + " " + index);
        }
        scenario.await(c + " ready", WAIT_PEER, () -> {
            MultiplayerBus.Event setup = ok(c);
            if (setup == null) return false;
            String[] v = setup.values();
            claimPositions = new HashMap<>();
            for (int i = 5; i + 3 < v.length; i += 4) {
                claimPositions.put(v[i], new BlockPos(Integer.parseInt(v[i + 1]), Integer.parseInt(v[i + 2]), Integer.parseInt(v[i + 3])));
            }
            return true;
        });
        if (a) {
            // the owner places a capture base inside the claim
            placeBase(c + "-Y", "Y");
            scenario.run("check", () -> scenario.check(mod + ": the owner places a capture base in the claim", "Alice".equals(MultiplayerBus.event(c + "-Y").values()[0]),
                    "placed by " + MultiplayerBus.event(c + "-Y").values()[0]));
            requestAndWait(c + "-houseY", () -> "buildHouse " + pos("Y"));
            scenario.run("ready", () -> MultiplayerBus.post("A-" + c + "-base", ""))
                    .await("B's captures", WAIT_PEER, peer("B-" + c + "-captures"));
            // the capture bases fire while the player who placed them is offline
            request(c + "-awaitBobOffline", "awaitOffline Bob");
            scenario.await("B left", WAIT_PEER, () -> ok(c + "-awaitBobOffline") != null);
            watch("Alice", "W");
            fire(mod, c + "-fireV", "V", true, "a member's capture base inside the claim, the member offline");
            requestAndWait(c + "-strangerAgain", "claimMember " + mod + " Bob false");
            fire(mod, c + "-fireW", "W", false, "a stranger's capture base deploying into the claim, the stranger offline");
            scenario.await("B is back", WAIT_PEER, peer("B-" + c + "-back"));
            leave("leave");
            scenario.run("left", () -> MultiplayerBus.post("A-" + c + "-left", ""))
                    .await("the owner's base fired", WAIT_PEER, () -> MultiplayerBus.event(c + "-fireY") != null);
            join("join again");
            scenario.run("back", () -> MultiplayerBus.post("A-" + c + "-back", ""));
            requestAndWait(c + "-cleanup", "claimCleanup " + mod);
            scenario.await("B is done with the claim", WAIT_PEER, peer("B-" + c + "-done"));
        } else {
            scenario.await("A's base", WAIT_PEER, peer("A-" + c + "-base"));
            // a stranger's capture inside the claim is refused
            throwAt(c + "-strangerInside", "Y");
            checkThrow(mod, c + "-strangerInside", false, "a stranger's capture inside the claim is refused");
            // a stranger places a capture base outside the claim and captures there
            placeBase(c + "-Z", "Z");
            requestAndWait(c + "-houseZ", () -> "buildHouse " + pos("Z"));
            throwAt(c + "-strangerOutside", "Z");
            checkThrow(mod, c + "-strangerOutside", true, "a stranger's capture outside the claim is allowed");
            // a member places a capture base inside the claim and captures there
            requestAndWait(c + "-member", "claimMember " + mod + " Bob true");
            placeBase(c + "-V", "V");
            scenario.run("check", () -> scenario.check(mod + ": a member places a capture base in the claim", "Bob".equals(MultiplayerBus.event(c + "-V").values()[0]),
                    "placed by " + MultiplayerBus.event(c + "-V").values()[0]));
            throwAt(c + "-memberInside", "Y");
            checkThrow(mod, c + "-memberInside", true, "a member's capture inside the claim is allowed");
            // a capture base just outside the claim, whose deploy reaches into it
            placeBase(c + "-W", "W");
            requestAndWait(c + "-loadV", () -> "loadBase " + pos("V"));
            requestAndWait(c + "-loadW", () -> "loadBase " + pos("W"));
            requestAndWait(c + "-loadY", () -> "loadBase " + pos("Y"));
            scenario.run("captures done", () -> MultiplayerBus.post("B-" + c + "-captures", ""));
            leave("leave");
            scenario.await("the stranger's base fired", WAIT_PEER, () -> MultiplayerBus.event(c + "-fireW") != null);
            join("join again");
            scenario.run("back", () -> MultiplayerBus.post("B-" + c + "-back", ""));
            request(c + "-awaitAliceOffline", "awaitOffline Alice");
            scenario.await("A left", WAIT_PEER, () -> ok(c + "-awaitAliceOffline") != null);
            watch("Bob", "Y");
            fire(mod, c + "-fireY", "Y", true, "the owner's capture base inside the claim, the owner offline");
            scenario.await("A is back", WAIT_PEER, peer("A-" + c + "-back"))
                    .run("done", () -> MultiplayerBus.post("B-" + c + "-done", ""));
        }
    }

    private String pos(String name) {
        BlockPos pos = claimPositions.get(name);
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /**
     * Places a capture base at the claim position name, from the ground next to it, as a player does.
     */
    private void placeBase(String id, String name) {
        scenario.run(id + " stand next to " + name, () -> {
            BlockPos p = claimPositions.get(name);
            MultiplayerBus.request(id + "-give", "giveBases " + me + " 0 4");
            MultiplayerBus.request(id + "-aim", "aim " + me + " " + (p.getX() + 0.5) + " " + p.getY() + " " + (p.getZ() - 0.7)
                    + " " + (p.getX() + 0.5) + " " + p.getY() + " " + (p.getZ() + 0.5) + " false");
        });
        scenario.await(id + " aimed", WAIT, () -> ok(id + "-aim") != null && ok(id + "-give") != null)
                .run("select the capture base", () -> select(0))
                .sleep(30)
                .run("place " + name, this::rightClick)
                .run("ask", () -> MultiplayerBus.request(id, "awaitBase " + pos(name)))
                .await(id + " placed", WAIT, () -> answered(id))
                // out of the way of the capsules thrown at the base, which the player would pick up
                .run("step back", () -> {
                    BlockPos p = claimPositions.get(name);
                    MultiplayerBus.request(id + "-back", "tp " + me + " " + (p.getX() + 0.5) + " " + (p.getY() + 4) + " " + (p.getZ() - 9.5) + " 0 20 true");
                })
                .await(id + " stepped back", WAIT, () -> answered(id + "-back"));
    }

    /**
     * Throws a new empty capsule at the house over the claim position name, from outside the claim: Open Parties and
     * Claims keeps strangers from using items in a claimed chunk, so a stranger standing there could not even activate
     * the capsule.
     */
    private void throwAt(String id, String name) {
        scenario.run(id + " prepare", () -> {
                    BlockPos p = claimPositions.get(name);
                    MultiplayerBus.request(id + "-clear", "clearCapsules");
                    MultiplayerBus.request(id + "-give", "giveEmpty " + me + " 1 3");
                    MultiplayerBus.request(id + "-aim", "aim " + me + " " + (p.getX() + 0.5) + " " + (p.getY() + 3) + " " + (p.getZ() - 6.5)
                            + " " + (p.getX() + 0.5) + " " + (p.getY() + 2) + " " + (p.getZ() + 0.5) + " true");
                })
                .await(id + " aimed", WAIT, () -> ok(id + "-aim") != null && ok(id + "-give") != null)
                .run("select the empty capsule", () -> select(1))
                .await("in hand", WAIT, () -> mainHandIs(CapsuleState.EMPTY))
                .sleep(30)
                .run("activate", this::rightClick)
                .await("activated", WAIT, () -> mainHandIs(CapsuleState.EMPTY_ACTIVATED))
                .sleep(5)
                .run("throw", () -> {
                    MultiplayerBus.post(ROLE + "-" + id, "");
                    rightClick();
                })
                .run("ask", () -> MultiplayerBus.request(id, "awaitThrowResult " + pos(name)));
    }

    /**
     * A refused capture leaves the house and the armor stand in it (the capsule is linked to what it could take:
     * nothing); an allowed one takes both.
     */
    private void checkThrow(String mod, String id, boolean captured, String what) {
        scenario.await(id + " result", WAIT, () -> answered(id))
                .run("check", () -> {
                    MultiplayerBus.Event result = MultiplayerBus.event(id);
                    boolean house = result.result().contains("minecraft:stone_bricks");
                    boolean stand = result.result().contains("armorStands=1");
                    scenario.check(mod + ": " + what, captured ? !house && !stand : house && stand,
                            (house ? "house still there" : "house captured") + ", " + (stand ? "armor stand still there" : "armor stand captured")
                                    + ", the capsule is " + result.values()[0]);
                });
        awaitBlocksMatchSince(id, me + ": " + mod + ", " + what + ": the blocks are the same as on the server", false);
        scenario.run("screenshot", () -> screenshot(id));
    }

    private void watch(String player, String name) {
        scenario.run("watch " + name, () -> {
                    BlockPos p = claimPositions.get(name);
                    MultiplayerBus.request("watch-" + player + "-" + name + "-" + p.getX(), "aim " + player + " " + (p.getX() + 0.5) + " " + (p.getY() + 5) + " " + (p.getZ() - 8.5)
                            + " " + (p.getX() + 0.5) + " " + (p.getY() + 1) + " " + (p.getZ() + 0.5) + " true");
                })
                .sleep(40);
    }

    /**
     * Fires the capture base at the claim position name, its placer offline, and checks whether it deployed.
     */
    private void fire(String mod, String id, String name, boolean deploys, String what) {
        scenario.run("fire " + name, () -> {
                    mark(id);
                    MultiplayerBus.request(id, "fire " + pos(name));
                })
                .await(id + " result", WAIT, () -> answered(id))
                .run("check", () -> {
                    MultiplayerBus.Event fired = MultiplayerBus.event(id);
                    String[] v = fired.values();
                    String result = v[0];
                    boolean placerOffline = Arrays.asList(v).contains("placerOnline=false");
                    scenario.check(mod + ": " + what + (deploys ? " deploys" : " is refused"),
                            placerOffline && result.equals(deploys ? "deployed" : "refused"), String.join(" ", v));
                });
        // a refused base is answered once it had the time to fire: only a deploy is timed
        awaitBlocksMatchSince(id, me + ": " + mod + ", capture base " + name + " powered → blocks as on the server", deploys);
        scenario.sleep(5).run("screenshot", () -> screenshot(id));
    }

    // ---- helpers

    private BooleanSupplier peer(String event) {
        String other = a ? "B" : "A";
        return () -> {
            if (MultiplayerBus.event(other + "-aborted") != null) throw new IllegalStateException("the other client failed");
            return MultiplayerBus.event(event) != null;
        };
    }

    /**
     * Asks the server: the command is made when the step runs, with the values known then (ground).
     */
    private void request(String id, Supplier<String> command) {
        scenario.run("ask " + id, () -> MultiplayerBus.request(id, command.get()));
    }

    private void request(String id, String command) {
        request(id, () -> command);
    }

    private void requestAndWait(String id, Supplier<String> command) {
        request(id, command);
        scenario.await(id, WAIT, () -> answered(id));
    }

    private void requestAndWait(String id, String command) {
        requestAndWait(id, () -> command);
    }

    /**
     * Whether the server answered the request id, failing the step if it answered fail.
     */
    private static boolean answered(String id) {
        MultiplayerBus.Event event = MultiplayerBus.event(id);
        if (event == null) return false;
        if (!event.ok()) throw new IllegalStateException("the server could not " + id + ": " + event.result());
        return true;
    }

    @Nullable
    private static MultiplayerBus.Event ok(String id) {
        return answered(id) ? MultiplayerBus.event(id) : null;
    }

    /**
     * Waits until the blocks of the snapshot the server answered to the request id are the same on this client, and
     * times it from the event since.
     */
    private void awaitBlocksMatch(String id, String since, String timing) {
        int[] differing = {-1};
        scenario.await(id + " on the server", WAIT, () -> answered(id))
                .await(timing, WAIT, () -> (differing[0] = differingBlocks(MultiplayerBus.event(id).result())) == 0)
                .run("timing", () -> time(timing, since));
    }

    /**
     * Waits until the blocks of the snapshot the server answered to the request id, which this client marked when it
     * asked, are the same on this client; checks it, and times it when timed (a capture attempt is answered once the
     * capsule lies still: that time would mostly be waiting).
     */
    private void awaitBlocksMatchSince(String id, String what, boolean timed) {
        scenario.await(what, WAIT, () -> differingBlocks(MultiplayerBus.event(id).result()) == 0)
                .run("check", () -> {
                    if (timed) time(what, id);
                    scenario.check(what, true, "");
                });
    }

    /**
     * The blocks of a server snapshot (MultiplayerServer.snapshot, after its first line) that differ on this client.
     */
    private static int differingBlocks(String result) {
        List<String> lines = result.lines().toList();
        int box = 0;
        while (!lines.get(box).startsWith("box ")) box++;
        int[] v = Arrays.stream(lines.get(box).substring(4).split(" ")).mapToInt(Integer::parseInt).toArray();
        int i = box + 1, differing = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(v[0], v[1], v[2]), new BlockPos(v[3], v[4], v[5]))) {
            if (!MultiplayerServer.describe(mc().level.getBlockState(pos)).equals(lines.get(i++))) differing++;
        }
        return differing;
    }

    private void mark(String name) {
        marks.put(name, System.currentTimeMillis());
    }

    private void time(String label, String since) {
        time(label, since, System.currentTimeMillis());
    }

    /**
     * Records the time from a mark of this client, or else an event of the bus, to now (to the client tick that
     * saw it, so with up to 50 ms more).
     */
    private void time(String label, String since, long now) {
        Long start = marks.get(since);
        if (start == null) start = MultiplayerBus.event(since).time();
        scenario.results.add("TIME " + label + ": " + (now - start) + " ms");
    }

    private BlockPos marker() {
        return new BlockPos(0, ground, 4);
    }

    @Nullable
    private static BlockEntityCapture base(BlockPos pos) {
        return mc().level.getBlockEntity(pos) instanceof BlockEntityCapture base ? base : null;
    }

    /**
     * Where the deploy preview of the capsule in hand is drawn at that partial tick (CapsulePreviewHandler), as the
     * origin of the deployed blocks.
     */
    @Nullable
    private static BlockPos previewOrigin(float partialTick) {
        ItemStack held = mc().player.getMainHandItem();
        int size = CapsuleItem.getSize(held);
        BlockHitResult hit = Spacial.clientRayTracePreview(mc().player, partialTick, size);
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) return null;
        int extend = (size - 1) / 2;
        return Spacial.getDeployPosition(mc().level, hit).offset(-extend, (int) (0.01 + CapsuleItem.getYOffset(held)), -extend);
    }

    @Nullable
    private static AbstractClientPlayer remotePlayer(String name) {
        return mc().level.players().stream().filter(p -> p.getGameProfile().name().equals(name)).findFirst().orElse(null);
    }

    private static BlockPos remotePlayerPos(String name) {
        AbstractClientPlayer player = remotePlayer(name);
        return player == null ? mc().player.blockPosition() : player.blockPosition();
    }

    private static boolean remoteHandIs(String name, CapsuleState state) {
        AbstractClientPlayer player = remotePlayer(name);
        return player != null && player.getMainHandItem().getItem() instanceof CapsuleItem && CapsuleItem.hasState(player.getMainHandItem(), state);
    }

    @Nullable
    private static ItemEntity capsuleEntityNear(BlockPos pos, int range, Predicate<ItemStack> predicate) {
        for (Entity entity : mc().level.entitiesForRendering()) {
            if (entity instanceof ItemEntity item && item.getItem().getItem() instanceof CapsuleItem && predicate.test(item.getItem())
                    && item.blockPosition().closerThan(pos, range)) {
                return item;
            }
        }
        return null;
    }

    @Nullable
    private static String label(ItemStack stack) {
        return stack.getItem() instanceof CapsuleItem && NBTHelper.hasTag(stack) ? NBTHelper.getOrCreateTag(stack).getStringOr("label", "") : null;
    }

    private static int slotOf(CapsuleState state) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc().player.getInventory().getItem(i);
            if (stack.getItem() instanceof CapsuleItem && CapsuleItem.hasState(stack, state)) return i;
        }
        return -1;
    }

    private static boolean mainHandIs(CapsuleState state) {
        return ClientSmokeTest.mainHandIs(state);
    }

    private static void select(int slot) {
        ClientSmokeTest.select(slot);
    }

    private void rightClick() {
        KeyMapping.click(mc().options.keyUse.getDefaultKey());
    }

    private static Path outputDir() {
        return mc().gameDirectory.toPath().resolve(Screenshot.SCREENSHOT_DIR).resolve("capsule-multiplayer");
    }

    private void screenshot(String name) {
        String file = String.format("%s-%02d-%s.png", ROLE.toLowerCase(), ++screenshots, name);
        pendingScreenshots.incrementAndGet();
        Screenshot.takeScreenshot(mc().gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(outputDir().resolve(file));
            } catch (IOException e) {
                scenario.check(file + " saved", false, e.toString());
            } finally {
                pendingScreenshots.decrementAndGet();
            }
        });
    }

    private void writeReport() {
        List<String> lines = new ArrayList<>(scenario.results);
        lines.add("RESULT " + (scenario.failed() ? "FAIL" : "PASS"));
        try {
            Files.createDirectories(outputDir());
            Files.write(outputDir().resolve("report.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("Could not write the multiplayer report", e);
        }
        LOGGER.info("Multiplayer test, client {}:\n{}", ROLE, String.join("\n", lines));
    }
}
