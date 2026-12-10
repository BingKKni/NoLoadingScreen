package io.github.bingkkni.noloadingscreen.acceptance;

import io.github.bingkkni.noloadingscreen.core.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.*;

public final class Lifecycle {
    public static volatile String stage = "BOOT";
    private static long entered = System.nanoTime();
    private static boolean nested, sawTransition;
    private static int frames;
    private static Object firstLevel, skin;
    private static double startX, startZ;
    private static int beforeMovement;
    static void check(boolean value, String message) { if (!value) throw new AssertionError(stage + ": " + message); }
    private static void enter(String next) {
        System.out.println("[server-acceptance] " + stage + " -> " + next);
        stage = next; entered = System.nanoTime(); frames = 0; sawTransition = false;
    }
    private static String control(String command) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", Integer.getInteger("nls.server.ctrlPort"))) {
            socket.setSoTimeout(16000);
            new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true).println(command);
            String result = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            check(result != null && result.startsWith("OK"), "server command " + command + ": " + result);
            return result;
        }
    }
    private static void command(Minecraft client, String operation) throws Exception {
        String[] words = operation.split(" ", 2);
        control(words[0] + " " + client.getUser().getName() + (words.length == 1 ? "" : " " + words[1]));
    }
    static void connect(Minecraft client) {
        int port = Integer.getInteger("nls.server.port");
        ConnectScreen.startConnecting(new TitleScreen(), client, new ServerAddress("127.0.0.1", port),
            new ServerData("Acceptance", "127.0.0.1:" + port, ServerData.Type.OTHER), false, null);
    }
    static boolean ready(Minecraft client) {
        return client.level != null && client.player != null && !PlaceholderWorld.active()
            && !NoLoadingScreenConfig.transitionActive()
            && client.level.getChunkSource().hasChunk(client.player.getBlockX() >> 4, client.player.getBlockZ() >> 4)
            && client.player.tickCount > 15 && client.screen == null;
    }
    static void key(Minecraft client, int key, boolean down) {
        long window = Platform.window(client);
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(window, null);
        try { callback.invoke(window, key, GLFW.glfwGetKeyScancode(key), down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0); }
        finally { GLFW.glfwSetKeyCallback(window, callback); }
    }
    static void verifyArtifact() throws Exception {
        check(Runtime.version().feature() == 21, "client must run on Java 21");
        Path expected = Path.of(System.getProperty("nls.acceptance.artifact")).toRealPath();
        Path actual = ModList.get().getModFileById("noloadingscreen").getFile().getFilePath().toRealPath();
        check(Files.isSameFile(expected, actual), "loaded mod path " + actual + " != " + expected);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(actual)));
        check(hash.equals(System.getProperty("nls.acceptance.sha256")), "loaded artifact hash");
        String entry = "io/github/bingkkni/noloadingscreen/core/NoLoadingScreen.class";
        try (ZipFile jar = new ZipFile(actual.toFile()); InputStream resource = NoLoadingScreen.class.getResourceAsStream("/" + entry)) {
            check(Arrays.equals(jar.getInputStream(jar.getEntry(entry)).readAllBytes(), resource.readAllBytes()), "runtime class resource comes from release");
        }
        Files.writeString(Path.of("artifact.txt"), actual + "\nSHA256=" + hash + "\nJava=" + Runtime.version() + "\n");
        System.out.println("[server-acceptance] ARTIFACT " + actual + " SHA256=" + hash);
    }
    static void clickDisconnect(Minecraft client) {
        List<AbstractWidget> widgets = new ArrayList<>();
        collect(client.screen.children(), widgets);
        String label = Component.translatable("menu.disconnect").getString();
        AbstractWidget button = widgets.stream().filter(w -> w.active && w.getMessage().getString().equals(label)).findFirst().orElseThrow();
        double scale = client.getWindow().getGuiScale();
        long window = Platform.window(client);
        GLFWCursorPosCallback cursor = GLFW.glfwSetCursorPosCallback(window, null);
        GLFWMouseButtonCallback mouse = GLFW.glfwSetMouseButtonCallback(window, null);
        try {
            cursor.invoke(window, (button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale);
            mouse.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0);
            mouse.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0);
        } finally {
            GLFW.glfwSetCursorPosCallback(window, cursor); GLFW.glfwSetMouseButtonCallback(window, mouse);
        }
    }
    private static void collect(List<? extends GuiEventListener> listeners, List<AbstractWidget> out) {
        for (var listener : listeners) {
            if (listener instanceof AbstractWidget widget) out.add(widget);
            if (listener instanceof ContainerEventHandler container) collect(container.children(), out);
        }
    }
    static boolean containsComponent(Object owner, String needle) throws Exception {
        for (var field : owner.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            Object value = field.get(owner);
            if (value instanceof Component c && c.getString().contains(needle)) return true;
            if (value instanceof List<?> list) for (Object item : list)
                if (item != null && item.toString().contains(needle)) return true;
        }
        return false;
    }
    private static void continuity(Minecraft client) throws Exception {
        check(skin.equals(client.player.getSkin()), "skin changed across dimension");
        check(containsComponent(client.gui.getChat(), "NLS_MP_CHAT_KEEP"), "chat not retained");
        check(containsComponent(client.gui, "NLS_MP_TITLE_KEEP"), "title not retained");
    }
    public static void frame(Minecraft client) throws Exception {
        if (Boolean.getBoolean("nls.proxy.enabled")) { ProxyLifecycle.frame(client); return; }
        if (nested || stage.equals("DONE")) return;
        check(System.nanoTime() - entered < 90_000_000_000L, "stage timeout");
        check(PacketObserver.failure == null, "packet evidence write failed: " + PacketObserver.failure);
        if (client.getOverlay() != null) return;
        nested = true;
        try {
            frames++;
            switch (stage) {
                case "BOOT" -> {
                    if (!(client.screen instanceof TitleScreen)) return;
                    verifyArtifact();
                    NoLoadingScreenConfig.get().enabled = true;
                    NoLoadingScreenConfig.get().joinServer = false;
                    NoLoadingScreenConfig.get().loadNewWorld = true;
                    connect(client);
                    check(client.screen instanceof ConnectScreen && !PlaceholderWorld.active(), "join off must keep vanilla connect screen");
                    enter("JOIN_OFF");
                }
                case "JOIN_OFF" -> {
                    check(!PlaceholderWorld.active(), "join off activated placeholder");
                    if (!ready(client)) return;
                    check(!client.isLocalServer(), "expected remote dedicated server");
                    firstLevel = client.level;
                    command(client, "KICK"); enter("KICK_OFF");
                }
                case "KICK_OFF" -> {
                    if (!(client.screen instanceof DisconnectedScreen)) return;
                    check(client.level == null && !PlaceholderWorld.active(), "kick cleanup");
                    NoLoadingScreenConfig.get().joinServer = true;
                    connect(client);
                    check(PlaceholderWorld.active() || NoLoadingScreen.hidesConnectScreen(client.screen), "join on must suppress connection screen");
                    key(client, GLFW.GLFW_KEY_W, true);
                    enter("JOIN_ON");
                }
                case "JOIN_ON" -> {
                    if (!ready(client)) return;
                    check(client.level != firstLevel, "reused stale world");
                    key(client, GLFW.GLFW_KEY_W, false);
                    check(!client.options.keyUp.isDown(), "held loading input stuck after release");
                    skin = client.player.getSkin();
                    command(client, "SETUP_HUD"); enter("HUD");
                }
                case "HUD" -> {
                    if (!containsComponent(client.gui, "NLS_MP_TITLE_KEEP") || !containsComponent(client.gui.getChat(), "NLS_MP_CHAT_KEEP")) return;
                    key(client, GLFW.GLFW_KEY_W, true);
                    command(client, "DIM nether"); enter("NETHER");
                }
                case "NETHER", "END" -> {
                    check(!(client.screen instanceof LevelLoadingScreen), "transfer on displayed loading screen");
                    if (!ready(client) || client.level.dimension() != (stage.equals("NETHER") ? Level.NETHER : Level.END)) return;
                    continuity(client);
                    check(client.options.keyUp.isDown(), "held movement key lost during dimension transfer");
                    if (stage.equals("NETHER")) { command(client, "DIM end"); enter("END"); }
                    else {
                        key(client, GLFW.GLFW_KEY_W, false);
                        command(client, "RECONFIGURE"); enter("RECONFIGURE_ON");
                    }
                }
                case "RECONFIGURE_ON" -> {
                    if (PlaceholderWorld.active() && NoLoadingScreen.canRevealConfigScreen()) {
                        check(!(client.screen instanceof ServerReconfigScreen), "reconfiguration on screen"); sawTransition = true;
                    }
                    if (!sawTransition || !ready(client)) return;
                    check(containsComponent(client.gui.getChat(), "NLS_MP_CHAT_KEEP"), "chat lost during reconfiguration");
                    NoLoadingScreenConfig.get().loadNewWorld = false;
                    command(client, "RECONFIGURE"); enter("RECONFIGURE_OFF");
                }
                case "RECONFIGURE_OFF" -> {
                    if (client.screen instanceof ServerReconfigScreen) { check(!PlaceholderWorld.active(), "reconfiguration off retained placeholder"); sawTransition = true; }
                    if (!sawTransition || !ready(client)) return;
                    NoLoadingScreenConfig.get().loadNewWorld = true;
                    command(client, "KICK"); enter("KICK_ON");
                }
                case "KICK_ON" -> {
                    if (!(client.screen instanceof DisconnectedScreen)) return;
                    check(client.level == null && !PlaceholderWorld.active(), "server kick cleanup");
                    check(client.screen.getNarrationMessage().getString().contains("NLS_KICK_REASON_OK"), "real server kick reason missing");
                    control("HOLD_NEXT"); connect(client); enter("CANCEL_CONFIG");
                }
                case "CANCEL_CONFIG" -> {
                    if (frames % 15 != 0 || !control("HOLD_STATUS").equals("OK HELD")) return;
                    check(PlaceholderWorld.active(), "held real configuration needs loading placeholder");
                    key(client, GLFW.GLFW_KEY_ESCAPE, true); key(client, GLFW.GLFW_KEY_ESCAPE, false);
                    enter("CANCEL_BUTTON");
                }
                case "CANCEL_BUTTON" -> {
                    if (frames < 3) return;
                    check(client.screen != null, "Escape did not open cancel UI");
                    clickDisconnect(client); enter("CANCELLED");
                }
                case "CANCELLED" -> {
                    if (!(client.screen instanceof TitleScreen)) return;
                    check(client.level == null && !PlaceholderWorld.active(), "cancel cleanup");
                    control("RELEASE"); connect(client); enter("RECONNECT");
                }
                case "RECONNECT" -> {
                    if (!ready(client)) return;
                    startX = client.player.getX(); startZ = client.player.getZ();
                    beforeMovement = PacketObserver.movement.get();
                    key(client, GLFW.GLFW_KEY_W, true); enter("HELD_INPUT");
                }
                case "HELD_INPUT" -> {
                    if (frames < 90) return;
                    key(client, GLFW.GLFW_KEY_W, false);
                    check(Math.hypot(client.player.getX() - startX, client.player.getZ() - startZ) > 0.1, "held forward did not move actual player");
                    check(PacketObserver.movement.get() > beforeMovement, "no actual movement packets after release");
                    check(PacketObserver.channels.get() >= 4, "connections not observed from channel activation");
                    check(PacketObserver.closedChannels.get() == PacketObserver.channels.get() - 1,
                        "kicked or cancelled connections remain open");
                    check(PacketObserver.acknowledgements.get() >= 4, "teleport acknowledgement semantics lost");
                    check(PacketObserver.earlyMovement.get() == 0, "movement (including PosRot) sent while placeholder active: " + PacketObserver.earlyMovement);
                    Files.writeString(Path.of("result.txt"), "PASS\nchannels=" + PacketObserver.channels + "\nclosedChannels=" + PacketObserver.closedChannels + "\nmovement=" + PacketObserver.movement + "\nteleportAcknowledgements=" + PacketObserver.acknowledgements + "\nearlyMovement=" + PacketObserver.earlyMovement + "\n");
                    enter("DONE"); System.out.println("SERVER_ACCEPTANCE PASSED"); client.stop();
                }
                default -> throw new AssertionError(stage);
            }
        } finally { nested = false; }
    }
}
