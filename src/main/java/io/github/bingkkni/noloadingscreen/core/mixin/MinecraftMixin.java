package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.platform.FrameSurface;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wires placeholder binding, loading task budgeting, and singleplayer boot/save loops (26.2+). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow @Final private CompletableFuture<?> profileFuture;
	@Shadow private @Nullable Connection pendingConnection;
	@Unique private boolean nls$drainingTasks;

	@Inject(method = "onGameLoadFinished", at = @At("HEAD"))
	private void nls$preloadStartup(final CallbackInfo ci) {
		Minecraft minecraft = (Minecraft) (Object) this;
		JoinClassWarmup.prepare();
		LocalSkinPreloader.preload(minecraft.getUser().getProfileId(), this.profileFuture, minecraft.getSkinManager(), minecraft);
		PlaceholderRegistries.preload();
	}

	@Shadow
	private void updateLevelInEngines(final ClientLevel level) {
		throw new AssertionError();
	}

	@Redirect(
		method = "clearClientLevel",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V")
	)
	private void nls$keepEnginesForAdoption(final Minecraft minecraft, final ClientLevel level) {
		if (NoLoadingScreen.shouldKeepEnginesForAdoption()) {
			minecraft.getSoundManager().stop();
			return;
		}
		this.updateLevelInEngines(level);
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
		LoadingWork.CLIENT_TASKS.begin();
		try {
			original.call(minecraft);
		} finally {
			this.nls$drainingTasks = false;
			LoadingWork.CLIENT_TASKS.end();
		}
	}

	@ModifyReturnValue(method = "shouldRun", at = @At("RETURN"))
	private boolean nls$yieldLoadingTasks(final boolean original) {
		return original && !(this.nls$drainingTasks && LoadingWork.CLIENT_TASKS.exhausted());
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

	@ModifyExpressionValue(
		method = "renderFrame",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/renderer/state/GameRenderState;framerateLimit:I",
			opcode = Opcodes.GETFIELD
		)
	)
	private int nls$recordFrameLimit(final int limit) {
		LoadingWork.frameLimit(limit);
		return limit;
	}

	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean suppressPauseMenu, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) ci.cancel();
	}

	@Inject(method = "toggleFriendsScreen", at = @At("HEAD"), cancellable = true)
	private void nls$blockNestedJoinUi(final CallbackInfoReturnable<Boolean> cir) {
		if (PlaceholderWorld.active()) cir.setReturnValue(true);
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
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V")
	)
	private void nls$mouseLook(final MouseHandler mouseHandler) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHandler.handleAccumulatedMovement();
			} finally {
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHandler.handleAccumulatedMovement();
	}

	@WrapMethod(method = "renderFrame")
	private void nls$renderFrame(final boolean advanceGameTime, final Operation<Void> original) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(advanceGameTime || bound && SavingWorldView.retainingScene());
		} catch (Throwable t) {
			if (!bound) throw t;
			PlaceholderWorld.onRenderFailed(t);
			if (!FrameSurface.handBack(Minecraft.getInstance())) throw t;
		} finally {
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}

	@Redirect(
		method = "setScreenAndShow",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"),
		require = 0
	)
	private void nls$skipForcedFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (NoLoadingScreen.acceleratesLoading()) {
			Screen screen = ClientUi.screen(minecraft);
			if ((screen == null && (minecraft.level != null || PlaceholderWorld.active()))
				|| screen instanceof LevelLoadingScreen
				|| screen instanceof ServerReconfigScreen) {
				return;
			}
		}
		minecraft.renderFrame(advanceGameTime);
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
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld, final Operation<Void> original
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		if (!NoLoadingScreen.acceleratesSingleplayerWorld()) {
			original.call(access, packs, stem, rules, newWorld);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(access, packs, stem, rules, newWorld);
		} finally {
			LoadingWaitLoop.endScreenTick((Minecraft) (Object) this);
			LoadingWaitLoop.end();
		}
	}

	// Expose the local before screen tick callbacks, even when an overlay keeps the wait alive.
	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;tick()V", shift = At.Shift.BEFORE)
	)
	private void nls$bootScreenTick(final CallbackInfo ci, @Local final LevelLoadingScreen screen) {
		if (NoLoadingScreen.acceleratesSingleplayerWorld()) LoadingWaitLoop.beginScreenTick((Minecraft) (Object) this, screen);
	}

	@Redirect(method = "doWorldLoad", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		LoadingWaitLoop.endScreenTick(minecraft);
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) LoadingWaitLoop.frame(minecraft);
		else minecraft.renderFrame(advanceGameTime);
	}

	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;disconnectWithProgressScreen()V")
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

	@Inject(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;")
	)
	private void nls$beginCreationPreview(
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld, final CallbackInfo ci
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.beginNewWorldPreview(stem);
	}

	@WrapOperation(
		method = "doWorldLoad",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$singleplayerLoadStarted(
		final Gui gui, final Screen screen, final Operation<Void> original,
		final LevelStorageAccess access, final PackRepository packs, final WorldStem stem,
		final Optional<GameRules> rules, final boolean newWorld
	) {
		NoLoadingScreen.selectSingleplayerWorld(newWorld);
		NoLoadingScreen.onSingleplayerLoadStartWithStem(stem, (LevelLoadingScreen) screen);
		original.call(gui, screen);
	}

	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void nls$clearLevelStart(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.onClientLevelClearing(screen);
		NoLoadingScreen.markTimeline("Client world teardown started");
	}

	@Inject(method = "clearClientLevel", at = @At("RETURN"))
	private void nls$clearLevelEnd(final Screen screen, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world teardown completed");
	}

	@WrapMethod(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V")
	private void nls$disconnect(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final Operation<Void> original
	) {
		NoLoadingScreen.onDisconnected();
		SavingWorldView.capture();
		try {
			original.call(screen, keepResourcePacks, stopSound);
		} finally {
			SavingWorldView.finish();
		}
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$showSavingWorld(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.install();
	}

	@WrapOperation(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;onDisconnected()V")
	)
	private void nls$detachRetainedScene(final Hud hud, final Operation<Void> original) {
		original.call(hud);
		if (SavingWorldView.pending()) ((Minecraft) (Object) this).level = null;
	}

	@Redirect(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V")
	)
	private void nls$interactiveSaveFrame(final Minecraft minecraft, final boolean advanceGameTime) {
		if (SavingWorldView.retainingScene()) LoadingWaitLoop.frame(minecraft);
		else minecraft.renderFrame(advanceGameTime);
	}

	@Inject(
		method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V")
	)
	private void nls$savingFinished(
		final Screen screen, final boolean keepResourcePacks, final boolean stopSound, final CallbackInfo ci
	) {
		SavingWorldView.finish();
	}

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown(level);
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(final ClientLevel level, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}
}
