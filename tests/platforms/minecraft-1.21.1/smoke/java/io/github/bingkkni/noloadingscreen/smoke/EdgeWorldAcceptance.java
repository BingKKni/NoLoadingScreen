package io.github.bingkkni.noloadingscreen.smoke;

import com.google.gson.GsonBuilder;
import io.github.bingkkni.noloadingscreen.core.*;
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.worldselection.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;

/** Batched real-world edge lifecycle, driven through normal client/server APIs. */
public final class EdgeWorldAcceptance {
    public static final BlockPos MARKER = new BlockPos(56, 79, 8);
    public static volatile String scenario = "void";
    private static final String FAILURE_REASON = "NLS_EDGE_EXPECTED_SERVER_FAILURE";
    private static final List<String> ALL = List.of("void", "slow", "spawn-shift", "cancel-active", "failure-reentry", "cancel-preparing");
    private static final List<Map<String, Object>> results = new ArrayList<>();
    private static final List<Integer> stages = new ArrayList<>();
    private static final List<String> assertions = new ArrayList<>();
    private static final List<Map<String, Object>> sessions = new ArrayList<>();
    private static List<String> cases;
    private static String phase = "BOOT", folder;
    private static int index, holdFrames, readyFrames;
    private static boolean nested, recording, reentry, cancelled, preparingSeen, teleportRequested, teleportObserved;
    private static long entered = System.nanoTime();
    private static LevelChunk admittedChunk;
    private static Object admittedState;
    private static int admittedFarCount;
    private static String observationFailure;
    private static boolean completed, caseFailed;

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void enter(String next) {
        System.out.println("[edge-gpu] " + scenario + " " + phase + " -> " + next);
        phase = next; entered = System.nanoTime(); readyFrames = 0;
    }
    private static Object field(String name) throws Exception {
        Field field = ImmersiveLoading.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }
    private static ImmersiveChunkQueue<?, ?> queue() throws Exception { return (ImmersiveChunkQueue<?, ?>) field("chunks"); }

    public static void transition(ImmersiveStage next) {
        if (!recording) return;
        if (next.order() != stages.size() + 1) observationFailure = "Stage order " + stages + " -> " + next;
        stages.add(next.order());
        System.out.println("[edge-gpu] " + scenario + " transition=" + next.order() + " reentry=" + reentry);
    }
    public static void completed() { if (recording) completed = true; }

    /** Observe actual admission before requesting an authoritative server teleport. */
    public static void admitted() {
        if (!recording || reentry || !scenario.equals("spawn-shift") || teleportRequested) return;
        Minecraft client = Minecraft.getInstance();
        if (ImmersiveLoading.stage() != ImmersiveStage.STAGE_5_FAR_CHUNKS || client.level == null
            || !client.level.getBlockState(MARKER).is(Blocks.STONE)) return;
        try {
            admittedChunk = client.level.getChunkSource().getChunk(3, 0, ChunkStatus.FULL, false);
            admittedState = queue().get(3L);
            admittedFarCount = (Integer) field("farChunksLoaded");
            check(admittedChunk != null && admittedState != null, "Missing admitted marker state");
            teleportRequested = true;
            client.getSingleplayerServer().submit(() -> {
                var player = client.getSingleplayerServer().getPlayerList().getPlayer(client.player.getUUID());
                player.teleportTo(player.serverLevel(), 24.5, 80.0, 8.5, 0, 0);
            }).get(5, TimeUnit.SECONDS);
        } catch (Exception | AssertionError failure) { observationFailure = failure.toString(); }
    }

