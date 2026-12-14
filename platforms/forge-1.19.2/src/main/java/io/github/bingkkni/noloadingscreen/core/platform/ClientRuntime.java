package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.concurrent.Executor;
import net.minecraft.Util;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** 1.19.2 客户端时钟、后台线程池与定位音效工厂。 */
public final class ClientRuntime {
	private ClientRuntime() {}

	public static long millis() {
		return Util.getMillis();
	}

	public static Executor backgroundExecutor() {
		return Util.backgroundExecutor();
	}

	public static SoundInstance positionalSound(
		final SoundEvent sound, final SoundSource source, final float volume, final float pitch, final BlockPos pos
	) {
		return new SimpleSoundInstance(sound, source, volume, pitch, SoundInstance.createUnseededRandom(), pos);
	}

	public static void cancelConnectChannel(final ConnectScreen connect) {
		// 1.19.3 之前 ConnectScreen 无独立 ChannelFuture 字段
	}
}
