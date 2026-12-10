package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.util.thread.BlockableEventLoop;

/** Verifies dynamic FPS frame budgeting, client task splitting, async section routing, and view distance on 1.21.1. */
final class LoadingWorkVerification {
	private static int assertions;

	private LoadingWorkVerification() {}

	static void run() throws ReflectiveOperationException {
		assertions = 0;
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
			verifyDynamicFrameBudget();
			verifyTasks(minecraft);
			verifySectionRouting();
			verifyScopeAndViewDistance(minecraft);
			System.out.println("LoadingWorkVerification: " + assertions + " assertions passed (1.21.1 dynamic FPS budgets, client task splitting, async section routing, view distance).");
		} finally {
			if (previous == null) set(Minecraft.class, null, "instance", null);
		}
	}

	private static void verifyDynamicFrameBudget() throws ReflectiveOperationException {
		LoadingWork.reset();
		LoadingWork.worldArriving();
		Method budgetMethod = LoadingWork.class.getDeclaredMethod("framePacketBudget", long.class);
		budgetMethod.setAccessible(true);

		long t0 = System.nanoTime();
		budgetMethod.invoke(null, t0);
		LoadingWork.frameLimit(10);
		long cappedBudget = (long) budgetMethod.invoke(null, System.nanoTime());
		check(cappedBudget > 8_000_000L, "Low capped FPS expands packet budget using idle frame headroom");

		set(LoadingWork.class, null, "framePacketDrain", 50_000_000L);
		set(LoadingWork.class, null, "frameTaskDrain", 50_000_000L);
		LoadingWork.frameLimit(60);
		check((long) get(LoadingWork.class, null, "framePacketDrain") == 0L
			&& (long) get(LoadingWork.class, null, "frameTaskDrain") == 0L
			&& (long) get(LoadingWork.class, null, "frameStart") == 0L,
			"Frame boundary clears per-frame drain counters");

		LoadingWork.frameLimit(Options.UNLIMITED_FRAMERATE_CUTOFF);
		long uncappedBudget = (long) budgetMethod.invoke(null, System.nanoTime());
		check(uncappedBudget == 8_000_000L, "Uncapped FPS keeps base 8ms budget");
		LoadingWork.reset();
	}

	private static void verifyTasks(final Minecraft minecraft) throws ReflectiveOperationException {
		set(BlockableEventLoop.class, minecraft, "pendingRunnables", new ConcurrentLinkedQueue<Runnable>());
		Method drain = Arrays.stream(Minecraft.class.getDeclaredMethods())
			.filter(m -> m.getName().contains("nls$measureClientTasks")).findFirst().orElseThrow();
		drain.setAccessible(true);
		Method runAll = BlockableEventLoop.class.getDeclaredMethod("runAllTasks");
		runAll.setAccessible(true);
		Operation<Void> original = args -> {
			try {
				runAll.invoke(minecraft);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			return null;
		};
		set(NoLoadingScreen.class, null, "phase", JoinPhase.RECEIVING_CHUNKS);
		AtomicInteger completed = new AtomicInteger();
		for (int i = 0; i < 3; i++) {
			minecraft.tell(() -> {
				completed.incrementAndGet();
				expireDrain(LoadingWork.CLIENT_TASKS);
			});
		}
		for (int i = 0; i < 3; i++) {
			drain.invoke(minecraft, minecraft, original);
			check(completed.get() == i + 1, "Ordinary loading tasks are split across frames");
		}
		minecraft.tell(() -> {
			expireDrain(LoadingWork.CLIENT_TASKS);
			minecraft.tell(completed::incrementAndGet);
			minecraft.managedBlock(() -> completed.get() == 4);
		});
		drain.invoke(minecraft, minecraft, original);
		check(completed.get() == 4, "Nested managedBlock bypasses frame budgeting and completes");
		NoLoadingScreen.onDisconnected();
	}

	private static void verifySectionRouting() throws ReflectiveOperationException {
		LevelRenderer renderer = allocate(LevelRenderer.class);
		TestSection section = allocate(TestSection.class);
		Method route = Arrays.stream(renderer.getClass().getDeclaredMethods())
			.filter(m -> m.getName().contains("nls$compileLoadingTerrainAsync")).findFirst().orElseThrow();
		route.setAccessible(true);
		AtomicInteger synchronous = new AtomicInteger();
		Operation<Void> original = args -> {
			synchronous.incrementAndGet();
			return null;
		};
		LoadingWork.worldArriving();
		route.invoke(renderer, null, section, null, original);
		check(section.asynchronous == 1 && synchronous.get() == 0, "Loading routes sync section rebuilds to async builder");
		LoadingWork.reset();
		route.invoke(renderer, null, section, null, original);
		check(section.asynchronous == 1 && synchronous.get() == 1, "Normal gameplay delegates sync rebuild unchanged");
	}

	private static void verifyScopeAndViewDistance(final Minecraft minecraft) throws ReflectiveOperationException {
		Options options = minecraft.options;
		set(Options.class, options, "renderDistance", new OptionInstance<>(
			"test", OptionInstance.noTooltip(), (caption, value) -> caption, new OptionInstance.IntRange(2, 32), 16, value -> {}
		));
		options.setServerRenderDistance(32);
		check(options.getEffectiveRenderDistance() == 16, "Normal render distance unchanged");
		set(PlaceholderWorld.class, null, "installed", true);
		set(PlaceholderWorld.class, null, "synthetic", true);
		check(options.getEffectiveRenderDistance() == 2 && options.renderDistance().get() == 16,
			"Synthetic view limits allocations without mutating saved preference");
		set(PlaceholderWorld.class, null, "synthetic", false);
		check(options.getEffectiveRenderDistance() == 16, "Adopted worlds retain real render distance");
		set(PlaceholderWorld.class, null, "installed", false);
	}

	private static final class TestSection extends SectionRenderDispatcher.RenderSection {
		private int asynchronous;

		private TestSection(final SectionRenderDispatcher dispatcher) {
			dispatcher.super(0, 0, 0, 0);
		}

		@Override
		public void rebuildSectionAsync(final SectionRenderDispatcher dispatcher, final RenderRegionCache region) {
			this.asynchronous++;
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
}
