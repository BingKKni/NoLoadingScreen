package io.github.bingkkni.noloadingscreen;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

/** Executed inside the actual FML CLIENT game classloader, never directly on a plain classpath. */
public final class ClientVerification {
	public static void run() throws Exception {
		if (Boolean.getBoolean("nls.verify.vanillaRegistryFixture")) {
			io.github.bingkkni.noloadingscreen.verification.NeoForgeBehaviorVerification.runRegistryFixture();
			return;
		}
		Map<String, String[]> targets = Map.ofEntries(
			Map.entry("net.minecraft.client.Minecraft", new String[]{
				"nls$preloadStartup", "nls$keepEnginesForAdoption", "nls$pauseLoading", "nls$tick",
				"nls$placeholderFrameLimit", "nls$disconnect", "nls$handlePlaceholderKeybinds",
				"nls$showSavingWorld", "nls$interactiveSaveFrame", "nls$savingFinished",
				"nls$bootWaitFrame", "nls$singleplayerLoadStarted", "nls$keepPreparedScene",
				"nls$keepTransferMouse", "nls$keepHeldTransferKeys", "nls$renderFrame", "nls$returnToPlaceholder"
			}),
			Map.entry("net.minecraft.client.player.AbstractClientPlayer", new String[]{"nls$placeholderSkin", "nls$bridgeLocalSkin", "nls$offlineSurvivalMode"}),
			Map.entry("net.minecraft.world.entity.Avatar", new String[]{"nls$modelCustomisation"}),
			Map.entry("net.minecraft.client.multiplayer.ClientLevel", new String[]{"nls$retireLightQueue", "nls$discardRetiredLightTask"}),
			Map.entry("net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl", new String[]{"nls$setConnection", "nls$blockLoadingMessage"}),
			Map.entry("net.minecraft.client.multiplayer.ClientPacketListener", new String[]{
				"nls$loginStarting", "nls$configurationStarting", "nls$configurationStarted",
				"nls$blockChatPacket", "nls$blockCommandPacket", "nls$followServerPosition",
				"nls$retireOutgoingLightQueue", "nls$keepLiveTransferChat",
				"nls$applyIncomingViewDistance", "nls$ignoreJoinTitleReset"
			}),
			Map.entry("net.minecraft.client.gui.Gui", new String[]{
				"nls$finishTextTransfer", "nls$consumeJoinTitleReset", "nls$retainedTitleAlpha",
				"nls$keepLiveChat", "nls$keepBossBars", "nls$keepPlayerList", "nls$keepTitleAnimation",
				"nls$drawLoadingOverlay"
			}),
			Map.entry("net.minecraft.client.MouseHandler", new String[]{"nls$bindPlaceholderMouse", "nls$dispatchWaitingMouse"}),
			Map.entry("net.minecraft.client.KeyboardHandler", new String[]{"nls$dispatchWaitingKey"}),
			Map.entry("net.minecraft.client.particle.ParticleEngine", new String[]{"nls$captureLocalDebris", "nls$extractLocalDebris", "nls$clearLocalDebris"}),
			Map.entry("net.minecraft.client.gui.screens.worldselection.WorldOpenFlows",
				new String[]{"nls$preparingResources", "nls$interactiveResourceWait", "nls$abortCancelledPreparation", "nls$abortCancelledDoLoad"}),
			Map.entry("net.minecraft.client.gui.screens.ChatScreen", new String[]{"nls$blockLoadingChat", "nls$initLoadingChat", "nls$loadingChatClick"}),
			Map.entry("net.minecraft.client.gui.components.CommandSuggestions", new String[]{"nls$suppressLoadingSuggestions", "nls$emptyLocalSuggestions", "nls$ignoreRetiredSuggestions"}),
			Map.entry("net.minecraft.world.entity.Entity", new String[]{"nls$collide", "nls$updateFluidOnEyes"}),
			Map.entry("net.minecraft.client.renderer.entity.EntityRenderDispatcher", new String[]{"nls$splitEntityClock"}),
			Map.entry("net.minecraft.network.PacketProcessor$ListenerAndPacket", new String[]{"nls$measureIndividualPacket"}),
			Map.entry("net.minecraft.network.PacketProcessor", new String[]{"nls$loadingPacketBudget", "nls$yieldBetweenPackets"}),
			Map.entry("net.minecraft.client.resources.SkinManager", new String[]{"nls$observeSkinFuture", "nls$trackLookup"}),
			Map.entry("net.minecraft.client.multiplayer.PlayerInfo", new String[]{"nls$skinLookup"}),
			Map.entry("net.minecraft.client.Options", new String[]{"nls$smallSyntheticView"}),
			Map.entry("net.minecraft.client.renderer.LevelRenderer", new String[]{"nls$showLocalPlayerWithoutTerrain", "nls$compileLoadingTerrainAsync"}),
			Map.entry("net.minecraft.world.entity.player.Player", new String[]{"nls$updatePlayerPose", "nls$backOffFromEdge", "nls$localDrop"}),
			Map.entry("net.minecraft.world.entity.LivingEntity", new String[]{"nls$jumpPower", "nls$updateSwimAmount", "nls$updateInvisibilityStatus"}),
			Map.entry("net.minecraft.client.renderer.GameRenderer", new String[]{"nls$preparePlaceholderCamera", "nls$refreshEnvironment", "nls$hands", "nls$abortFrame"}),
			Map.entry("net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen", new String[]{"nls$connection", "nls$disconnectButton"}),
			Map.entry("net.minecraft.client.gui.screens.LevelLoadingScreen", new String[]{"nls$"}),
			Map.entry("net.minecraft.client.multiplayer.LevelLoadTracker", new String[]{"nls$"}),
			Map.entry("net.minecraft.client.player.LocalPlayer", new String[]{"nls$setCrouching", "nls$holdPosition", "nls$prepareHold"}),
			Map.entry("net.minecraft.client.multiplayer.LevelLoadTracker$WaitingForPlayerChunk", new String[]{"nls$releaseChunkReadiness"}),
			Map.entry("net.minecraft.client.entity.ClientAvatarState", new String[]{"nls$restore"}),
			Map.entry("net.minecraft.client.multiplayer.MultiPlayerGameMode", new String[]{"nls$localCreative"}),
			Map.entry("net.minecraft.client.gui.render.GuiRenderer", new String[]{"nls$abortFrame"}),
			Map.entry("net.neoforged.neoforge.client.ClientHooks", new String[]{"nls$stripMountedScreen"})
		);
		ClassLoader loader = ClientVerification.class.getClassLoader();
		for (var entry : targets.entrySet()) {
			Class<?> target = Class.forName(entry.getKey(), false, loader);
			for (String fragment : entry.getValue()) {
				require(Arrays.stream(target.getDeclaredMethods()).map(Method::getName).anyMatch(name -> name.contains(fragment)),
					entry.getKey() + " is missing transformed method " + fragment);
			}
			System.out.println("Verified Mixin target: " + entry.getKey());
		}
		io.github.bingkkni.noloadingscreen.verification.SandboxVerification.run();
		verifyOptionalMods();
		if (!Boolean.getBoolean("nls.verify.compatibility")) io.github.bingkkni.noloadingscreen.verification.NeoForgeBehaviorVerification.run();
		System.out.println("NeoForge CLIENT transformation inventory passed");
	}

