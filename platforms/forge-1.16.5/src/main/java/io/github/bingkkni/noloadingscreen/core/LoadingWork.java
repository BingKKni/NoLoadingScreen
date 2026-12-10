package io.github.bingkkni.noloadingscreen.core;

import java.util.function.LongUnaryOperator;
import javax.annotation.Nullable;

/** Frame-rate-aware task and packet budgeting during world loading (Java 8 / 1.16.5). */
public final class LoadingWork {
	public static final int UNLIMITED_FRAMERATE_CUTOFF = 260;

	private static final long CLIENT_TASK_BUDGET_NS = 4_000_000L;
	private static final long PACKET_BUDGET_NS = 8_000_000L;
	private static final long FRAME_MARGIN_NS = 2_000_000L;

	private static final long SETTLE_NS = 5_000_000_000L;
	private static final long SLOW_NS = 100_000_000L;
	private static final int MAX_SLOW_REPORTS = 12;

	public static final Drain PACKETS = new Drain(Stage.PACKET_DRAIN, new LongUnaryOperator() {
		@Override
		public long applyAsLong(final long now) {
			return framePacketBudget(now);
		}
	});

	public static final Drain CLIENT_TASKS = new Drain(Stage.TASK_DRAIN, new LongUnaryOperator() {
		@Override
		public long applyAsLong(final long now) {
			return CLIENT_TASK_BUDGET_NS;
		}
	});

	private static final Tally frames = new Tally();
	private static long settleUntil;
	private static int slowReports;
	private static boolean recording;
	private static long lastFrameStart;
	private static long frameStart;
	private static long framePacketDrain;
	private static long frameTaskDrain;
	private static long restOfFrame = -1L;
	private static long frameNanos;

	private LoadingWork() {}

	public static boolean active() {
		return activeNow() != 0L;
	}

	private static long activeNow() {
		if (NoLoadingScreen.acceleratesLoading()) {
			boolean loading = NoLoadingScreen.isLoading();
			if (loading || settleUntil != 0L) {
				long now = System.nanoTime();
				if (loading || now - settleUntil < 0L) return now;
				settleUntil = 0L;
			}
		}
		if (recording) summarize();
		return 0L;
	}

	public static void worldArriving() {
		settleUntil = System.nanoTime() + SETTLE_NS;
		slowReports = 0;
	}

	public static void reset() {
		settleUntil = 0L;
		if (recording) summarize();
	}

	public static void frameLimit(final int fps) {
		frameNanos = fps > 0 && fps < UNLIMITED_FRAMERATE_CUTOFF ? 1_000_000_000L / fps : 0L;
		if (frameStart != 0L) {
			long elapsed = System.nanoTime() - frameStart - framePacketDrain - frameTaskDrain;
			restOfFrame = Math.max(0L, elapsed);
			frameStart = 0L;
		}
		framePacketDrain = 0L;
		frameTaskDrain = 0L;
	}

	public static long startTiming() {
		return activeNow();
	}

	public static void endTiming(final Stage stage, final long start) {
		endTiming(stage, start, null);
	}

	public static void endTiming(final Stage stage, final long start, @Nullable final Class<?> subject) {
		if (start == 0L) return;
		long now = activeNow();
		if (now == 0L) return;
		long elapsed = Math.max(0L, now - start);
		stage.tally.add(elapsed, subject);
		if (stage == Stage.PACKET_DRAIN) {
			framePacketDrain += elapsed;
		} else if (stage == Stage.TASK_DRAIN) {
			frameTaskDrain += elapsed;
		}
		if (slowReports < MAX_SLOW_REPORTS && elapsed >= SLOW_NS) {
			slowReports++;
			NoLoadingScreen.LOGGER.warn(
				"[loading-work] {} took {} ms (phase={}); includes mod hooks and JVM/GPU waits",
				subject == null ? stage.label : stage.label + " " + subject.getSimpleName(),
				Long.valueOf(millis(elapsed)),
				NoLoadingScreen.phase()
			);
		}
	}

