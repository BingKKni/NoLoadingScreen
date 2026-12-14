package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.ScreenTransitions;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 保留 1.18.2–1.19.2 转场 HUD 文本动画并在原版 HUD 尾部绘制加载叠加层。 */
@Mixin(Gui.class)
public abstract class HudMixin implements TransferHud.TextEffects {
	@Shadow @Final protected Minecraft minecraft;
	@Shadow protected int overlayMessageTime;
	@Shadow protected int titleTime;
	@Shadow protected int titleFadeInTime;
	@Shadow protected int titleStayTime;
	@Shadow protected int titleFadeOutTime;
	@Shadow public abstract void resetTitleTimes();

	@Unique private @Nullable TitleAnimation nls$retainedTitle;
	@Unique private boolean nls$joinTitleResetPending;

	// 转场结束时收束保留标题与动作栏剩余时长
	@Override
	public void nls$finishTextTransfer() {
		TitleAnimation animation = this.nls$retainedTitle;
		TitleAnimation limited = null;
		if (this.titleTime > 0) {
			float partialTick = PlaceholderWorld.active()
				? PlaceholderWorld.localPartialTick(this.minecraft.getFrameTime())
				: this.minecraft.getFrameTime();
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

	// 新标题或清空调用到达时释放保留动画
	@Inject(method = {"setTitle", "setTimes", "clear", "resetTitleTimes"}, at = @At("HEAD"))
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

	// 占位阶段替换 HUD 渲染所用 partialTick 为本地占位插值
	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float nls$placeholderHudPartialTick(final float partialTick) {
		return PlaceholderWorld.localPartialTick(partialTick);
	}

	// 替换标题透明度计算以平滑衔接转场保留动画
	@ModifyExpressionValue(
		method = "render",
		slice = @Slice(
			from = @At(value = "CONSTANT", args = "stringValue=titleAndSubtitle"),
			to = @At(value = "CONSTANT", args = "stringValue=chat")
		),
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(III)I")
	)
	private int nls$retainedTitleAlpha(final int original, final PoseStack poseStack, final float partialTick) {
		return this.nls$retainedTitle == null
			? original
			: this.nls$retainedTitle.alpha(this.titleTime, partialTick);
	}

	// 转场保留期间断线不清空实时聊天栏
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

	// 转场保留期间断线不清空 Boss 血条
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

	// 转场保留期间断线不清空玩家列表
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

	// 在 HUD 尾部按需绘制加载进度叠加层
	@Inject(method = "render", at = @At("TAIL"))
	private void nls$drawLoadingOverlay(
		final PoseStack poseStack, final float partialTick, final CallbackInfo ci
	) {
		if (ScreenTransitions.isTerrainLoadingScreen(ClientUi.screen(Minecraft.getInstance()))) return;
		if (!NoLoadingScreen.shouldDrawOverlay()) return;
		LoadingHud.draw(new LoadingCanvas(poseStack), NoLoadingScreen.overlayListener());
	}
}
