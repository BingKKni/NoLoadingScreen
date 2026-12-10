package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.concurrent.Executor;
import net.minecraft.Util;

/** Minecraft 1.21.1 monotonic clock and shared background executor. */
public final class ClientRuntime {
	private ClientRuntime() {}

	public static long millis() {
		return Util.getMillis();
	}

	public static Executor backgroundExecutor() {
		return Util.backgroundExecutor();
	}
}
