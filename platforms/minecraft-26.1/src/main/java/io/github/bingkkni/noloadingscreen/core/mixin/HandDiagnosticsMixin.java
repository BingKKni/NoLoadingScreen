package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 只读统计第一人称手部与手臂渲染次数，不改变可见性决策。 */
@Mixin(ItemInHandRenderer.class)
public abstract class HandDiagnosticsMixin {
    // 统计双手渲染进入次数
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"))
    private void nls$recordHands(final CallbackInfo ci) {
        ClientDiagnostics.count("hands");
    }

    // 统计双手渲染返回次数
    @Inject(method = "renderHandsWithItems", at = @At("RETURN"))
    private void nls$recordHandsReturn(final CallbackInfo ci) {
        ClientDiagnostics.count("handsReturned");
    }

    // 统计手臂渲染返回次数
    @Inject(method = "renderPlayerArm", at = @At("RETURN"))
    private void nls$recordArmReturn(final CallbackInfo ci) {
        ClientDiagnostics.count("armsReturned");
    }

    // 统计手臂渲染进入次数
    @Inject(method = "renderPlayerArm", at = @At("HEAD"))
    private void nls$recordArm(final CallbackInfo ci) {
        ClientDiagnostics.count("arms");
    }
}
