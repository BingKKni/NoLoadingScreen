package io.github.bingkkni.noloadingscreen.core;

import java.util.function.LongUnaryOperator;
import org.jspecify.annotations.Nullable;

/** 加载期间按帧率动态分配任务预算并统计耗时。 */
public final class LoadingWork {
	private static final int UNLIMITED_FRAMERATE_CUTOFF = 260;
	private static final long CLIENT_TASK_BUDGET_NS = 4_000_000L;
	private static final long PACKET_BUDGET_NS = 8_000_000L;

	// 借用限帧空闲时间时保留的安全余量
	private static final long FRAME_MARGIN_NS = 2_000_000L;

	private static final long SETTLE_NS = 5_000_000_000L;
	private static final long SLOW_NS = 100_000_000L;
	private static final int MAX_SLOW_REPORTS = 12;

	// 数据包队列优先排空，预算可弹性扩展到限帧余量
	public static final Drain PACKETS = new Drain(Stage.PACKET_DRAIN, LoadingWork::framePacketBudget);

	public static final Drain CLIENT_TASKS = new Drain(Stage.TASK_DRAIN, now -> CLIENT_TASK_BUDGET_NS);

	private static final Tally frames = new Tally();
	private static long settleUntil;
	private static int slowReports;

	// 标记当前加载突发窗口是否已有计时样本
	private static boolean recording;

	// 上一帧起始时间，用于统计帧间隔
	private static long lastFrameStart;

	// 当前帧起始时间，帧尾由 frameLimit 结算后清零
	private static long frameStart;

	// 单帧内包排空与任务排空累计耗时，帧边界清零
	private static long framePacketDrain;
	private static long frameTaskDrain;

	// 上一帧非排空耗时（刻、渲染与垂直同步等待），未知时为 -1
	private static long restOfFrame = -1L;

	// 目标帧间隔纳秒，无帧率上限时为 0
	private static long frameNanos;

	private LoadingWork() {}

	// 加载中或处于进图后稳态窗口内返回 true
	public static boolean active() {
		return activeNow() != 0L;
	}

	// 活跃时返回单调时钟纳秒，非活跃时汇总并归零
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

	// 帧尾限帧休眠前记录帧率上限并结算非排空耗时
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

	// 记录阶段耗时，单步超过阈值时输出慢帧告警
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

	// 结算上一帧间隔，并按上帧剩余时间计算本帧包排空预算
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

	// 汇总并重置单次加载窗口的性能统计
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

	// 主线程队列的按帧预算排空器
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

		// 预算耗尽返回 true，每帧至少放行一项防饥饿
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
