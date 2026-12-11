package io.github.bingkkni.noloadingscreen.verification;

import com.moulberry.flashback.Flashback;
import com.replaymod.replay.ReplayModReplay;
import io.github.bingkkni.noloadingscreen.compat.ReplayCompatibility;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.lang.reflect.Field;
import java.util.Arrays;
import net.minecraft.network.Connection;

final class ReplayCompatibilityVerification {
	static void run() throws ReflectiveOperationException {
		boolean loaded = Boolean.getBoolean("nls.verify.replayModsPresent");
		check(ReplayCompatibility.isReplayModLoaded() == loaded, "Loader metadata controls detection");
		boolean accessorPresent = Arrays.stream(Connection.class.getInterfaces())
			.anyMatch(type -> type.getSimpleName().equals("ReplayConnectionAccessor"));
		check(accessorPresent == loaded, "The compatibility plugin gates the vanilla channel accessor");
		field(NoLoadingScreen.class, "activeScenario").set(null, LoadingScenario.SINGLEPLAYER_LOAD_WORLD);
		NoLoadingScreenConfig.get().enabled = true;
		NoLoadingScreenConfig.get().loadWorld = true;
		check(NoLoadingScreen.acceleratesLoading(), "Normal loading remains accelerated");

		ReplayModReplay mod = new ReplayModReplay();
		ReplayModReplay.instance = mod;
		mod.handler = new Object();
		check(ReplayCompatibility.isReplayPlaybackActive() == loaded, "ReplayMod handler is read dynamically");
		if (!loaded) return;
		verifyOfflineChannel();

		check(!NoLoadingScreen.acceleratesLoading() && !NoLoadingScreen.isLoading(), "Replay bypasses acceleration");
		NoLoadingScreen.onLoginStart();
		NoLoadingScreen.onRespawnStarting(true);
		NoLoadingScreen.onConfigurationStarting();
		NoLoadingScreen.onLoadStart(null);
		NoLoadingScreen.onScreenChanging(null);
		NoLoadingScreen.onGateReleased();
		check(!field(NoLoadingScreen.class, "holdActive").getBoolean(null), "Replay does not hold the player");
		check(!NoLoadingScreen.openLoadingPauseScreen(), "Replay owns pause input");
		check(!WorldPreload.tryInstallFromWorldStem(null), "Replay skips preload installation");
		check(!WorldPreload.tryBeginPromotion(new Object()), "Replay skips preload promotion");
		SavingWorldView.capture();
		check(!SavingWorldView.pending() && field(NoLoadingScreenConfig.class, "saving").get(null) == null,
			"Replay disconnect skips retained-world capture and saving policy");

		mod.handler = null;
		check(!ReplayCompatibility.isReplayPlaybackActive(), "Closing a replay restores normal detection");
		LoadingWork.worldArriving();
		check(LoadingWork.active(), "Normal settle window is budgeted");
		LoadingWork.PACKETS.begin();
		LoadingWork.CLIENT_TASKS.begin();
		LoadingWork.PACKETS.exhausted();
		LoadingWork.CLIENT_TASKS.exhausted();
		field(LoadingWork.PACKETS.getClass(), "start").setLong(LoadingWork.PACKETS, System.nanoTime() - 1_000_000_000L);
		field(LoadingWork.CLIENT_TASKS.getClass(), "start").setLong(LoadingWork.CLIENT_TASKS, System.nanoTime() - 1_000_000_000L);
		Flashback.inReplay = true;
		check(!LoadingWork.active() && !LoadingWork.PACKETS.exhausted() && !LoadingWork.CLIENT_TASKS.exhausted(),
			"Playback bypasses expired packet and task budgets");
		LoadingWorkVerification.verifyReplayPacketDrain();
		Flashback.inReplay = false;
		Flashback.server = new Object();
		mod.fail = true;
		check(ReplayCompatibility.isReplayPlaybackActive(), "Flashback server still detects replay when ReplayMod API fails");
		Flashback.server = null;
		check(!ReplayCompatibility.isReplayPlaybackActive(), "Failed probe with no replay context yields normal play");
		mod.fail = false;
		mod.handler = new Object();
		check(ReplayCompatibility.isReplayPlaybackActive(), "The public probe recovers from a transient failure");
	}

	private static void verifyOfflineChannel() throws ReflectiveOperationException {
		PlaceholderConnection connection = new PlaceholderConnection();
		Channel channel = (Channel) field(Connection.class, "channel").get(connection);
		check(channel != null && !channel.isOpen(), "Placeholder exposes a closed channel for inspection");
		Class<?> probe = Class.forName("io.github.bingkkni.noloadingscreen.compat.ReplayProbe");
		var marker = probe.getDeclaredMethod("hasReplayPipeline", Object.class);
		marker.setAccessible(true);
		check(!(boolean) marker.invoke(null, connection), "An offline channel alone is not a replay");
		for (String name : new String[]{"ReplayModReplay_packetHandler", "ReplayModReplay_replaySender"}) {
			channel.pipeline().addLast(name, new ChannelInboundHandlerAdapter());
			try {
				check((boolean) marker.invoke(null, connection), "Recognizes playback marker " + name);
			} finally {
				channel.pipeline().remove(name);
			}
		}
	}

	private static Field field(final Class<?> owner, final String name) throws ReflectiveOperationException {
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void check(final boolean passed, final String message) {
		if (!passed) throw new AssertionError(message);
	}
}