	private static void verifyOptionalMods() throws Exception {
		var mods = net.neoforged.fml.loading.FMLLoader.getCurrent().getLoadingModList().getMods();
		for (var mod : mods) System.out.println("Discovered mod: " + mod.getModId() + "=" + mod.getVersion());
		boolean sodium = SodiumCompatibility.enabled();
		boolean culling = EntityCullingCompatibility.enabled();
		boolean wavey = LoaderServices.isModLoaded(WaveyCapesCompatibility.MOD_ID);
		boolean via = LoaderServices.isModLoaded("viaforge");
		if (Boolean.getBoolean("nls.verify.compatibility")) {
			require(sodium || culling || wavey || via, "Compatibility run requires at least one optional third-party mod artifact");
		}
		if (sodium) {
			SodiumCompatibility.prepareClasses();
			assertHook("net.minecraft.client.renderer.LevelRenderer", "nls$detachBeforeWorldReplacement");
		}
		if (via) assertHook("net.minecraft.client.multiplayer.ClientPacketListener", "sendConnectionDetails");
		if (wavey) {
			require(WaveyCapesCompatibility.capture(null) == null, "WaveyCapes null probe must return null");
		}
		if (culling) {
			assertHook("net.minecraft.client.renderer.LevelRenderer", "nls$requestEntityVisibilityGrace");
			assertHook("net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher", "nls$requestBlockVisibilityGrace");
		}
		io.github.bingkkni.noloadingscreen.verification.NeoForgeOptionalVerification.run();
	}

	private static void assertHook(String target, String hook) throws Exception {
		Class<?> type = Class.forName(target, false, ClientVerification.class.getClassLoader());
		require(Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getName().contains(hook)), target + " missing " + hook);
		System.out.println("Verified optional hook: " + target + ":" + hook);
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
