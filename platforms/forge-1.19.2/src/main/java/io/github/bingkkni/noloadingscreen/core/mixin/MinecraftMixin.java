package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PacketTasks;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wires placeholder binding, loading task/packet budgeting, and singleplayer boot/save loops (1.19.2). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow public @Nullable ClientLevel level;
	@Shadow private @Nullable Overlay overlay;
	@Shadow private @Nullable Connection pendingConnection;
	@Shadow private void runTick(final boolean renderLevel) { throw new AssertionError(); }
	@Shadow private void updateLevelInEngines(final @Nullable ClientLevel level) { throw new AssertionError(); }

	@Unique private boolean nls$startupPreloaded;
	@Unique private boolean nls$drainingTasks;
	@Unique private @Nullable ClientLevel nls$savingTeardownLevel;

	@Inject(method = "setOverlay", at = @At("HEAD"))
	private void nls$preloadStartup(final @Nullable Overlay incoming, final CallbackInfo ci) {
		if (this.nls$startupPreloaded || this.overlay == null || incoming != null) return;
		this.nls$startupPreloaded = true;
		Minecraft minecraft = (Minecraft) (Object) this;
		JoinClassWarmup.prepare();
		LocalSkinPreloader.preload(
			minecraft.getUser().getGameProfile(),
			minecraft.getMinecraftSessionService(),
			minecraft.getSkinManager(),
			minecraft
		);
		PlaceholderRegistries.preload();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tick(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
	private void nls$pauseMenuMusicWhileLoading(final MusicManager musicManager, final Operation<Void> original) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			original.call(musicManager);
		}
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"))
	private void nls$measureClientTasks(final Minecraft minecraft, final Operation<Void> original) {
		if (this.nls$drainingTasks) {
			original.call(minecraft);
			return;
		}
		this.nls$drainingTasks = true;
		LoadingWork.PACKETS.begin();
		LoadingWork.CLIENT_TASKS.begin();
		try {
			original.call(minecraft);
		} finally {
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
			LoadingWork.PACKETS.end();
		}
	}

	@ModifyReturnValue(method = "shouldRun(Ljava/lang/Runnable;)Z", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original, final Runnable runnable) {
		if (!original || !this.nls$drainingTasks) return original;
		boolean exhausted = PacketTasks.isPacketTask(runnable)
			? LoadingWork.PACKETS.exhausted()
			: LoadingWork.CLIENT_TASKS.exhausted();
		return !exhausted;
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V"))
	private void nls$measureClientTick(final Minecraft minecraft, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		try {
			original.call(minecraft);
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.CLIENT_TICK, timing);
		}
	}

	@ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
	private int nls$recordFrameLimit(final int limit) {
		LoadingWork.frameLimit(limit);
		return limit;
	}

	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	@WrapOperation(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;handleKeybinds()V")
	)
	private void nls$handlePlaceholderKeybinds(final Minecraft minecraft, final Operation<Void> original) {
		if (PlaceholderWorld.active()) {
			PlaceholderWorld.handleSafeKeybinds();
			return;
		}
		if (minecraft.player == null) return;
		original.call(minecraft);
	}

	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;turnPlayer()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.turnPlayer();
			} finally {
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.turnPlayer();
	}

	@WrapOperation(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(FJZ)V")
	)
	private void nls$renderFrame(
		final GameRenderer renderer,
		final float partialTick,
		final long nanoTime,
		final boolean renderLevel,
		final Operation<Void> original
	) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(
				renderer,
				Float.valueOf(partialTick),
				Long.valueOf(nanoTime),
				Boolean.valueOf(renderLevel || bound)
			);
		} catch (Throwable failure) {
			if (!bound) throw failure;
			Minecraft client = (Minecraft) (Object) this;
			try {
				client.renderBuffers().bufferSource().endBatch();
				client.renderBuffers().crumblingBufferSource().endBatch();
			} catch (Throwable ignored) {}
			PlaceholderWorld.onRenderFailed(failure);
		} finally {
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}

	@WrapOperation(
		method = {"updateScreenAndTick", "forceSetScreen"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean renderLevel, final Operation<Void> original) {
		if (NoLoadingScreen.acceleratesLoading()) {
			Screen screen = ClientUi.screen(minecraft);
			if ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| ScreenTransitions.isTerrainLoadingScreen(screen)
				|| screen instanceof ProgressScreen) {
				return;
			}
		}
		original.call(minecraft, Boolean.valueOf(renderLevel));
	}

	@WrapOperation(
		method = "setLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$skipJoiningProgressScreen(final Minecraft minecraft, final Screen progressScreen, final Operation<Void> original) {
		if (NoLoadingScreen.acceleratesLoading()) {
			this.pendingConnection = null;
			return;
		}
		original.call(minecraft, progressScreen);
	}

	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isReady()Z")
	)
	private boolean nls$dontFreezeWhileServerBoots(final IntegratedServer server) {
		return (NoLoadingScreen.acceleratesSingleplayerWorld() && LoaderServices.allowsEarlyLocalConnection()) || server.isReady();
	}

	@WrapMethod(method = "doWorldLoad")
	private void nls$bootWaitClock(
		final String levelId,
		final LevelStorageAccess access,
		final PackRepository packs,
		final WorldStem stem,
		final Operation<Void> original
	) {
		if (NoLoadingScreen.consumeCancelledPreparation()) {
			stem.close();
			try {
				access.close();
			} catch (Exception ignored) {
			}
			return;
		}
		if (!NoLoadingScreen.acceleratesSingleplayerWorld()) {
			original.call(levelId, access, packs, stem);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(levelId, access, packs, stem);
		} finally {
			LoadingWaitLoop.end();
		}
	}

	@Redirect(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else this.runTick(renderLevel);
	}

	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;clearLevel()V")
	)
	private void nls$keepPreparedScene(final Minecraft minecraft, final Operation<Void> original) {
		if (!(NoLoadingScreen.preparingWorld()
			&& minecraft.level == null
			&& minecraft.player == null
			&& minecraft.getSingleplayerServer() == null
			&& this.pendingConnection == null)) {
			original.call(minecraft);
		} else if (minecraft.getMusicManager() != null) {
			minecraft.getMusicManager().stopPlaying();
		}
	}

	@Inject(method = "doWorldLoad", at = @At("HEAD"))
	private void nls$beginPreloadFromDoWorldLoad(
		final String levelId,
		final LevelStorageAccess access,
		final PackRepository packs,
		final WorldStem stem,
		final CallbackInfo ci
	) {
		NoLoadingScreen.beginSingleplayerPreload(access, null);
	}

	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;")
	)
	private void nls$beginCreationPreview(
		final String levelId, final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final CallbackInfo ci
	) {
		NoLoadingScreen.beginNewWorldPreview(stem);
	}

	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$singleplayerLoadStarted(
		final Minecraft minecraft,
		final Screen screen,
		final Operation<Void> original,
		final String levelId,
		final LevelStorageAccess access,
		final PackRepository packs,
		final WorldStem stem
	) {
		if (screen instanceof LevelLoadingScreen loadingScreen) {
			NoLoadingScreen.onSingleplayerLoadStartWithStem(stem, loadingScreen);
		}
		original.call(minecraft, screen);
	}

	@WrapMethod(method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V")
	private void nls$clearLevel(final Screen screen, final Operation<Void> original) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		this.nls$savingTeardownLevel = null;
		try {
			original.call(screen);
		} finally {
			this.nls$savingTeardownLevel = null;
			SavingWorldView.finish();
		}
	}

	@WrapOperation(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$installSavingWorld(final Minecraft minecraft, final Screen screen, final Operation<Void> original) {
		if (SavingWorldView.pending() && this.level != null) {
			ClientLevel outgoingLevel = this.level;
			this.nls$savingTeardownLevel = outgoingLevel;
			this.level = null;
			this.pendingConnection = null;
			SavingWorldView.install();
			if (SavingWorldView.retainingScene()) {
				ClientUi.setScreen(minecraft, screen);
				LoadingWaitLoop.frame(minecraft);
				return;
			}
			this.level = outgoingLevel;
			this.nls$savingTeardownLevel = null;
		}
		original.call(minecraft, screen);
	}

	@ModifyExpressionValue(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.GETFIELD
		)
	)
	private ClientLevel nls$preserveSaveLoopCondition(final ClientLevel current) {
		return current != null ? current : this.nls$savingTeardownLevel;
	}

	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else this.runTick(renderLevel);
	}

	@Inject(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;onDisconnected()V")
	)
	private void nls$finishSavingWorldBeforeTeardown(final Screen screen, final CallbackInfo ci) {
		this.nls$savingTeardownLevel = null;
		SavingWorldView.finish();
	}

	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V")
	)
	private void nls$keepEnginesForAdoption(final Minecraft minecraft, final ClientLevel targetLevel) {
		if (NoLoadingScreen.shouldKeepEnginesForAdoption()) {
			minecraft.getSoundManager().stop();
			return;
		}
		this.updateLevelInEngines(targetLevel);
	}

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(final ClientLevel incoming, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown();
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(final ClientLevel incoming, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
