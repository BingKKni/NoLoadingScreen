package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.concurrent.Executor;
import net.minecraft.util.Util;

/** Monotonic clock and shared worker executor on Minecraft 1.16.5. */
public final class ClientRuntime {
	private ClientRuntime() {}

	public static long millis() {
		return Util.getMillis();
	}

	public static Executor backgroundExecutor() {
		return Util.backgroundExecutor();
	}
}
