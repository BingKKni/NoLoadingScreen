package io.github.bingkkni.noloadingscreen.compat;

import net.minecraft.client.Minecraft;

/** 检测 ReplayMod / Flashback 回放与录制状态，避免干扰回放流程。 */
public final class ReplayCompatibility {
	private ReplayCompatibility() {}

	private static final class Detection {
		static final ReplayProbe PROBE = new ReplayProbe(ReplayProbe.loadedReplayId(),
			CompatibilityProbe.isModLoaded(ReplayProbe.FLASHBACK_ID), ReplayCompatibility.class.getClassLoader());
	}

	public static boolean isReplayModLoaded() {
		return Detection.PROBE.loaded();
	}

	// Flashback 会在登录期录制区块快照，需等待服务端权威区块
	public static boolean requiresAuthoritativeChunks() {
		return Detection.PROBE.flashbackLoaded();
	}

	// 回放播放中返回 true，让 NLS 退让
	public static boolean isReplayPlaybackActive() {
		return Detection.PROBE.active(ReplayCompatibility::replayFallback, ReplayCompatibility::flashbackFallback);
	}

	private static boolean replayFallback() {
		return hasReplayContext("com.replaymod.replay.", true);
	}

	private static boolean flashbackFallback() {
		return hasReplayContext("com.moulberry.flashback.playback.", false);
	}

	private static boolean hasReplayContext(final String prefix, final boolean replayPipeline) {
		Minecraft client = Minecraft.getInstance();
		if (client == null) return false;
		Object connection = client.getConnection() == null ? null : client.getConnection().getConnection();
		return ReplayProbe.hasTypePrefix(client.player, prefix) || ReplayProbe.hasTypePrefix(client.getCameraEntity(), prefix)
			|| ReplayProbe.hasTypePrefix(connection, prefix) || ReplayProbe.hasTypePrefix(client.getSingleplayerServer(), prefix)
			|| replayPipeline && ReplayProbe.hasReplayPipeline(connection);
	}
}