    public static void positioned() {
        if (!recording || !teleportRequested || teleportObserved) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || Math.abs(client.player.getX() - 24.5) > 0.01) return;
        try {
            check(ImmersiveLoading.active(), "Spawn shift arrived after immersive completion");
            check(client.level.getChunkSource().getChunk(3, 0, ChunkStatus.FULL, false) == admittedChunk,
                "Authoritative teleport replaced the already admitted chunk");
            check(queue().get(3L) == admittedState && client.level.getBlockState(MARKER).is(Blocks.STONE),
                "Spawn shift lost admitted terrain/queue generation");
            check((Integer) field("farChunksLoaded") >= admittedFarCount, "Spawn shift reset admission counters");
            teleportObserved = true;
            assertions.add("real server teleport during immersive retained admitted chunk identity, block and queue generation");
        } catch (Exception | AssertionError failure) { observationFailure = failure.toString(); }
    }

    private static void verifyArtifact() throws Exception {
        check(Runtime.version().feature() == 21, "Java 21 required");
        Path artifact = Path.of(NoLoadingScreen.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(artifact)));
        check(hash.equals(System.getProperty("nls.edge.sha256")), "Runtime release hash mismatch");
        Files.writeString(Path.of("artifact.txt"), artifact + "\nSHA256=" + hash + "\nJava=" + Runtime.version() + "\n");
    }

    private static boolean ready(Minecraft client) {
        return client.level != null && client.player != null && !PlaceholderWorld.active() && !ImmersiveLoading.active()
            && !NoLoadingScreenConfig.transitionActive() && ClientReadiness.loaded(client.player) && client.screen == null;
    }

    private static boolean press(List<? extends GuiEventListener> listeners, String translation) {
        String label = Component.translatable(translation).getString();
        for (GuiEventListener listener : List.copyOf(listeners)) {
            if (listener instanceof AbstractButton button && button.active && button.getMessage().getString().equals(label)) {
                button.onPress(); return true;
            }
            if (listener instanceof ContainerEventHandler container && press(container.children(), translation)) return true;
        }
        return false;
    }

    private static void observePreparation(Minecraft client) {
        if (!scenario.equals("cancel-preparing") || reentry || cancelled || !recording) return;
        if (NoLoadingScreen.preparingResources()) {
            preparingSeen = true;
            cancelled = true;
            assertions.add("normal client disconnect requested during actual resource preparation");
            disconnect(client);
            enter("PREPARATION_CANCELLED");
        }
    }

    private static void begin(boolean again) {
        reentry = again;
        stages.clear(); completed = false; observationFailure = null;
        holdFrames = readyFrames = 0;
        recording = true;
        EdgeNetworkFixture.arm(!again && Set.of("slow", "cancel-active", "failure-reentry").contains(scenario));
    }

    private static void reopen(Minecraft client, boolean again) {
        begin(again);
        enter("WORLD");
        client.createWorldOpenFlows().openWorld(folder, () -> {
            if (!scenario.equals("cancel-preparing")) observationFailure = "Unexpected world-open cancellation";
        });
    }

    private static void clean(Minecraft client) throws Exception {
        check(!ImmersiveLoading.active() && !PlaceholderWorld.active(), "Retained immersive/placeholder scene ownership");
        check(!SavingWorldView.pending() && !SavingWorldView.saving(), "Retained save scene ownership");
        check(!NoLoadingScreenConfig.transitionActive() && NoLoadingScreenConfig.effective() == NoLoadingScreenConfig.get(),
            "Retained transition or saving settings snapshot");
        check(queue().chunks().isEmpty(), "Retained chunk generations");
        Field updates = ImmersiveChunkQueue.class.getDeclaredField("updates");
        updates.setAccessible(true);
        check(((Collection<?>) updates.get(queue())).isEmpty(), "Retained dependent chunk updates");
        for (String name : List.of("deferredEntityIds", "deferredEntityAndParticlePackets", "stage7DirtySections"))
            check(((Collection<?>) field(name)).isEmpty(), "Retained " + name);
        check(client.level == null && client.player == null, "Retained real client level/player");
        check(NoLoadingScreenConfig.get().enabled && NoLoadingScreenConfig.get().immersiveMode,
            "Edge fixture or cleanup disabled NLS immersive mode");
        assertions.add("disconnect cleared queues, transition settings and world/save scene ownership");
    }

    private static void disconnect(Minecraft client) {
        recording = false;
        if (client.level != null) client.level.disconnect();
        client.disconnect(new TitleScreen());
        client.setScreen(new TitleScreen());
    }

    private static void verifyArrival(Minecraft client) throws Exception {
        check(stages.equals(List.of(1, 2, 3, 4, 5, 6, 7)) && completed, "Incomplete genuine stage lifecycle: " + stages);
        check(EdgeNetworkFixture.earlyMovement.get() == 0, "Movement/input crossed transport during immersive: " + EdgeNetworkFixture.earlyMovement);
        check(client.player.getAbilities().flying, "Void player must remain safely flying");
        double expectedX = scenario.equals("spawn-shift") && !reentry ? 24.5 : 8.5;
        check(Math.abs(client.player.getX() - expectedX) < 0.1 && Math.abs(client.player.getY() - 80) < 0.1
            && Math.abs(client.player.getZ() - 8.5) < 0.1, "Wrong authoritative spawn: " + client.player.position());
        int emptyChunks = 0;
        if (scenario.equals("void") || scenario.equals("slow")) for (int z = -3; z <= 3; z++) for (int x = -3; x <= 3; x++) {
            LevelChunk chunk = client.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            check(chunk != null, "Void first far ring missing chunk " + x + "," + z);
            for (var section : chunk.getSections()) check(section.hasOnlyAir(), "Void terrain was not empty at " + x + "," + z);
            emptyChunks++;
        }
        assertions.add("seven actual stages completed; safe flying spawn " + expectedX + ",80,8.5");
        if (emptyChunks > 0) assertions.add(emptyChunks + " actual chunks including the entire first far ring contain only air");
        assertions.add("no movement/input on actual outbound transport while immersive; Java 1.21.1 has no separate player-loaded packet");
        if (!reentry && scenario.equals("slow")) {
            check(holdFrames >= 60 && EdgeNetworkFixture.held.get() > 0 && EdgeNetworkFixture.pendingCount() == 0,
                "Slow transport did not hold and release real world data");
            assertions.add("test-owned transport held real chunk/batch/light packets for at least 60 rendered frames without early readiness");
        }
        if (!reentry && scenario.equals("spawn-shift")) check(teleportRequested && teleportObserved, "No authoritative position change observed during immersive admission");
    }

    private static void captureSession(String outcome) {
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("reentry", reentry); session.put("outcome", outcome);
        session.put("stages", List.copyOf(stages));
        session.put("heldPackets", EdgeNetworkFixture.held.get());
        session.put("earlyMovement", EdgeNetworkFixture.earlyMovement.get());
        session.put("serverPositionPackets", EdgeNetworkFixture.teleports.get());
        sessions.add(session);
        check(EdgeNetworkFixture.earlyMovement.get() == 0, "Early movement before " + outcome);
    }

    private static void record(boolean passed, String failure) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", scenario); result.put("passed", passed); result.put("assertions", List.copyOf(assertions));
        result.put("stages", List.copyOf(stages)); result.put("failure", failure);
        result.put("sessions", List.copyOf(sessions));
        result.put("heldPackets", EdgeNetworkFixture.held.get()); result.put("earlyMovement", EdgeNetworkFixture.earlyMovement.get());
        result.put("serverPositionPackets", EdgeNetworkFixture.teleports.get()); result.put("preparingFrameObserved", preparingSeen);
        results.add(result);
        persist(false);
    }

    private static void persist(boolean finished) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("finished", finished); result.put("passed", finished && results.stream().allMatch(r -> Boolean.TRUE.equals(r.get("passed"))));
        result.put("cases", results); result.put("java", Runtime.version().toString());
        result.put("channelsOpened", EdgeNetworkFixture.channelsOpened.get()); result.put("channelsClosed", EdgeNetworkFixture.channelsClosed.get());
        Files.writeString(Path.of("edge-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
    }

    public static void afterFrame(Minecraft client) throws Exception {
        if (phase.equals("DONE")) return;
        try { observePreparation(client); }
        catch (Exception | AssertionError failure) { observationFailure = "Preparation disconnect: " + failure; }
        if (nested || LoadingWaitLoop.active() || client.getOverlay() != null) return;
        nested = true;
        try {
            check(System.nanoTime() - entered < 90_000_000_000L, "Scenario phase timeout " + phase);
            check(observationFailure == null, observationFailure);
            if (recording && ImmersiveLoading.active() && client.player != null && !PlaceholderWorld.active())
                check(!ClientReadiness.loaded(client.player), "Client reported loaded during immersive " + ImmersiveLoading.stage());
            switch (phase) {
                case "BOOT" -> {
                    if (!(client.screen instanceof TitleScreen)) return;
                    verifyArtifact();
                    String selected = System.getProperty("nls.edge.scenario", "all");
                    cases = selected.equals("all") ? ALL : selected.equals("void") ? List.of("void") : List.of("void", selected);
                    var config = NoLoadingScreenConfig.get();
                    config.enabled = config.loadWorld = config.saveWorld = config.immersiveMode = true;
                    config.save();
                    client.options.renderDistance().set(4);
                    enter("CREATE"); CreateWorldScreen.openFresh(client, client.screen);
                }
                case "CREATE" -> {
                    if (!(client.screen instanceof CreateWorldScreen screen)) return;
                    var ui = screen.getUiState();
                    ui.setName("NLS Edge Void"); ui.setSeed("314159265"); ui.setGenerateStructures(false);
                    ui.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
                    ui.updateDimensions((registries, dimensions) -> dimensions.replaceOverworldGenerator(registries,
                        new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(),
                            registries.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS), List.of()))));
                    folder = ui.getTargetFolder(); begin(false); enter("WORLD");
                    check(press(screen.children(), "selectWorld.create"), "Missing real create-world button");
                }
                case "WORLD" -> {
                    if (!reentry && EdgeNetworkFixture.pendingCount() > 0) {
                        check(ImmersiveLoading.active(), "Slow/cancel/failure world completed before delayed chunk data");
                        holdFrames++;
                        if (scenario.equals("slow") && holdFrames == 60) EdgeNetworkFixture.release();
                        if (scenario.equals("cancel-active") && holdFrames == 15) {
                            assertions.add("normal client disconnect while immersive active with real pending transport data");
                            captureSession("cancelled while immersive active");
                            cancelled = true; disconnect(client); enter("CLEAN_REENTRY"); return;
                        }
                        if (scenario.equals("failure-reentry") && holdFrames == 15) {
                            client.getSingleplayerServer().execute(() -> client.getSingleplayerServer().getPlayerList().getPlayers()
                                .forEach(player -> player.connection.disconnect(Component.literal(FAILURE_REASON))));
                            enter("EXPECTED_FAILURE"); return;
                        }
                    }
                    if (!ready(client) || ++readyFrames < 15) return;
                    check(!scenario.equals("cancel-preparing") || reentry,
                        "Missing seam: resource preparation ended before the owned-window cancel UI could be exercised; observed=" + preparingSeen);
                    verifyArrival(client);
                    captureSession("arrival completed");
                    if (reentry) assertions.add("fresh immersive reopen after cancellation/failure completed at authoritative spawn");
                    disconnect(client); clean(client);
                    record(true, null); enter("NEXT");
                }
                case "EXPECTED_FAILURE" -> {
                    if (!(client.screen instanceof DisconnectedScreen screen)) return;
                    check(screen.getNarrationMessage().getString().contains(FAILURE_REASON), "Expected real server failure reason was not shown");
                    assertions.add("genuine server disconnect error reached DisconnectedScreen with exact expected reason");
                    captureSession("expected server failure");
                    recording = false; client.setScreen(new TitleScreen()); enter("CLEAN_REENTRY");
                }
                case "PREPARATION_CANCELLED" -> {
                    check(client.getSingleplayerServer() == null,
                        "Resource preparation continued into a real integrated server after normal disconnect");
                    if (++readyFrames < 20) return;
                    captureSession("cancelled during resource preparation");
                    enter("CLEAN_REENTRY");
                }
                case "RECOVER_PREPARATION" -> {
                    // The failed cancellation left vanilla's open continuation alive.
                    // Let that real arrival finish before using normal disconnect for recovery.
                    if (!ready(client)) return;
                    disconnect(client);
                    clean(client);
                    enter("NEXT");
                }
                case "CLEAN_REENTRY" -> {
                    if (LoadingWaitLoop.active() || client.getSingleplayerServer() != null
                        || EdgeNetworkFixture.channelsOpened.get() != EdgeNetworkFixture.channelsClosed.get()) return;
                    clean(client);
                    check(EdgeNetworkFixture.pendingCount() == 0, "Test transport retained cancelled packets");
                    reopen(client, true);
                }
                case "NEXT" -> {
                    if (LoadingWaitLoop.active() || client.getSingleplayerServer() != null
                        || EdgeNetworkFixture.channelsOpened.get() != EdgeNetworkFixture.channelsClosed.get()) return;
                    clean(client);
                    if (++index >= cases.size()) {
                        check(EdgeNetworkFixture.channelsOpened.get() == EdgeNetworkFixture.channelsClosed.get(), "Fixture channels remain open");
                        persist(true); enter("DONE"); client.stop(); return;
                    }
                    scenario = cases.get(index); assertions.clear(); sessions.clear(); preparingSeen = cancelled = teleportRequested = teleportObserved = caseFailed = false;
                    admittedChunk = null; admittedState = null;
                    reopen(client, false);
                }
                default -> throw new AssertionError(phase);
            }
        } catch (Exception | AssertionError failure) {
            if (caseFailed || phase.equals("BOOT") || phase.equals("CREATE") || phase.equals("NEXT")) {
                results.add(Map.of("scenario", scenario, "passed", false, "failure", "Suite cannot safely continue: " + failure));
                persist(false); enter("DONE"); throw failure;
            }
            caseFailed = true;
            System.err.println("[edge-gpu] FAILED " + scenario + ": " + failure);
            record(false, failure.toString());
            observationFailure = null; EdgeNetworkFixture.release();
            if (scenario.equals("cancel-preparing") && cancelled) {
                recording = false;
                enter("RECOVER_PREPARATION");
            } else {
                disconnect(client); enter("NEXT");
            }
        } finally { nested = false; }
    }
}
