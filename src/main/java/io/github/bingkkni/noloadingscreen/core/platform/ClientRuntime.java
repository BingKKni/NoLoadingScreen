package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.concurrent.Executor;
import net.minecraft.util.Util;

/** 封装原版单调时钟与后台线程池。 */
public final class ClientRuntime {
	private ClientRuntime() {}
	public static long millis() { return Util.getMillis(); }
	public static Executor backgroundExecutor() { return Util.backgroundExecutor(); }
}
