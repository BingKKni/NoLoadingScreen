package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.util.thread.BlockableEventLoop;

/** Executes transformed packet/task queues and verifies dynamic FPS budgeting & frame-boundary isolation. */
final class LoadingWorkVerification {
	private static int assertions;

	static void run() throws ReflectiveOperationException {
		Minecraft previous = Minecraft.getInstance();
		Minecraft minecraft = previous;
		if (minecraft == null) {
			minecraft = allocate(Minecraft.class);
			set(Minecraft.class, null, "instance", minecraft);
			set(Minecraft.class, minecraft, "options", allocate(Options.class));
		}
		try {
			set(Minecraft.class, minecraft, "gameThread", Thread.currentThread());
			NoLoadingScreen.onDisconnected();
			verifyBootScreenTick();
			verifyPackets(minecraft);
			verifyDynamicFrameBudget(minecraft);
			verifyTasks(minecraft);
			SectionRoutingVerification.run();
			verifyScopeAndViewDistance(minecraft);
			System.out.println("LoadingWorkVerification: " + assertions + " assertions passed (FIFO budgets, dynamic FPS & frame-boundary isolation, managed waits, view distance).");
		} finally {
			if (previous == null) set(Minecraft.class, null, "instance", null);
		}
	}

	private static void verifyBootScreenTick() throws ReflectiveOperationException {
		Minecraft client = allocate(Minecraft.class);
		set(Minecraft.class, client, "gui", allocate(Gui.class));
		LevelLoadingScreen loading = allocate(LevelLoadingScreen.class);
		loading.width = 320;
		loading.height = 240;
		PauseScreen pause = allocate(PauseScreen.class);
		LoadingWaitLoop.begin();
		try {
			LoadingWaitLoop.beginScreenTick(client, loading);
			check(ClientUi.screen(client) == loading, "Tick callbacks see the vanilla local loading screen");
			LoadingWaitLoop.endScreenTick(client);
			check(ClientUi.screen(client) == null, "Wait frames and input see the masked screen");

			LoadingWaitLoop.beginScreenTick(client, loading);
			ClientUi.setTickScreen(client, pause);
			LoadingWaitLoop.endScreenTick(client);
			check(ClientUi.screen(client) == pause, "Tick cleanup preserves a callback replacement");
			LoadingWaitLoop.beginScreenTick(client, loading);
			check(ClientUi.screen(client) == pause, "The next tick leaves an open local screen alone");
		} finally {
			LoadingWaitLoop.endScreenTick(client);
			LoadingWaitLoop.end();
		}
	}

	private static void verifyPackets(final Minecraft minecraft) throws ReflectiveOperationException {
		PacketProcessor processor = new PacketProcessor(Thread.currentThread());
		set(Minecraft.class, minecraft, "packetProcessor", processor);
		set(NoLoadingScreen.class, null, "phase", JoinPhase.WAITING_WORLD);
		Listener listener = new Listener();
		List<Integer> handled = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			int id = i;
			processor.scheduleIfPossible(listener, new WorkPacket(() -> {
				handled.add(id);
				expireDrain(LoadingWork.PACKETS);
			}));
		}
		for (int i = 0; i < 5; i++) {
			processor.processQueuedPackets();
			check(handled.size() == i + 1 && handled.get(i) == i, "Slow packets yield after one complete handler, without loss or reordering");
		}
		processor.processQueuedPackets();
		check(handled.size() == 5, "Draining an empty queue does not repeat packets");

		NoLoadingScreenConfig.get().enabled = false;
		for (int i = 0; i < 3; i++) {
			processor.scheduleIfPossible(listener, new WorkPacket(() -> {
				handled.add(5);
				expireDrain(LoadingWork.PACKETS);
			}));
		}
		processor.processQueuedPackets();
		check(handled.size() == 8, "Disabled mod drains the entire vanilla queue");
		NoLoadingScreenConfig.get().enabled = true;

		set(NoLoadingScreen.class, null, "phase", JoinPhase.NONE);
		processor.scheduleIfPossible(listener, new WorkPacket(() -> {
			try { set(NoLoadingScreen.class, null, "phase", JoinPhase.RECEIVING_CHUNKS); }
			catch (ReflectiveOperationException e) { throw new AssertionError(e); }
			expireDrain(LoadingWork.PACKETS);
		}));
		processor.scheduleIfPossible(listener, new WorkPacket(() -> handled.add(6)));
		processor.processQueuedPackets();
		check(handled.size() == 8, "A login starting inside the drain activates the budget before the following packet");
		processor.processQueuedPackets();
		check(handled.size() == 9, "Deferred post-login packet runs on the next frame");

