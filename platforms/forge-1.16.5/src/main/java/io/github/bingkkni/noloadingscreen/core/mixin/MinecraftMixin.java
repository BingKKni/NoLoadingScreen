package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.datafixers.util.Function4;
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
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCreativeInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingInventoryScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHelper;
import net.minecraft.client.audio.MusicTicker;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.IngameGui;
import net.minecraft.client.gui.screen.ConnectingScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.IngameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.NetworkManager;
import net.minecraft.resources.IResourceManager;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Session;
import net.minecraft.util.concurrent.RecursiveEventLoop;
import net.minecraft.util.datafix.codec.DatapackCodec;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.world.storage.IServerConfiguration;
import net.minecraft.world.storage.SaveFormat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wires placeholder binding, loading task/packet budgeting, and singleplayer boot/save loops (1.16.5). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin extends RecursiveEventLoop<Runnable> {
	@Shadow @Nullable public ClientWorld level;
	@Shadow @Nullable public ClientPlayerEntity player;
	@Shadow @Nullable public Screen screen;
	@Shadow @Nullable private IntegratedServer singleplayerServer;
	@Shadow @Nullable private NetworkManager pendingConnection;
	@Unique @Nullable private DynamicRegistries.Impl nls$preparedRegistries;
	@Unique @Nullable private IServerConfiguration nls$preparedWorldData;
	@Shadow @Final private Session user;

	@Shadow private int getFramerateLimit() { throw new AssertionError(); }
	@Shadow private void runTick(final boolean renderLevel) { throw new AssertionError(); }
	@Shadow private void updateScreenAndTick(final Screen screen) { throw new AssertionError(); }
	@Shadow public abstract void clearLevel();
	@Shadow public abstract void setScreen(@Nullable Screen screen);

	@Unique private boolean nls$preloaded;
	@Unique private boolean nls$drainingTasks;
	@Unique private boolean nls$screenBound;
	@Unique private boolean nls$keepTransferInputNow;
	@Unique @Nullable private ClientWorld nls$savingDetachedLevel;
	@Unique @Nullable private ClientPlayerEntity nls$savingDetachedPlayer;

	protected MinecraftMixin(final String name) {
		super(name);
	}

	@Inject(method = "runTick", at = @At("HEAD"))
	private void nls$preloadOnceAndRecordFps(final boolean renderLevel, final CallbackInfo ci) {
		if (!this.nls$preloaded) {
			this.nls$preloaded = true;
			Minecraft self = (Minecraft) (Object) this;
			JoinClassWarmup.prepare();
			LocalSkinPreloader.preload(this.user.getGameProfile(), self.getSkinManager());
			PlaceholderRegistries.preload();
		}
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void nls$recordFrameLimitAtTail(final boolean renderLevel, final CallbackInfo ci) {
		if (LoadingWork.active()) {
			LoadingWork.frameLimit(this.getFramerateLimit());
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$tickHead(final CallbackInfo ci) {
		PlaceholderWorld.releaseAll();
		NoLoadingScreen.tickPlaceholder();
	}

	@Redirect(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/audio/MusicTicker;tick()V")
	)
	private void nls$pauseMenuMusicWhileLoading(final MusicTicker musicManager) {
		if (!NoLoadingScreen.isLoading() && !PlaceholderWorld.active()) {
			musicManager.tick();
		}
	}

	@Redirect(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/IngameGui;tick()V")
	)
	private void nls$tickPlaceholderHud(final IngameGui gui) {
		boolean bound = PlaceholderWorld.bind();
		try {
			gui.tick();
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V")
	)
	private void nls$measureClientTasksAndPackets(final Minecraft minecraft) {
		if (this.nls$drainingTasks) {
			this.runAllTasks();
			return;
		}
		this.nls$drainingTasks = true;
		LoadingWork.PACKETS.begin();
		try {
			this.runAllTasks();
		} finally {
			this.nls$drainingTasks = false;
			LoadingWork.PACKETS.end();
		}
	}

	@Inject(method = "shouldRun(Ljava/lang/Runnable;)Z", at = @At("RETURN"), cancellable = true)
	private void nls$yieldLoadingTasksAndPackets(
		final Runnable runnable, final CallbackInfoReturnable<Boolean> cir
	) {
		if (cir.getReturnValueZ() && this.nls$drainingTasks && LoadingWork.PACKETS.exhausted()) {
			cir.setReturnValue(Boolean.FALSE);
		}
	}

	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;tick()V")
	)
	private void nls$measureClientTick(final Minecraft minecraft) {
		long timing = LoadingWork.startTiming();
		try {
			minecraft.tick();
		} finally {
			LoadingWork.endTiming(LoadingWork.Stage.CLIENT_TICK, timing);
		}
	}

	@Redirect(
		method = "runTick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHelper;turnPlayer()V")
	)
	private void nls$mouseLook(final MouseHelper mouseHelper) {
		if (PlaceholderWorld.bind()) {
			try {
				mouseHelper.turnPlayer();
			} finally {
				PlaceholderWorld.unbind();
			}
			return;
		}
		mouseHelper.turnPlayer();
	}

	@Redirect(
		method = "runTick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;render(FJZ)V"
		)
	)
	private void nls$renderWithPlaceholder(
		final GameRenderer renderer,
		final float partialTicks,
		final long nanoTime,
		final boolean renderLevel
	) {
		long timing = LoadingWork.startTiming();
		boolean bound = PlaceholderWorld.bind();
		try {
			float effectivePartial = bound ? LoadingWaitLoop.partialTick(partialTicks) : partialTicks;
			renderer.render(effectivePartial, nanoTime, renderLevel || bound);
		} catch (Throwable t) {
			if (!bound) throw t;
			PlaceholderWorld.onRenderFailed(t);
		} finally {
			if (bound) PlaceholderWorld.unbind();
			LoadingWork.endTiming(LoadingWork.Stage.RENDER_FRAME, timing);
		}
	}

	@Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
	private void nls$pauseLoading(final boolean pauseOnly, final CallbackInfo ci) {
		if (NoLoadingScreen.openLoadingPauseScreen()) {
			ci.cancel();
		}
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

	// --- Screen transitions ---

	@WrapMethod(method = "setScreen")
	private void nls$guardLoadingMenu(@Nullable final Screen incoming, final Operation<Void> original) {
		if (incoming instanceof IngameMenuScreen && NoLoadingScreen.openLoadingPauseScreen()) return;
		if (incoming instanceof ConnectingScreen && !NoLoadingScreen.hidesConnectScreen(incoming)) {
			NoLoadingScreen.onScreenChanging(incoming);
		}
		boolean hideLoading = NoLoadingScreen.acceleratesLoading()
			&& (incoming instanceof DownloadTerrainScreen || incoming instanceof WorldLoadProgressScreen)
			&& PlaceholderWorld.active();
		boolean hideConnect = NoLoadingScreen.hidesConnectScreen(incoming) && PlaceholderWorld.active();
		if ((hideLoading || hideConnect) && ScreenTransitions.isLocalScreen(this.screen)) {
			return;
		}
		original.call(incoming);
	}

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	@Nullable
	private Screen nls$interceptSetScreen(@Nullable final Screen incoming) {
		this.nls$keepTransferInputNow = ScreenTransitions.keepsTransferInput(incoming);
		if (!(incoming instanceof ConnectingScreen && NoLoadingScreen.hidesConnectScreen(incoming))) {
			NoLoadingScreen.onScreenChanging(incoming);
		}

		if (incoming instanceof DownloadTerrainScreen || incoming instanceof WorldLoadProgressScreen) {
			NoLoadingScreen.markTimeline("Terrain screen requested");
		} else if (incoming == null && NoLoadingScreen.timelineActive()) {
			NoLoadingScreen.markTimeline("Loading screen closed");
		}

		boolean hideSaving = SavingWorldView.retainingScene() && SavingWorldView.isSavingScreen(incoming);
		boolean hideTerrain = NoLoadingScreen.acceleratesLoading()
			&& (incoming instanceof DownloadTerrainScreen || incoming instanceof WorldLoadProgressScreen)
			&& (this.level != null || PlaceholderWorld.active());
		boolean hideConnect = NoLoadingScreen.hidesConnectScreen(incoming) && PlaceholderWorld.active();

		boolean suppress = hideSaving || hideTerrain || hideConnect;
		Screen target = suppress ? null : incoming;
		this.nls$screenBound = (target == null || ScreenTransitions.isLocalScreen(target))
			&& PlaceholderWorld.bind();
		if (target == null && !this.nls$screenBound && this.level == null) {
			target = NoLoadingScreen.waitingScreen();
		}
		if (suppress && target == null) {
			NoLoadingScreen.markTimeline("Loading screen suppressed");
		}
		return target;
	}

	@Inject(method = "setScreen", at = @At("RETURN"))
	private void nls$unbindAfterSetScreen(@Nullable final Screen incoming, final CallbackInfo ci) {
		this.nls$keepTransferInputNow = false;
		if (this.nls$screenBound) {
			this.nls$screenBound = false;
			PlaceholderWorld.unbind();
		}
	}

	@Redirect(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHelper;releaseMouse()V")
	)
	private void nls$keepTransferMouse(final MouseHelper mouse) {
		if (!this.nls$keepTransferInputNow) {
			mouse.releaseMouse();
		}
	}

	@Redirect(
		method = "setScreen",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/settings/KeyBinding;releaseAll()V")
	)
	private void nls$keepTransferKeys() {
		if (!this.nls$keepTransferInputNow) {
			KeyBinding.releaseAll();
		}
	}

	// --- Singleplayer resource prep & server boot ---

	@ModifyVariable(method = "loadWorld", at = @At("HEAD"), argsOnly = true, ordinal = 1, remap = false)
	private boolean nls$onLoadWorldHead(final boolean newWorld) {
		this.nls$preparedRegistries = null;
		this.nls$preparedWorldData = null;
		NoLoadingScreen.onPreparingResources(newWorld);
		return newWorld;
	}

	@Redirect(
		method = "makeServerStem",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"
		)
	)
	private void nls$interactiveResourceWait(final Minecraft minecraft, final BooleanSupplier done) {
		if (!NoLoadingScreen.preparingResources()) {
			minecraft.managedBlock(done);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			minecraft.managedBlock(new BooleanSupplier() {
				@Override
				public boolean getAsBoolean() {
					if (done.getAsBoolean()) return true;
					if (!NoLoadingScreen.preparationCancelled()) {
						LoadingWaitLoop.frameIfDue(minecraft);
					}
					return done.getAsBoolean();
				}
			});
		} finally {
			LoadingWaitLoop.end();
		}
	}

	@Inject(
		method = "loadWorld",
		remap = false,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft$PackManager;worldData()Lnet/minecraft/world/storage/IServerConfiguration;",
			remap = true
		),
		cancellable = true
	)
	private void nls$abortCancelledPreparation(
		final CallbackInfo ci,
		@Local(index = 10) final DynamicRegistries.Impl dynamicRegistries,
		@Local(ordinal = 0) final SaveFormat.LevelSave access,
		@Local(index = 9) final Minecraft.PackManager stem
	) {
		if (NoLoadingScreen.consumeCancelledPreparation()) {
			stem.close();
			try {
				access.close();
			} catch (Exception ignored) {
			}
			ci.cancel();
			return;
		}
		this.nls$preparedRegistries = dynamicRegistries;
		this.nls$preparedWorldData = stem.worldData();
		NoLoadingScreen.beginSingleplayerPreload(access);
	}

	@Redirect(
		method = "loadWorld",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;clearLevel()V", remap = true)
	)
	private void nls$keepPreparedPlaceholderScene(final Minecraft minecraft) {
		// Resource preparation may leave the placeholder bound across nested screen updates.
		PlaceholderWorld.releaseAll();
		if (!(NoLoadingScreen.preparingWorld()
			&& this.level == null
			&& this.player == null
			&& this.singleplayerServer == null
			&& this.pendingConnection == null)) {
			minecraft.clearLevel();
		} else if (minecraft.getMusicManager() != null) {
			minecraft.getMusicManager().stopPlaying();
		}
	}

	@Inject(
		method = "loadWorld", remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;spin(Ljava/util/function/Function;)Lnet/minecraft/server/MinecraftServer;", remap = true)
	)
	private void nls$beginCreationPreview(final CallbackInfo ci) {
		NoLoadingScreen.beginNewWorldPreview(this.nls$preparedRegistries, this.nls$preparedWorldData);
	}

	@Redirect(
		method = "loadWorld",
		remap = false,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V",
			remap = true
		)
	)
	private void nls$interceptLoadWorldScreens(final Minecraft minecraft, @Nullable final Screen screen) {
		if (screen instanceof WorldLoadProgressScreen) {
			NoLoadingScreen.onSingleplayerLoadStart(this.nls$preparedRegistries, this.nls$preparedWorldData, (WorldLoadProgressScreen) screen);
			if (NoLoadingScreen.acceleratesSingleplayerWorld()) {
				LoadingWaitLoop.begin();
			}
		}
		minecraft.setScreen(screen);
	}

	@Inject(method = "loadWorld", at = @At("RETURN"), remap = false)
	private void nls$endServerBootWaitLoop(final CallbackInfo ci) {
		this.nls$preparedRegistries = null;
		this.nls$preparedWorldData = null;
		while (LoadingWaitLoop.active() && !SavingWorldView.saving()) {
			LoadingWaitLoop.end();
		}
	}

	@Redirect(
		method = "loadWorld",
		remap = false,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V", remap = true)
	)
	private void nls$bootWaitFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (LoadingWaitLoop.active() && PlaceholderWorld.active()) {
			LoadingWaitLoop.frame(minecraft);
		} else {
			this.runTick(renderLevel);
		}
	}

	@Redirect(
		method = "loadWorld",
		at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"),
		remap = false
	)
	private void nls$skipBootSleepWhenRenderingPlaceholder(final long millis) throws InterruptedException {
		if (!(LoadingWaitLoop.active() && PlaceholderWorld.active())) {
			Thread.sleep(millis);
		}
	}

	// --- World replacement & singleplayer save ---

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void nls$setLevelStart(@Nullable final ClientWorld incoming, final CallbackInfo ci) {
		NoLoadingScreen.onLevelTornDown();
		NoLoadingScreen.markTimeline("Client world assembly started");
	}

	@Redirect(
		method = "setLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screen/Screen;)V"
		)
	)
	private void nls$skipWorkingScreenFlash(final Minecraft minecraft, final Screen workingScreen) {
		if (NoLoadingScreen.acceleratesLoading()) {
			minecraft.getSoundManager().stop();
			minecraft.setCameraEntity(null);
			this.pendingConnection = null;
			return;
		}
		this.updateScreenAndTick(workingScreen);
	}

	@Inject(method = "setLevel", at = @At("RETURN"))
	private void nls$setLevelEnd(@Nullable final ClientWorld incoming, final CallbackInfo ci) {
		NoLoadingScreen.markTimeline("Client world assembly completed");
	}

	@WrapMethod(method = "clearLevel(Lnet/minecraft/client/gui/screen/Screen;)V")
	private void nls$clearLevel(final Screen screen, final Operation<Void> original) {
		NoLoadingScreen.onDisconnected();
		this.nls$savingDetachedLevel = null;
		this.nls$savingDetachedPlayer = null;
		try {
			SavingWorldView.capture(screen);
			original.call(screen);
		} finally {
			this.nls$savingDetachedLevel = null;
			this.nls$savingDetachedPlayer = null;
			SavingWorldView.finish();
		}
	}

	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screen/Screen;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screen/Screen;)V"
		)
	)
	private void nls$installSavingWorld(final Minecraft minecraft, final Screen screen) {
		if (SavingWorldView.pending() && this.level != null && this.player != null) {
			minecraft.getSoundManager().stop();
			this.pendingConnection = null;
			this.nls$savingDetachedLevel = this.level;
			this.nls$savingDetachedPlayer = this.player;
			this.level = null;
			this.player = null;
			if (SavingWorldView.install()) {
				this.level = this.nls$savingDetachedLevel;
				this.player = this.nls$savingDetachedPlayer;
				return;
			}
			this.level = this.nls$savingDetachedLevel;
			this.player = this.nls$savingDetachedPlayer;
			this.nls$savingDetachedLevel = null;
			this.nls$savingDetachedPlayer = null;
		}
		this.updateScreenAndTick(screen);
	}

	@Redirect(
		method = "clearLevel(Lnet/minecraft/client/gui/screen/Screen;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
	)
	private void nls$interactiveSaveWaitFrame(final Minecraft minecraft, final boolean renderLevel) {
		if (SavingWorldView.saving()) {
			ClientWorld realLevel = this.level;
			ClientPlayerEntity realPlayer = this.player;
			this.level = null;
			this.player = null;
			try {
				LoadingWaitLoop.frame(minecraft);
			} finally {
				this.level = realLevel;
				this.player = realPlayer;
			}
		} else {
			this.runTick(renderLevel);
		}
	}

}
