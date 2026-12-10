package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import sun.misc.Unsafe;

/** Exercises policy ownership through the real host lifecycle without graphics or sockets. */
final class ConfigurationLifecycleVerification {
	private static int assertions;

	static void run(final Minecraft client, final LocalPlayer player, final LoadingVisualVerification.EmptyLevel level)
		throws ReflectiveOperationException {
		NoLoadingScreen.onDisconnected();
		NoLoadingScreenConfig requested = new NoLoadingScreenConfig();
		set(NoLoadingScreenConfig.class, null, "instance", requested);
		Object registries = get(PlaceholderRegistries.class, null, "loading");
		set(PlaceholderRegistries.class, null, "loading", new CompletableFuture<>());
		try {
			verifyPreparation(client, player, level, requested);
			verifyConnection(client, player, level, requested);
			verifySaving(client, requested);
		} finally {
			client.level = null;
			client.player = null;
			set(Minecraft.class, client, "isLocalServer", false);
			set(Gui.class, client.gui, "screen", null);
			set(PlaceholderRegistries.class, null, "loading", registries);
			SavingWorldView.finish();
			NoLoadingScreen.onDisconnected();
			set(NoLoadingScreenConfig.class, null, "instance", new NoLoadingScreenConfig());
		}
		System.out.println("ConfigurationLifecycleVerification: " + assertions + " assertions passed");
	}

