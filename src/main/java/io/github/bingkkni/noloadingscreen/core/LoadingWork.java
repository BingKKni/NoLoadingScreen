package io.github.bingkkni.noloadingscreen.core;

import java.util.function.LongUnaryOperator;
import net.minecraft.client.Options;
import org.jspecify.annotations.Nullable;

/** Frame-rate-aware task budgeting and timing diagnostics during world loading. */
public final class LoadingWork {
	private static final long CLIENT_TASK_BUDGET_NS = 4_000_000L;
	private static final long PACKET_BUDGET_NS = 8_000_000L;

	/** Headroom kept when lending idle framerate-limit time to packet draining. */
	private static final long FRAME_MARGIN_NS = 2_000_000L;

	private static final long SETTLE_NS = 5_000_000_000L;
	private static final long SLOW_NS = 100_000_000L;
	private static final int MAX_SLOW_REPORTS = 12;

	/** Packet queue drains first each frame; its budget expands into idle capped-FPS headroom. */
	public static final Drain PACKETS = new Drain(Stage.PACKET_DRAIN, LoadingWork::framePacketBudget);

	public static final Drain CLIENT_TASKS = new Drain(Stage.TASK_DRAIN, now -> CLIENT_TASK_BUDGET_NS);

	private static final Tally frames = new Tally();
	private static long settleUntil;
	private static int slowReports;

	/** True once any timing has been recorded for the active loading burst. */
	private static boolean recording;

	/** Start timestamp of the previous frame, used to measure frame cadence. */
	private static long lastFrameStart;

	/** Start timestamp of the current frame, cleared once {@link #frameLimit(int)} settles it. */
	private static long frameStart;

	/** Per-frame drain totals, cleared at each frame boundary so idle drains never bleed across frames. */
	private static long framePacketDrain;
	private static long frameTaskDrain;

	/** Non-drain work measured in the previous frame (ticks, rendering, swap/VSync); -1 if unknown. */
	private static long restOfFrame = -1L;

	/** Target frame interval from vanilla's framerate limiter; 0 when unlimited. */
	private static long frameNanos;

	private LoadingWork() {}

	/** True while loading or inside the post-entry settle window. */
	public static boolean active() {
		return activeNow() != 0L;
	}

	/** Returns current monotonic nanoseconds when active, or 0 otherwise (at most one clock read). */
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

	/** Called at frame tail before FPS limiter sleep to record the cap and measure non-drain frame work. */
	public static void frameLimit(final int fps) {
		frameNanos = fps > 0 && fps < Options.UNLIMITED_FRAMERATE_CUTOFF ? 1_000_000_000L / fps : 0L;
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

	/** Records elapsed time for {@code stage} and warns when an individual step stalls. */
	public static void endTiming(final Stage stage, final long start, final @Nullable Class<?> subject) {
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
				millis(elapsed),
				NoLoadingScreen.phase()
			);
		}
	}

	/**
	 * Closes the previous frame interval and computes this frame's packet budget from measured
	 * non-drain work (including VSync wait, so VSync never inflates the budget).
	 */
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
			frames.count,
			millis(frames.total),
			millis(frames.longest),
			PACKETS.handled,
			millis(Stage.PACKET_DRAIN.tally.total),
			PACKETS.reached,
			slowestPacket == null ? "none" : slowestPacket.getSimpleName(),
			millis(Stage.PACKET.tally.longest),
			CLIENT_TASKS.handled,
			millis(Stage.TASK_DRAIN.tally.total),
			CLIENT_TASKS.reached,
			millis(Stage.CLIENT_TICK.tally.total),
			millis(Stage.CLIENT_TICK.tally.longest),
			millis(Stage.RENDER_FRAME.tally.total),
			millis(Stage.RENDER_FRAME.tally.longest)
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
		private @Nullable Class<?> subject;

		private void add(final long elapsed, final @Nullable Class<?> subject) {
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

	/** Per-frame budgeted drain for a main-thread work queue. */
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

		/** Returns true when this drain's budget is exhausted; always allows at least one item. */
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
