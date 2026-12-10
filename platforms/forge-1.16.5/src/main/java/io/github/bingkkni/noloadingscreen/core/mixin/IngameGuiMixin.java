package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.IngameGui;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.util.text.ITextComponent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retains transfer HUD text animations across server/dimension switches and draws loading overlay (1.16.5). */
@Mixin(IngameGui.class)
public abstract class IngameGuiMixin implements TransferHud.TextEffects {
	@Shadow @Final protected Minecraft minecraft;
	@Shadow protected int overlayMessageTime;
	@Shadow protected int titleTime;
	@Shadow protected int titleFadeInTime;
	@Shadow protected int titleStayTime;
	@Shadow protected int titleFadeOutTime;
	@Shadow protected int screenWidth;
	@Shadow protected int screenHeight;
	@Shadow public abstract void resetTitleTimes();

	@Unique @Nullable private TitleAnimation nls$retainedTitle;
	@Unique private boolean nls$joinTitleResetPending;
	@Unique private boolean nls$updatingRetainedTimes;

	@Override
	public void nls$finishTextTransfer() {
		TitleAnimation animation = this.nls$retainedTitle;
		TitleAnimation limited = null;
		if (this.titleTime > 0) {
			float partialTick = this.minecraft.getFrameTime();
			if (PlaceholderWorld.active()) {
				partialTick = io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop.partialTick(partialTick);
			}
			limited = TitleAnimation.limit(
				animation == null ? this.titleTime : animation.remainingAtTick(this.titleTime),
				animation == null ? this.titleFadeInTime : animation.fadeIn(),
				animation == null ? this.titleStayTime : animation.stay(),
				animation == null ? this.titleFadeOutTime : animation.fadeOut(),
				partialTick
			);
		}
		this.nls$updatingRetainedTimes = true;
		try {
			this.resetTitleTimes();
		} finally {
			this.nls$updatingRetainedTimes = false;
		}
		this.nls$retainedTitle = limited;
		this.nls$joinTitleResetPending = limited != null;
		if (limited != null) {
			this.titleFadeInTime = limited.fadeIn();
			this.titleStayTime = limited.stay();
			this.titleFadeOutTime = limited.fadeOut();
			this.titleTime = limited.ticks();
		}
		this.overlayMessageTime = Math.min(this.overlayMessageTime, 60);
	}

	@Override
	public boolean nls$consumeJoinTitleReset() {
		if (!this.nls$joinTitleResetPending) return false;
		this.nls$joinTitleResetPending = false;
		return this.nls$retainedTitle != null && this.titleTime > 0;
	}

	@Inject(method = "setTitles", at = @At("HEAD"))
	private void nls$releaseTitleOnSet(
		@Nullable final ITextComponent title,
		@Nullable final ITextComponent subtitle,
		final int fadeIn,
		final int stay,
		final int fadeOut,
		final CallbackInfo ci
	) {
		this.nls$retainedTitle = null;
		this.nls$joinTitleResetPending = false;
	}

	@Inject(method = "resetTitleTimes", at = @At("HEAD"))
	private void nls$releaseTitleOnReset(final CallbackInfo ci) {
		if (!this.nls$updatingRetainedTimes) {
			this.nls$retainedTitle = null;
			this.nls$joinTitleResetPending = false;
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void nls$expireTitleAnimation(final CallbackInfo ci) {
		if (this.titleTime <= 0) {
			this.nls$retainedTitle = null;
			this.nls$joinTitleResetPending = false;
		}
	}

	@Inject(method = "onDisconnected", at = @At("HEAD"), cancellable = true)
	private void nls$retainTransferOverlays(final CallbackInfo ci) {
		if (TransferHud.retained()) {
			ci.cancel();
		}
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void nls$drawVanillaHudOverlay(
		final MatrixStack poseStack, final float partialTicks, final CallbackInfo ci
	) {
		if ((Object) this instanceof net.minecraftforge.client.gui.ForgeIngameGui) return;
		if (ClientUi.screen(this.minecraft) instanceof WorldLoadProgressScreen
			|| ClientUi.screen(this.minecraft) instanceof DownloadTerrainScreen) {
			return;
		}
		if (NoLoadingScreen.shouldDrawOverlay()) {
			LoadingHud.draw(poseStack, this.screenWidth, this.screenHeight, NoLoadingScreen.overlayTracker());
		}
	}
}