	private static void verifyPreparation(final Minecraft client, final LocalPlayer player,
		final LoadingVisualVerification.EmptyLevel level, final NoLoadingScreenConfig requested)
		throws ReflectiveOperationException {
		set(Minecraft.class, client, "isLocalServer", true);
		set(Gui.class, client.gui, "screen", new GenericMessageScreen(Component.literal("Resources")));
		requested.immersiveMode = true;
		requested.loadingOverlay = true;
		NoLoadingScreen.onPreparingResources();
		check(NoLoadingScreen.preparingResources() && NoLoadingScreenConfig.effective().singleplayerImmersive() && !ImmersiveLoading.active(),
			"Preparation starts the requested immersive policy");
		requested.enabled = false;
		requested.loadWorld = false;
		requested.immersiveMode = false;
		requested.loadingOverlay = false;
		check(NoLoadingScreen.shouldDrawOverlay(), "Overlay edits wait for the same boundary as loading policy");
		verifyRequestedPersistence(requested);
		check(NoLoadingScreen.preparingResources() && NoLoadingScreen.acceleratesLoading(), "Editing requested settings retains active preparation");
		LevelLoadingScreen boot = new LevelLoadingScreen(new LevelLoadTracker(), LevelLoadingScreen.Reason.OTHER);
		// The existing handoff fixture covers scene retention; avoid creating a graphics scene here.
		set(PlaceholderWorld.class, null, "installed", true);
		NoLoadingScreen.onSingleplayerLoadStart(null, boot);
		set(PlaceholderWorld.class, null, "installed", false);
		NoLoadingScreen.onLevelTornDown();
		NoLoadingScreen.onLoginStart();
		check(NoLoadingScreenConfig.effective().singleplayerImmersive() && NoLoadingScreen.acceleratesLoading(),
			"Boot, teardown and login preserve the original immersive policy");
		client.level = level;
		client.player = player;
		ChunkPos playerChunk = player.chunkPosition();
		long packedChunk = ((long) playerChunk.x() & 0xFFFFFFFFL) | (((long) playerChunk.z() & 0xFFFFFFFFL) << 32);
		@SuppressWarnings("unchecked")
		Set<Long> seeded = (Set<Long>) get(WorldPreload.class, null, "seededRealChunks");
		seeded.add(Long.valueOf(packedChunk));
		NoLoadingScreen.onLoadStart(new LevelLoadTracker());
		NoLoadingScreen.onLevelReady();
		check(NoLoadingScreenConfig.transitionActive(), "Unverified preloaded seed cannot end a loading transition prematurely");
		WorldPreload.onAuthoritativeChunk(playerChunk.x(), playerChunk.z());
		WorldPreload.reset();
		level.chunksMissing = true;
		NoLoadingScreen.onGateReleased();
		NoLoadingScreen.beforePlayerAiStep(player);
		check((boolean) get(NoLoadingScreen.class, null, "holdActive"), "A master edit cannot release the early-entry physics hold");
		NoLoadingScreen.onLevelReady();
		check(NoLoadingScreenConfig.transitionActive(), "Missing player chunk retains the loading snapshot");
		level.chunksMissing = false;
		NoLoadingScreen.onLevelReady();
		check(!NoLoadingScreenConfig.transitionActive() && !(boolean) get(NoLoadingScreen.class, null, "holdActive"), "Final readiness releases both policy and hold");

		client.level = null;
		client.player = null;
		NoLoadingScreen.onPreparingResources();
		check(NoLoadingScreen.preparingWorld() && !NoLoadingScreen.preparingResources(), "Next preparation adopts disabled settings and still owns a boundary");
		requested.enabled = true;
		requested.loadWorld = true;
		requested.immersiveMode = true;
		set(Minecraft.class, client, "isLocalServer", false);
		AtomicInteger disconnects = new AtomicInteger();
		method(Minecraft.class, "nls$keepPreparedScene").invoke(client, client,
			(Operation<Void>) args -> { disconnects.incrementAndGet(); return null; });
		check(disconnects.get() == 0 && NoLoadingScreenConfig.transitionActive(), "Empty boot disconnect cannot discard a disabled preparation snapshot");
		set(Minecraft.class, client, "isLocalServer", true);
		NoLoadingScreen.onSingleplayerLoadStart(null, boot);
		NoLoadingScreen.onLoginStart();
		check(!NoLoadingScreen.acceleratesLoading() && !NoLoadingScreenConfig.effective().singleplayerImmersive()
			&& !WorldPreload.active() && !ImmersiveLoading.active(),
			"Enabling settings during vanilla boot cannot activate acceleration or staging");
		client.level = level;
		client.player = player;
		NoLoadingScreen.onLoadStart(new LevelLoadTracker());
		NoLoadingScreen.onLevelReady();
		check(!NoLoadingScreenConfig.transitionActive(), "Vanilla readiness ends disabled loads without accelerated timers");
		NoLoadingScreen.onRespawnStarting(true);
		check(NoLoadingScreen.acceleratesLoading() && NoLoadingScreen.scenario() == LoadingScenario.SINGLEPLAYER_NEW_DIMENSION,
			"The next dimension entry adopts requested settings");
		NoLoadingScreen.onDisconnected();
		client.level = null;
		client.player = null;
		requested.enabled = false;
		NoLoadingScreen.onPreparingResources();
		NoLoadingScreen.onScreenChanging(new GenericMessageScreen(Component.literal("Resource failure")));
		check(!NoLoadingScreenConfig.transitionActive() && !NoLoadingScreen.preparingWorld(), "Terminal resource failure clears even disabled preparation");
	}

