package io.github.bingkkni.noloadingscreen.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** Loopback test controller. All transfers use Velocity's public connection API. */
public final class ProxyControl {
    private final ProxyServer proxy;
    private final AtomicInteger transfers = new AtomicInteger();
    @Inject public ProxyControl(ProxyServer proxy) { this.proxy = proxy; }
    @Subscribe public void connected(ServerConnectedEvent event) {
        System.out.println("[proxy-acceptance] CONNECTED " + event.getPlayer().getUsername() + " "
            + event.getServer().getServerInfo().getName() + " event=" + transfers.incrementAndGet());
    }
    @Subscribe public void disconnected(DisconnectEvent event) {
        System.out.println("[proxy-acceptance] DISCONNECTED " + event.getPlayer().getUsername());
    }
    @Subscribe public void initialize(ProxyInitializeEvent event) throws IOException {
        ServerSocket listener = new ServerSocket(Integer.getInteger("nls.proxy.ctrlPort"), 16, InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(() -> {
            while (!listener.isClosed()) {
                try (Socket socket = listener.accept()) {
                    socket.setSoTimeout(5000);
                    var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    var out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                    String line = in.readLine();
                    if (line == null) continue;
                    String reply;
                    try { reply = execute(line); }
                    catch (Exception error) { reply = "ERR " + error; }
                    System.out.println("[proxy-acceptance] " + line + " -> " + reply);
                    out.println(reply);
                } catch (IOException error) { error.printStackTrace(); }
            }
        }, "NlsProxyControl");
        thread.setDaemon(true);
        thread.start();
    }
    private String execute(String line) {
        String[] words = line.split(" ");
        if (words[0].equals("PING")) return "OK READY";
        if (words[0].equals("STOP")) { proxy.shutdown(); return "OK STOPPING"; }
        var player = proxy.getPlayer(words[1]).orElseThrow();
        if (words[0].equals("STATUS")) return "OK " + player.getCurrentServer().orElseThrow().getServerInfo().getName();
        if (words[0].equals("SWITCH")) {
            var destination = proxy.getServer(words[2]).orElseThrow();
            player.createConnectionRequest(destination).connect().whenComplete((result, error) ->
                System.out.println("[proxy-acceptance] TRANSFER_RESULT " + words[2] + " "
                    + (error == null ? result.getStatus() : error)));
            return "OK REQUESTED " + words[2];
        }
        return "ERR UNKNOWN";
    }
}
