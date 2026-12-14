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
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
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

/** 1.21.11 保留跨服 HUD 文字动画并绘制可选加载叠层。 */
@Mixin(Gui.class)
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

	// 切服结束时限制残留标题与动作栏时长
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

	// 消费一次进服初始标题重置标记
	@Override
	public boolean nls$consumeJoinTitleReset() {
		if (!this.nls$joinTitleResetPending) return false;
		this.nls$joinTitleResetPending = false;
		return this.nls$retainedTitle != null && this.titleTime > 0;
	}

	// 服务端下发新标题或清理指令时放弃保留动画
	@Inject(method = {"setTitle", "setTimes", "clearTitles", "resetTitleTimes"}, at = @At("HEAD"))
	private void nls$releaseTitleAnimation(final CallbackInfo ci) {
		this.nls$retainedTitle = null;
		this.nls$joinTitleResetPending = false;
	}

	// 标题倒计时归零时清理保留状态
	@Inject(method = "tick()V", at = @At("TAIL"))
	private void nls$expireTitleAnimation(final CallbackInfo ci) {
		if (this.titleTime <= 0) {
			this.nls$retainedTitle = null;
			this.nls$joinTitleResetPending = false;
		}
	}

	// 占位阶段按非冻结插值计算标题与动作栏透明度
	@WrapOperation(
		method = {"renderTitle", "renderOverlayMessage"},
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

	// 使用保留标题动画覆盖原版透明度计算
	@ModifyExpressionValue(
		method = "renderTitle",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(III)I")
	)
	private int nls$retainedTitleAlpha(
		final int original, final GuiGraphics graphics, final DeltaTracker tracker
	) {
		return this.nls$retainedTitle == null
			? original
			: this.nls$retainedTitle.alpha(
				this.titleTime, tracker.getGameTimeDeltaPartialTick(PlaceholderWorld.active())
			);
	}

	// 跨服保留 HUD 期间断连不清空聊天栏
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

	// 跨服保留 HUD 期间断连不重置 Boss 血条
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

	// 跨服保留 HUD 期间断连不重置玩家列表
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

	// 跨服保留 HUD 期间断连不清空标题状态
	@WrapOperation(
		method = "onDisconnected",
		at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;clearTitles()V"),
			@At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;resetTitleTimes()V")
		}
	)
	private void nls$keepTitleAnimation(final Gui gui, final Operation<Void> original) {
		if (!TransferHud.retained()) original.call(gui);
	}

	// 在 HUD 顶层绘制加载进度叠层（1.21.11 需先切新 stratum）
	@Inject(method = "render", at = @At("TAIL"))
	private void nls$drawLoadingOverlay(
		final GuiGraphics graphics, final DeltaTracker deltaTracker, final CallbackInfo ci
	) {
		if (ClientUi.screen(Minecraft.getInstance()) instanceof LevelLoadingScreen) return;
		if (!NoLoadingScreen.shouldDrawOverlay()) return;
		graphics.nextStratum();
		LoadingHud.draw(new LoadingCanvas(graphics), NoLoadingScreen.overlayTracker());
	}
}
