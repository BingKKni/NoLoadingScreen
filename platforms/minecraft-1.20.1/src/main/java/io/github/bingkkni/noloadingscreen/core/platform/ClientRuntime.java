package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.ConnectScreenAccessor;
import io.netty.channel.ChannelFuture;
import java.util.concurrent.Executor;
import net.minecraft.Util;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Monotonic clock, shared worker executor, and ConnectScreen channel abort for Minecraft 1.20.1. */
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
		ConnectScreenAccessor accessor = (ConnectScreenAccessor) connect;
		ChannelFuture future = accessor.nls$channelFuture();
		if (future != null) {
			future.cancel(true);
			accessor.nls$setChannelFuture(null);
		}
	}
}
