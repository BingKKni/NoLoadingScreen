package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import java.lang.reflect.Field;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

/** Full client/GL verification in a dedicated build directory; never opens a save or server. */
public final class GpuSmokeVerification {
	public static int worldFrames;
	public static boolean failNext;
	public static boolean failureInjected;
	private static int stage;
	private static int nextStage;
	private static int recoveredFrames;
	private static int failuresBefore;

	public static void afterFrame(Minecraft client) throws Exception {
		if (stage == 5 || !client.isGameLoadFinished() || client.getOverlay() != null || PlaceholderRegistries.ready() == null) return;
		check(client.getSingleplayerServer() == null, "Smoke test must never start an integrated server");
		check(client.level == null && client.player == null && client.gameMode == null, "Frame leaked placeholder ownership");
		if (stage == 0) {
			check(net.neoforged.fml.ModList.get().isLoaded("noloadingscreen"), "Normal FML mod construction did not finish");
			check(net.neoforged.fml.ModList.get().getModContainerById("noloadingscreen").orElseThrow()
				.getCustomExtension(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class).isPresent(),
				"NeoForge options-screen integration was not registered");
			client.setScreen(new TitleScreen());
			NoLoadingScreen.onPreparingResources();
			check(PlaceholderWorld.active(), "Real synthetic scene construction failed");
			check(PlaceholderWorld.bind(), "Fluid transition fixture requires the local scene");
			try {
				var environment = (io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor) client.player;
				environment.nls$fluidTypeHeights().put(net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value(), 1.0);
				environment.nls$setTouchingWater(true);
				var velocity = client.player.getDeltaMovement();
				io.github.bingkkni.noloadingscreen.core.platform.PlayerEnvironment.sampleFluids(client.player);
				check(!client.player.isInWater() && environment.nls$fluidTypeHeights().isEmpty(), "Leaving water must clear adopted fluid state");
				check(velocity.equals(client.player.getDeltaMovement()), "Visual-only fluid sampling must not add currents");
			} finally { PlaceholderWorld.unbind(); }
			failuresBefore = (int) field(PlaceholderWorld.class, null, "renderFailures");
			stage = 1; nextStage = worldFrames + 30;
			return;
		}
		if (stage <= 3) check(PlaceholderWorld.active(), "Synthetic scene failed before intentional failure");
		if (stage == 1 && worldFrames >= nextStage) {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			stage = 2; nextStage = worldFrames + 30;
		} else if (stage == 2 && worldFrames >= nextStage) {
			check(PlaceholderWorld.bind(), "Inventory requires bound disposable player");
			try { client.setScreen(new LoadingInventoryScreen(client.player)); }
			finally { PlaceholderWorld.unbind(); }
			stage = 3; nextStage = worldFrames + 30;
		} else if (stage == 3 && worldFrames >= nextStage) {
			check(client.screen instanceof LoadingInventoryScreen, "Inventory did not remain local/visible");
			failNext = true;
			stage = 4;
		} else if (stage == 4) {
			check(failureInjected && !failNext, "Expected renderer exception hook never ran");
			check(!PlaceholderWorld.active(), "Recoverable frame did not release the scene");
			check((int) field(PlaceholderWorld.class, null, "renderFailures") == failuresBefore + 1, "Exactly one failure must reach the finite circuit breaker");
			if (++recoveredFrames < 10) return;
			check(client.screen != null, "Failed scene did not restore usable vanilla UI");
			check(field(PlaceholderBlockEffects.class, null, "debris") == null, "Frame recovery must clear local debris");
			NoLoadingScreen.onDisconnected();
			client.setScreen(new TitleScreen());
			stage = 5;
			DisconnectHandoffVerification.run(client);
			NoLoadingScreen.LOGGER.info("NeoForgeGpuSmoke PASSED: synthetic world/inventory/recovery plus transformed live-level disconnect handoffs; no save/server thread.");
			client.stop();
		}
	}

	private static Object field(Class<?> type, Object target, String name) throws Exception {
		Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(target);
	}
	private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
