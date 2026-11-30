package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retains transfer HUD text animations and draws the optional loading overlay (26.2+). */
@Mixin(Hud.class)
public abstract class HudMixin implements TransferHud.TextEffects {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private int overlayMessageTime;
	@Shadow private int titleTime;
	@Shadow private int titleFadeInTime;
	@Shadow private int titleStayTime;
	@Shadow private int titleFadeOutTime;
	@Shadow public abstract void resetTitleTimes();

	@Unique private @Nullable TitleAnimation nls$retainedTitle;
	@Unique private boolean nls$joinTitleResetPending;

	@Override
	public void nls$finishTextTransfer() {
		TitleAnimation animation = this.nls$retainedTitle;
		TitleAnimation limited = null;
		if (this.titleTime > 0) {
			float partialTick = this.minecraft.getDeltaTracker()
				.getGameTimeDeltaPartialTick(PlaceholderWorld.active());
			limited = TitleAnimation.limit(
				animation == null ? this.titleTime : animation.remainingAtTick(this.titleTime),
				animation == null ? this.titleFadeInTime : animation.fadeIn(),
				animation == null ? this.titleStayTime : animation.stay(),
				animation == null ? this.titleFadeOutTime : animation.fadeOut(),
				partialTick
			);
		}
		this.resetTitleTimes();
		this.nls$retainedTitle = limited;
		this.nls$joinTitleResetPending = limited != null;
		if (limited != null) this.titleTime = limited.ticks();
		this.overlayMessageTime = Math.min(this.overlayMessageTime, 60);
	}

	@Override
	public boolean nls$consumeJoinTitleReset() {
		if (!this.nls$joinTitleResetPending) return false;
		this.nls$joinTitleResetPending = false;
		return this.nls$retainedTitle != null && this.titleTime > 0;
	}

	@Inject(method = {"setTitle", "setTimes", "clearTitles", "resetTitleTimes"}, at = @At("HEAD"))
	private void nls$releaseTitleAnimation(final CallbackInfo ci) {
		this.nls$retainedTitle = null;
		this.nls$joinTitleResetPending = false;
	}

	@Inject(method = "tick()V", at = @At("TAIL"))
	private void nls$expireTitleAnimation(final CallbackInfo ci) {
		if (this.titleTime <= 0) {
			this.nls$retainedTitle = null;
			this.nls$joinTitleResetPending = false;
		}
	}

	@WrapOperation(
		method = {"extractTitle", "extractOverlayMessage"},
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/DeltaTracker;getGameTimeDeltaPartialTick(Z)F"
		)
	)
	private float nls$textPartialTick(
		final DeltaTracker tracker, final boolean ignoreFrozenGame, final Operation<Float> original
	) {
		return original.call(tracker, ignoreFrozenGame || PlaceholderWorld.active());
	}

	@ModifyExpressionValue(
		method = "extractTitle",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(III)I")
	)
	private int nls$retainedTitleAlpha(
		final int original, final GuiGraphicsExtractor graphics, final DeltaTracker tracker
	) {
		return this.nls$retainedTitle == null
			? original
			: this.nls$retainedTitle.alpha(
				this.titleTime, tracker.getGameTimeDeltaPartialTick(PlaceholderWorld.active())
			);
	}

	@WrapOperation(
		method = "onDisconnected",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/ChatComponent;clearMessages(Z)V"
		)
	)
	private void nls$keepLiveChat(
		final ChatComponent chat, final boolean clearHistory, final Operation<Void> original
	) {
		if (!TransferHud.retained()) original.call(chat, clearHistory);
	}

	@WrapOperation(
		method = "onDisconnected",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/BossHealthOverlay;reset()V"
		)
	)
	private void nls$keepBossBars(final BossHealthOverlay overlay, final Operation<Void> original) {
		if (!TransferHud.retained()) original.call(overlay);
	}

	@WrapOperation(
		method = "onDisconnected",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;reset()V"
		)
	)
	private void nls$keepPlayerList(final PlayerTabOverlay overlay, final Operation<Void> original) {
		if (!TransferHud.retained()) original.call(overlay);
	}

	@WrapOperation(
		method = "onDisconnected",
		at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;clearTitles()V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;resetTitleTimes()V")
		}
	)
	private void nls$keepTitleAnimation(final Hud hud, final Operation<Void> original) {
		if (!TransferHud.retained()) original.call(hud);
	}

	/** Uses RETURN rather than TAIL so Forge's early-return HUD path still draws the overlay. */
	@Inject(method = "extractRenderState", at = @At("RETURN"), require = 0)
	private void nls$drawLoadingOverlay(
		final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker, final CallbackInfo ci
	) {
		if (ClientUi.screen(Minecraft.getInstance()) instanceof LevelLoadingScreen) return;
		if (!NoLoadingScreen.shouldDrawOverlay()) return;
		graphics.nextStratum();
		LoadingHud.draw(new LoadingCanvas(graphics), NoLoadingScreen.overlayTracker());
	}
}
