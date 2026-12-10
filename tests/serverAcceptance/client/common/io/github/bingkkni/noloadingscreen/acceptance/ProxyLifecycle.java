package io.github.bingkkni.noloadingscreen.acceptance;

import io.github.bingkkni.noloadingscreen.core.*;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import org.lwjgl.glfw.GLFW;
import static io.github.bingkkni.noloadingscreen.acceptance.Lifecycle.*;

/** Real proxy transfers; state changes come only from server traffic and user input. */
public final class ProxyLifecycle {
    private static final java.util.Set<String> failures = new java.util.LinkedHashSet<>();
    private static void expect(boolean value, String message) throws IOException {
        if (value) return;
        String failure = stage + ": " + message;
        if (failures.add(failure)) {
            Files.writeString(Path.of("failures.tsv"), System.nanoTime() + "\t" + failure + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            System.err.println("[proxy-acceptance] FAILED " + failure);
        }
    }
    private static long entered = System.nanoTime();
    private static int frames, connectionCount, retainedFrames, hudFrames, worldRenders, hudRenders;
    private static String renderFailure;
    public static void rendered(boolean hud) {
        Minecraft client = Minecraft.getInstance();
        if (Boolean.getBoolean("nls.proxy.enabled") && stage.startsWith("PROXY_TO_")
                && PlaceholderWorld.active() && client.level == oldLevel) {
            if (!hud) { worldRenders++; return; }
            hudRenders++;
            retainedFrames++;
            // The retained scene is bound only while rendering, then vanilla's references are restored.
            try {
                check(skin.equals(client.player.getSkin()), "retained player skin changed");
                check(client.options.keyUp.isDown(), "held input lost in retained view");
                check(containsComponent(client.gui.getChat(), "NLS_MP_CHAT_KEEP"), "retained chat missing");
                check(containsComponent(client.gui, "NLS_MP_TITLE_KEEP"), "retained title missing");
                hudFrames++;
            } catch (Throwable failure) { renderFailure = failure.toString(); }
        }
    }
    private static boolean nested, released, vanillaScreen;
    private static String backend = "a", destination;
    private static Object oldLevel, skin;
    private static double x, z;
    private static int movement;
    private static String control(String endpoint, String command) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", Integer.getInteger("nls." + endpoint + ".ctrlPort"))) {
            socket.setSoTimeout(16000);
            new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true).println(command);
            String result = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            check(result != null && result.startsWith("OK"), endpoint + " " + command + " -> " + result);
            evidence(endpoint + " " + command + " -> " + result);
            return result;
        }
    }
    private static String player(Minecraft client) { return client.getUser().getName(); }
    private static void evidence(String line) throws IOException {
        Files.writeString(Path.of("transfers.tsv"), System.nanoTime() + "\t" + stage + "\t" + line + "\n",
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
    private static void enter(String next) throws IOException {
        evidence("ENTER " + next);
        stage = next; entered = System.nanoTime(); frames = 0;
    }
    private static void identity(Minecraft client) throws Exception {
        expect(control("proxy", "STATUS " + player(client)).equals("OK " + backend), "proxy backend identity");
        String[] state = control("backend." + backend, "IDENTITY " + player(client)).split(" ");
        expect(state[1].equals(backend), "dedicated server identity");
        expect(state[2].equals(client.player.getUUID().toString()), "backend player UUID");
        expect(Math.abs(Double.parseDouble(state[3]) - client.player.getX()) < 2
            && Math.abs(Double.parseDouble(state[4]) - client.player.getY()) < 2
            && Math.abs(Double.parseDouble(state[5]) - client.player.getZ()) < 2, "backend position differs from actual client");
        evidence("CLIENT_POSITION " + client.player.position());
    }
    private static void transfer(Minecraft client, String target, String next) throws Exception {
        identity(client);
        destination = target; oldLevel = client.level; skin = client.player.getSkin();
        connectionCount = PacketObserver.channels.get(); retainedFrames = hudFrames = worldRenders = hudRenders = 0;
        released = vanillaScreen = false; renderFailure = null;
        control("backend." + target, "HOLD_NEXT");
        ProxyInput.forward(client, true);
        enter(next);
        control("proxy", "SWITCH " + player(client) + " " + target);
    }
    private static boolean observeTransfer(Minecraft client, boolean enabled) throws Exception {
        expect(PacketObserver.channels.get() == connectionCount, "backend transfer opened a new client channel");
        boolean loadingScreen = client.screen instanceof ServerReconfigScreen || client.screen instanceof LevelLoadingScreen;
        if (enabled) {
            expect(!loadingScreen, "Load New World on exposed vanilla transition");
            expect(renderFailure == null, "retained render continuity: " + renderFailure);
        } else if (loadingScreen) {
            expect(!PlaceholderWorld.active(), "Load New World off activated placeholder");
            vanillaScreen = true;
        }
        if (!released && frames > 45 && frames % 15 == 0
                && control("backend." + destination, "HOLD_STATUS").equals("OK HELD")) {
            evidence("TRANSITION retainedFrames=" + retainedFrames + " hudFrames=" + hudFrames
                + " worldRenders=" + worldRenders + " hudRenders=" + hudRenders + " vanilla=" + vanillaScreen
                + " earlyMovement=" + PacketObserver.earlyMovement + " screen=" + client.screen);
            if (enabled) expect(retainedFrames > 0 && hudFrames > 0 && worldRenders > 0 && hudRenders > 0,
                "old world/HUD never rendered during real transfer; see transfers.tsv");
            else expect(vanillaScreen, "vanilla transition was never observed");
            Platform.capture(client, stage);
            control("backend." + destination, "RELEASE"); released = true;
        }
        if (!released || !ready(client) || client.level == oldLevel) return false;
        backend = destination;
        identity(client);
        evidence("DESTINATION_READY nativeForward=" + GLFW.glfwGetKey(Platform.window(client), GLFW.GLFW_KEY_W)
            + " mappedForward=" + client.options.keyUp.isDown());
        if (enabled) {
            expect(client.options.keyUp.isDown(), "held input lost when destination became playable");
            expect(containsComponent(client.gui.getChat(), "NLS_MP_CHAT_KEEP"), "chat lost after backend transfer");
        }
        ProxyInput.forward(client, false);
        expect(!client.options.keyUp.isDown(), "input release stuck after transfer");
        expect(skin.equals(client.player.getSkin()), "skin changed after backend transfer");
        evidence("TRANSFER_COMPLETE channels=" + PacketObserver.channels + " closed=" + PacketObserver.closedChannels);
        return true;
    }
    public static void frame(Minecraft client) throws Exception {
        if (nested || stage.equals("DONE")) return;
        check(System.nanoTime() - entered < 90_000_000_000L, "proxy stage timeout");
        check(PacketObserver.failure == null, "packet evidence: " + PacketObserver.failure);
        if (client.getOverlay() != null) return;
        nested = true;
        try {
            frames++;
            switch (stage) {
                case "BOOT" -> {
                    if (!(client.screen instanceof TitleScreen)) return;
                    verifyArtifact();
                    NoLoadingScreenConfig.get().enabled = true;
                    NoLoadingScreenConfig.get().joinServer = true;
                    NoLoadingScreenConfig.get().loadNewWorld = true;
                    connect(client); enter("PROXY_JOIN");
                }
                case "PROXY_JOIN" -> {
                    if (!ready(client)) return;
                    expect(!client.isLocalServer(), "expected dedicated server");
                    identity(client);
                    control("backend.a", "SETUP_HUD " + player(client)); enter("PROXY_HUD");
                }
                case "PROXY_HUD", "PROXY_HUD_RETURN" -> {
                    if (!containsComponent(client.gui, "NLS_MP_TITLE_KEEP")) return;
                    transfer(client, backend.equals("a") ? "b" : "a", backend.equals("a") ? "PROXY_TO_B_ON" : "PROXY_TO_A_ON");
                }
                case "PROXY_TO_B_ON" -> {
                    if (!observeTransfer(client, true)) return;
                    control("backend.b", "SETUP_HUD " + player(client)); enter("PROXY_HUD_RETURN");
                }
                case "PROXY_TO_A_ON" -> {
                    if (!observeTransfer(client, true)) return;
                    NoLoadingScreenConfig.get().loadNewWorld = false;
                    transfer(client, "b", "PROXY_TO_B_OFF");
                }
                case "PROXY_TO_B_OFF" -> {
                    if (!observeTransfer(client, false)) return;
                    transfer(client, "a", "PROXY_TO_A_OFF");
                }
                case "PROXY_TO_A_OFF" -> {
                    if (!observeTransfer(client, false)) return;
                    NoLoadingScreenConfig.get().loadNewWorld = true;
                    // A is the only initial route, so a kick here cannot fall back to another backend.
                    control("backend.a", "KICK " + player(client)); enter("PROXY_KICK");
                }
                case "PROXY_KICK" -> {
                    if (!(client.screen instanceof DisconnectedScreen)) return;
                    expect(client.level == null && !PlaceholderWorld.active(), "kick cleanup");
                    expect(client.screen.getNarrationMessage().getString().contains("NLS_KICK_REASON_OK"), "backend kick reason lost");
                    control("backend.a", "HOLD_NEXT"); connect(client); enter("PROXY_CANCEL_CONFIG");
                }
                case "PROXY_CANCEL_CONFIG" -> {
                    if (frames % 15 != 0 || !control("backend.a", "HOLD_STATUS").equals("OK HELD")) return;
                    expect(PlaceholderWorld.active(), "held login placeholder missing");
                    key(client, GLFW.GLFW_KEY_ESCAPE, true); key(client, GLFW.GLFW_KEY_ESCAPE, false);
                    enter("PROXY_CANCEL_BUTTON");
                }
                case "PROXY_CANCEL_BUTTON" -> {
                    if (frames < 3) return;
                    check(client.screen != null, "cancel UI missing; dependent cancellation cannot continue");
                    clickDisconnect(client); enter("PROXY_CANCELLED");
                }
                case "PROXY_CANCELLED" -> {
                    if (!(client.screen instanceof TitleScreen)) return;
                    expect(client.level == null && !PlaceholderWorld.active(), "cancel cleanup");
                    control("backend.a", "RELEASE"); connect(client); backend = "a"; enter("PROXY_RECONNECT");
                }
                case "PROXY_RECONNECT" -> {
                    if (!ready(client)) return;
                    identity(client); x = client.player.getX(); z = client.player.getZ(); movement = PacketObserver.movement.get();
                    ProxyInput.forward(client, true); enter("PROXY_INPUT");
                }
                case "PROXY_INPUT" -> {
                    if (frames < 90) return;
                    ProxyInput.forward(client, false);
                    expect(Math.hypot(client.player.getX() - x, client.player.getZ() - z) > .1, "real player failed to move");
                    expect(PacketObserver.movement.get() > movement, "no actual movement packets");
                    identity(client);
                    expect(PacketObserver.channels.get() == 3, "expected initial, cancelled and reconnected proxy channels");
                    expect(PacketObserver.closedChannels.get() == 2, "kick/cancel channels remain open");
                    expect(PacketObserver.acknowledgements.get() >= 4, "teleport acknowledgements missing");
                    expect(PacketObserver.earlyMovement.get() == 0, "movement (all subtypes) sent during placeholder: " + PacketObserver.earlyMovement);
                    Files.writeString(Path.of("assertions.txt"), (failures.isEmpty() ? "PASS" : "FAIL") + "\n" + String.join("\n", failures) + "\n");
                    if (failures.isEmpty()) Files.writeString(Path.of("result.txt"), "PASS PROXY A-B-A ON / A-B-A OFF / KICK / CANCEL / RECONNECT\nchannels="
                        + PacketObserver.channels + "\nclosed=" + PacketObserver.closedChannels + "\nearlyMovement=" + PacketObserver.earlyMovement + "\n");
                    enter("DONE"); client.stop();
                }
                default -> throw new AssertionError(stage);
            }
        } finally { nested = false; }
    }
}
