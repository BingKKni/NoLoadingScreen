package io.github.bingkkni.noloadingscreen.mpserver;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Local TCP control hub for driving deterministic multiplayer transitions on a live DedicatedServer. */
public final class ServerSocketHub {
	private static boolean started;
	private static ServerSocket serverSocket;
	private static final Queue<Runnable> tasks = new ConcurrentLinkedQueue<Runnable>();

	private ServerSocketHub() {}

	public static void tick(final MinecraftServer server, final BiFunction<MinecraftServer, String, String> handler) {
		if (!started) {
			started = true;
			int port = Integer.getInteger("nls.server.ctrlPort", 0).intValue();
			if (port > 0) {
				startListener(port, handler);
			}
		}
		Runnable r;
		while ((r = tasks.poll()) != null) {
			r.run();
		}
	}

	private static void startListener(final int port, final BiFunction<MinecraftServer, String, String> handler) {
		try {
			serverSocket = new ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"));
			Thread thread = new Thread(() -> {
				while (!serverSocket.isClosed()) {
					try (Socket client = serverSocket.accept()) {
						BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
						PrintWriter out = new PrintWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8), true);
						String line = in.readLine();
						if (line == null) continue;
						CompletableFuture<String> future = new CompletableFuture<String>();
						tasks.add(() -> {
							try {
								String reply = ServerControlDispatch.handleOnTick(line.trim(), handler);
								System.out.println("[server-acceptance] " + line.trim() + " -> " + reply);
								future.complete(reply);
							} catch (Throwable t) {
								t.printStackTrace();
								future.complete("ERR " + t.getClass().getSimpleName() + ": " + t.getMessage());
							}
						});
						String reply = future.get(15, TimeUnit.SECONDS);
						out.println(reply);
					} catch (Exception ignored) {
					}
				}
			}, "NlsMpServerControl");
			thread.setDaemon(true);
			thread.start();
			System.out.println("[nls-mpserver] Listening on 127.0.0.1:" + port);
		} catch (Exception e) {
			throw new RuntimeException("Failed starting NlsMpServerControl on port " + port, e);
		}
	}

	public static ServerLevel resolveDimension(final MinecraftServer server, final String dimName) {
		if ("nether".equalsIgnoreCase(dimName)) return server.getLevel(Level.NETHER);
		if ("end".equalsIgnoreCase(dimName)) return server.getLevel(Level.END);
		return server.getLevel(Level.OVERWORLD);
	}

	public static void prepareSafePlatform(final ServerLevel level) {
		if (level.dimension() == Level.END) {
			level.setDragonFight(null);
		}
		for (int dx = 2; dx <= 14; dx++) {
			for (int dz = 2; dz <= 14; dz++) {
				level.setBlockAndUpdate(new BlockPos(dx, 79, dz), Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(dx, 80, dz), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(dx, 81, dz), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(new BlockPos(dx, 82, dz), Blocks.AIR.defaultBlockState());
			}
		}
	}

}