	private static long framePacketBudget(final long now) {
		if (lastFrameStart != 0L) frames.add(now - lastFrameStart, null);
		lastFrameStart = now;
		frameStart = now;
		framePacketDrain = 0L;
		frameTaskDrain = 0L;
		long spare = restOfFrame < 0L ? 0L : frameNanos - restOfFrame - CLIENT_TASK_BUDGET_NS - FRAME_MARGIN_NS;
		restOfFrame = -1L;
		return Math.max(PACKET_BUDGET_NS, spare);
	}

	private static void summarize() {
		Class<?> slowestPacket = Stage.PACKET.tally.subject;
		NoLoadingScreen.LOGGER.info(
			"[loading-work] {} frames in {} ms (slowest {} ms); packets: {} in {} ms, budget reached {} times, slowest {} {} ms; client tasks: {} in {} ms, budget reached {} times; ticks: {} ms (slowest {} ms); rendering: {} ms (slowest {} ms)",
			Integer.valueOf(frames.count),
			Long.valueOf(millis(frames.total)),
			Long.valueOf(millis(frames.longest)),
			Integer.valueOf(PACKETS.handled),
			Long.valueOf(millis(Stage.PACKET_DRAIN.tally.total)),
			Integer.valueOf(PACKETS.reached),
			slowestPacket == null ? "none" : slowestPacket.getSimpleName(),
			Long.valueOf(millis(Stage.PACKET.tally.longest)),
			Integer.valueOf(CLIENT_TASKS.handled),
			Long.valueOf(millis(Stage.TASK_DRAIN.tally.total)),
			Integer.valueOf(CLIENT_TASKS.reached),
			Long.valueOf(millis(Stage.CLIENT_TICK.tally.total)),
			Long.valueOf(millis(Stage.CLIENT_TICK.tally.longest)),
			Long.valueOf(millis(Stage.RENDER_FRAME.tally.total)),
			Long.valueOf(millis(Stage.RENDER_FRAME.tally.longest))
		);
		recording = false;
		lastFrameStart = 0L;
		frameStart = 0L;
		framePacketDrain = 0L;
		frameTaskDrain = 0L;
		restOfFrame = -1L;
		slowReports = 0;
		frames.clear();
		for (Stage stage : Stage.values()) stage.tally.clear();
		PACKETS.clear();
		CLIENT_TASKS.clear();
	}

	private static long millis(final long nanos) {
		return nanos / 1_000_000L;
	}

	public enum Stage {
		PACKET_DRAIN("client packet drain"),
		PACKET("packet"),
		TASK_DRAIN("client tasks"),
		CLIENT_TICK("client tick"),
		RENDER_FRAME("render frame"),
		LOGIN("login world assembly");

		private final String label;
		private final Tally tally = new Tally();

		Stage(final String label) {
			this.label = label;
		}
	}

	private static final class Tally {
		private int count;
		private long total;
		private long longest;
		@Nullable private Class<?> subject;

		private void add(final long elapsed, @Nullable final Class<?> subject) {
			recording = true;
			this.count++;
			this.total += elapsed;
			if (elapsed > this.longest) {
				this.longest = elapsed;
				this.subject = subject;
			}
		}

		private void clear() {
			this.count = 0;
			this.total = this.longest = 0L;
			this.subject = null;
		}
	}

	public static final class Drain {
		private final Stage stage;
		private final LongUnaryOperator budget;
		private long start;
		private long limit;
		private int processed;
		private int handled;
		private int reached;

		private Drain(final Stage stage, final LongUnaryOperator budget) {
			this.stage = stage;
			this.budget = budget;
		}

		public void begin() {
			this.processed = 0;
			long now = activeNow();
			if (now != 0L) this.open(now);
		}

		public boolean exhausted() {
			long now = activeNow();
			if (now != 0L) {
				if (this.start == 0L) {
					this.open(now);
				} else if (this.processed > 0 && now - this.start >= this.limit) {
					this.reached++;
					return true;
				}
				this.handled++;
			}
			this.processed++;
			return false;
		}

		public void end() {
			endTiming(this.stage, this.start);
			this.start = 0L;
		}

		private void open(final long now) {
			recording = true;
			this.start = now;
			this.limit = this.budget.applyAsLong(now);
		}

		private void clear() {
			this.handled = this.reached = 0;
		}
	}
}