		processor.scheduleIfPossible(listener, new WorkPacket(() -> { throw new IllegalStateException("packet test"); }));
		processor.processQueuedPackets();
		check(listener.errors == 1, "Vanilla listener error handling is retained");
		listener.accepting = false;
		processor.scheduleIfPossible(listener, new WorkPacket(() -> { throw new AssertionError("Disconnected packet executed"); }));
		processor.processQueuedPackets();
		listener.accepting = true;

		PacketProcessor server = new PacketProcessor(Thread.currentThread());
		AtomicInteger serverPackets = new AtomicInteger();
		for (int i = 0; i < 3; i++) {
			server.scheduleIfPossible(listener, new WorkPacket(() -> {
				serverPackets.incrementAndGet();
				expireDrain(LoadingWork.PACKETS);
			}));
		}
		server.processQueuedPackets();
		check(serverPackets.get() == 3, "Other processors, including integrated-server processors, are not budgeted");
		processor.close();
		processor.processQueuedPackets();
		NoLoadingScreen.onDisconnected();
	}

	private static void verifyDynamicFrameBudget(final Minecraft minecraft) throws ReflectiveOperationException {
		// Low capped FPS lends idle headroom to packet draining; uncapped FPS keeps base 8ms budget.
		LoadingWork.reset();
		LoadingWork.worldArriving();
		Method budgetMethod = LoadingWork.class.getDeclaredMethod("framePacketBudget", long.class);
		budgetMethod.setAccessible(true);

		// Frame 1: establish frame start, settle with 10 FPS cap (100ms frame target) and tiny non-drain work
		long t0 = System.nanoTime();
		budgetMethod.invoke(null, t0);
		LoadingWork.frameLimit(10);
		long cappedBudget = (long) budgetMethod.invoke(null, System.nanoTime());
		check(cappedBudget > 8_000_000L, "Low capped FPS expands packet budget using idle frame headroom");

		// Frame boundary reset check: calling frameLimit again without a new frameStart must not bleed previous drain
		set(LoadingWork.class, null, "framePacketDrain", 50_000_000L);
		set(LoadingWork.class, null, "frameTaskDrain", 50_000_000L);
		LoadingWork.frameLimit(60);
		check((long) get(LoadingWork.class, null, "framePacketDrain") == 0L
			&& (long) get(LoadingWork.class, null, "frameTaskDrain") == 0L
			&& (long) get(LoadingWork.class, null, "frameStart") == 0L,
			"Frame boundary clears per-frame drain counters and resets frameStart");

		// High/VSync restOfFrame >= frame interval falls back to base 8ms budget (never over-allocates)
		set(LoadingWork.class, null, "frameNanos", 16_666_666L);
		set(LoadingWork.class, null, "restOfFrame", 15_000_000L);
		long vsyncBudget = (long) budgetMethod.invoke(null, System.nanoTime());
		check(vsyncBudget == 8_000_000L, "VSync/heavy non-drain frame keeps base 8ms budget");

		// Unlimited FPS always uses base 8ms budget
		LoadingWork.frameLimit(Options.UNLIMITED_FRAMERATE_CUTOFF);
		long uncappedBudget = (long) budgetMethod.invoke(null, System.nanoTime());
		check(uncappedBudget == 8_000_000L, "Uncapped FPS keeps base 8ms packet budget");
		LoadingWork.reset();
	}

	private static void verifyTasks(final Minecraft minecraft) throws ReflectiveOperationException {
		set(BlockableEventLoop.class, minecraft, "pendingRunnables", new java.util.concurrent.ConcurrentLinkedQueue<Runnable>());
		Method drain = Arrays.stream(Minecraft.class.getDeclaredMethods())
			.filter(m -> m.getName().contains("nls$measureClientTasks")).findFirst().orElseThrow();
		drain.setAccessible(true);
		Method runAll = BlockableEventLoop.class.getDeclaredMethod("runAllTasks");
		runAll.setAccessible(true);
		Operation<Void> original = args -> {
			try { runAll.invoke(minecraft); }
			catch (ReflectiveOperationException e) { throw new AssertionError(e); }
			return null;
		};
		set(NoLoadingScreen.class, null, "phase", JoinPhase.RECEIVING_CHUNKS);
		AtomicInteger completed = new AtomicInteger();
		for (int i = 0; i < 3; i++) {
			minecraft.schedule(() -> {
				completed.incrementAndGet();
				expireDrain(LoadingWork.CLIENT_TASKS);
			});
		}
		for (int i = 0; i < 3; i++) {
			drain.invoke(minecraft, minecraft, original);
			check(completed.get() == i + 1, "Ordinary loading tasks are split across frames");
		}
		minecraft.schedule(() -> {
			expireDrain(LoadingWork.CLIENT_TASKS);
			minecraft.schedule(completed::incrementAndGet);
			minecraft.managedBlock(() -> completed.get() == 4);
		});
		drain.invoke(minecraft, minecraft, original);
		check(completed.get() == 4, "Nested managedBlock bypasses frame budgeting and completes");
		minecraft.schedule(completed::incrementAndGet);
		runAll.invoke(minecraft);
		check(completed.get() == 5, "Unscoped resource/save drains retain original behavior");
		try {
			drain.invoke(minecraft, minecraft, (Operation<Void>) args -> { throw new IllegalStateException("task failure"); });
			throw new AssertionError("Expected task error");
		} catch (java.lang.reflect.InvocationTargetException expected) {
			check(expected.getCause() instanceof IllegalStateException, "Task errors propagate unchanged");
		}
		Field scoped = Minecraft.class.getDeclaredField("nls$drainingTasks");
		scoped.setAccessible(true);
		check(!scoped.getBoolean(minecraft), "Task budgeting scope is cleared even on exceptions");
		NoLoadingScreen.onDisconnected();
	}

	private static void verifyScopeAndViewDistance(final Minecraft minecraft) throws ReflectiveOperationException {
		check(!LoadingWork.active(), "Idle client is not a loading workload");
		LoadingWork.worldArriving();
		check(LoadingWork.active(), "Budget remains active after the early ready gate opens");
		set(LoadingWork.class, null, "settleUntil", System.nanoTime() - 1);
		check(!LoadingWork.active(), "Post-join budget expires without affecting normal gameplay");
		LoadingWork.worldArriving();
		NoLoadingScreen.onDisconnected();
		check(!LoadingWork.active(), "Disconnect clears post-join budgeting");

		Options options = minecraft.options;
		set(Options.class, options, "renderDistance", new OptionInstance<>(
			"test", OptionInstance.noTooltip(), (caption, value) -> caption, new OptionInstance.IntRange(2, 32), 16, value -> {}
		));
		options.setServerRenderDistance(32);
		check(options.getEffectiveRenderDistance() == 16, "Normal render distance unchanged");
		set(PlaceholderWorld.class, null, "installed", true);
		set(PlaceholderWorld.class, null, "synthetic", true);
		check(options.getEffectiveRenderDistance() == 2 && options.renderDistance().get() == 16,
			"Synthetic view limits allocations without changing the saved preference");
		NoLoadingScreenConfig.get().enabled = false;
		check(options.getEffectiveRenderDistance() == 16, "Disabled mod does not constrain the renderer");
		NoLoadingScreenConfig.get().enabled = true;
		set(PlaceholderWorld.class, null, "synthetic", false);
		check(options.getEffectiveRenderDistance() == 16, "Adopted worlds retain their real render distance");
		set(PlaceholderWorld.class, null, "installed", false);
	}

	static void verifyReplayPacketDrain() throws ReflectiveOperationException {
		Minecraft previous = Minecraft.getInstance();
		Minecraft minecraft = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", minecraft);
		set(Minecraft.class, minecraft, "gameThread", Thread.currentThread());
		try (PacketProcessor processor = new PacketProcessor(Thread.currentThread())) {
			set(Minecraft.class, minecraft, "packetProcessor", processor);
			Listener listener = new Listener();
			AtomicInteger handled = new AtomicInteger();
			for (int i = 0; i < 4_096; i++) {
				processor.scheduleIfPossible(listener, new WorkPacket(() -> {
					handled.incrementAndGet();
					expireDrain(LoadingWork.PACKETS);
				}));
			}
			processor.processQueuedPackets();
			check(handled.get() == 4_096, "Replay drains the complete packet queue in one call");
		} finally {
			set(Minecraft.class, null, "instance", previous);
			LoadingWork.PACKETS.end();
		}
	}

	private static void expireDrain(final LoadingWork.Drain drain) {
		try {
			set(LoadingWork.Drain.class, drain, "start", System.nanoTime() - 1_000_000_000L);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static <T> T allocate(final Class<T> type) throws ReflectiveOperationException {
		Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
	}

	private static Object get(final Class<?> type, final Object instance, final String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(instance);
	}

	private static void set(final Class<?> type, final Object instance, final String name, final Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(instance, value);
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}

	private record WorkPacket(Runnable action) implements Packet<Listener> {
		@Override public PacketType<? extends Packet<Listener>> type() { return null; }
		@Override public void handle(final Listener listener) { this.action.run(); }
	}

	private static final class Listener implements PacketListener {
		private boolean accepting = true;
		private int errors;
		@Override public PacketFlow flow() { return PacketFlow.CLIENTBOUND; }
		@Override public ConnectionProtocol protocol() { return ConnectionProtocol.PLAY; }
		@Override public void onDisconnect(final DisconnectionDetails details) {}
		@Override public boolean isAcceptingMessages() { return this.accepting; }
		@Override public void onPacketError(final Packet packet, final Exception failure) { this.errors++; }
	}
}