	private static void verifyConnection(final Minecraft client, final LocalPlayer player,
		final LoadingVisualVerification.EmptyLevel level, final NoLoadingScreenConfig requested)
		throws ReflectiveOperationException {
		set(Minecraft.class, client, "isLocalServer", false);
		requested.enabled = true;
		requested.joinServer = false;
		requested.loadNewWorld = true;
		ConnectScreen disabled = allocate(ConnectScreen.class);
		NoLoadingScreen.onScreenChanging(disabled);
		requested.joinServer = true;
		NoLoadingScreen.onScreenChanging(disabled);
		NoLoadingScreen.onLoginStart();
		check(!NoLoadingScreen.hidesConnectScreen(disabled) && !NoLoadingScreen.acceleratesLoading(), "Repeated screen and login callbacks cannot enable a vanilla join halfway");
		NoLoadingScreen.onScreenChanging(allocate(TitleScreen.class));
		check(!NoLoadingScreenConfig.transitionActive(), "Cancel releases disabled connection policy");
		ConnectScreen enabled = allocate(ConnectScreen.class);
		NoLoadingScreen.onScreenChanging(enabled);
		requested.joinServer = false;
		requested.loadNewWorld = false;
		check(NoLoadingScreen.hidesConnectScreen(enabled), "An active accelerated join retains its captured screen policy");
		NoLoadingScreen.onPlaceholderFailed();
		check(NoLoadingScreenConfig.transitionActive(), "Placeholder failure is fallback within the same transition");
		NoLoadingScreen.onScreenChanging(enabled);
		NoLoadingScreen.onConfigurationStarting();
		NoLoadingScreen.onConfigurationStarting();
		NoLoadingScreen.onLoginStart();
		check(NoLoadingScreen.acceleratesLoading() && NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_JOIN_SERVER,
			"Fallback and configuration/login continuations retain the join scenario");
		client.level = level;
		client.player = player;
		NoLoadingScreen.onLoadStart(new LevelLoadTracker());
		NoLoadingScreen.onPlayerPositionReceived();
		NoLoadingScreen.onLevelReady();
		check(!NoLoadingScreenConfig.transitionActive() && NoLoadingScreen.scenario() == LoadingScenario.NONE,
			"Join completion ends its snapshot before the next transfer");
		check((boolean) get(NoLoadingScreen.class, null, "remoteWorldJoined"), "Join completion records remote readiness");
		NoLoadingScreen.onConfigurationStarting();
		check(!NoLoadingScreen.acceleratesLoading(), "Next transfer uses the edited transfer policy");
		NoLoadingScreen.onDisconnected();
		check(!NoLoadingScreenConfig.transitionActive(), "Disconnect releases transfer ownership");
		client.level = null;
		client.player = null;
	}

	private static void verifySaving(final Minecraft client, final NoLoadingScreenConfig requested)
		throws ReflectiveOperationException {
		requested.enabled = true;
		requested.loadWorld = true;
		requested.saveWorld = true;
		requested.immersiveMode = false;
		NoLoadingScreen.onPreparingResources();
		requested.enabled = false;
		SavingWorldView.capture();
		check(!SavingWorldView.pending() && NoLoadingScreen.acceleratesLoading(), "Saving captures latest settings without replacing enabled loading policy");
		SavingWorldView.finish();
		check(NoLoadingScreenConfig.transitionActive() && NoLoadingScreen.acceleratesLoading(), "Save finish preserves the unfinished loading policy");
		SavingWorldView.capture();
		NoLoadingScreen.onDisconnected();
		requested.enabled = true;
		check(!NoLoadingScreenConfig.effective().enabled, "Save policy survives disconnect cleanup and edits until finish");
		SavingWorldView.finish();
		check(NoLoadingScreenConfig.effective().enabled, "Save finish exposes the next requested policy");
	}

	private static void verifyRequestedPersistence(final NoLoadingScreenConfig requested) {
		try {
			java.nio.file.Path path = java.nio.file.Files.createTempFile("nls-requested-config", ".json");
			try {
				requested.saveTo(path);
				NoLoadingScreenConfig saved = NoLoadingScreenConfig.loadFrom(path);
				check(!saved.enabled && !saved.loadWorld && !saved.immersiveMode && !saved.loadingOverlay,
					"Persistence records requested edits while the active runtime policy stays enabled");
			} finally {
				java.nio.file.Files.deleteIfExists(path);
			}
		} catch (java.io.IOException failure) {
			throw new AssertionError(failure);
		}
	}

	private static Method method(final Class<?> type, final String fragment) {
		Method method = Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().contains(fragment)).findFirst().orElseThrow();
		method.setAccessible(true);
		return method;
	}
	private static Object get(final Class<?> type, final Object target, final String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}
	private static void set(final Class<?> type, final Object target, final String name, final Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
	private static <T> T allocate(final Class<T> type) throws ReflectiveOperationException {
		return type.cast(((Unsafe) get(Unsafe.class, null, "theUnsafe")).allocateInstance(type));
	}
	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
