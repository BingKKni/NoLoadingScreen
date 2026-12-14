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
import net.minecraft.client.gui.GuiGraphicsExtractor;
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

/** 26.1 跨服 HUD 文本保留与加载进度叠层绘制。 */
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

	// 交接结束时限制保留标题与操作栏剩余时长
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

	// 消费一次入服后标题重置标记，确认当前仍有保留标题
	@Override
	public boolean nls$consumeJoinTitleReset() {
		if (!this.nls$joinTitleResetPending) return false;
		this.nls$joinTitleResetPending = false;
		return this.nls$retainedTitle != null && this.titleTime > 0;
	}

	// 新标题或显式清空时释放保留标题动画
	@Inject(method = {"setTitle", "setTimes", "clearTitles", "resetTitleTimes"}, at = @At("HEAD"))
	private void nls$releaseTitleAnimation(final CallbackInfo ci) {
		this.nls$retainedTitle = null;
		this.nls$joinTitleResetPending = false;
	}

	// 标题倒计时归零后清理保留动画状态
	@Inject(method = "tick()V", at = @At("TAIL"))
	private void nls$expireTitleAnimation(final CallbackInfo ci) {
		if (this.titleTime <= 0) {
			this.nls$retainedTitle = null;
			this.nls$joinTitleResetPending = false;
		}
	}

	// 占位期间忽略游戏冻结以维持标题与操作栏平滑插值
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

	// 用保留标题曲线覆写透明度计算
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

	// 跨服保留期间断线不清空聊天栏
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

	// 跨服保留期间断线不重置 Boss 血条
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

	// 跨服保留期间断线不重置玩家列表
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

	// 跨服保留期间断线保留标题动画状态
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

	// HUD 提取末尾切新图层绘制可选加载进度叠层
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
