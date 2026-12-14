package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截 1.19.2 WorldOpenFlows 读档与建图入口，在加载 WorldStem 时按帧刷新占位场景。 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
	// 旧档打开入口，标记开始准备世界资源
	@Inject(
		method = "loadLevel",
		at = @At("HEAD")
	)
	private void nls$preparingResources(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null);
	}

	// 新建世界入口，标记开始准备新建世界资源
	@Inject(method = {"createFreshLevel", "createLevelFromExistingSettings"}, at = @At("HEAD"))
	private void nls$preparingCreation(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null, true);
	}

	// 等待 WorldStem 构建期间按帧驱动占位渲染
	@WrapOperation(
		method = "loadWorldStem(Lnet/minecraft/server/WorldLoader$PackConfig;Lnet/minecraft/server/WorldLoader$WorldDataSupplier;)Lnet/minecraft/server/WorldStem;",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"
		)
	)
	private void nls$interactiveResourceWait(
		final Minecraft minecraft, final BooleanSupplier done, final Operation<Void> original
	) {
		if (!NoLoadingScreen.preparingResources()) {
			original.call(minecraft, done);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(minecraft, (BooleanSupplier) () -> {
				if (done.getAsBoolean()) return true;
				if (!NoLoadingScreen.preparationCancelled()) {
					LoadingWaitLoop.frameIfDue(minecraft);
				}
				return done.getAsBoolean();
			});
		} finally {
			// 退出资源准备等待循环
			LoadingWaitLoop.end();
		}
	}
}
