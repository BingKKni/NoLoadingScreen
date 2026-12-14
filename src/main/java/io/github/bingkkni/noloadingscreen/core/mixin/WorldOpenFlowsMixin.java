package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 接管单人世界资源准备阶段，支持预加载渲染与取消时安全释放存档锁。 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
	@Shadow @Final private Minecraft minecraft;

	// 开始加载存档数据时启动只读预加载准备
	@Inject(method = "openWorldLoadLevelStem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V", shift = At.Shift.AFTER))
	private void nls$preparingResources(
		final LevelStorageSource.LevelStorageAccess access,
		final Dynamic<?> levelDataTag,
		final boolean safeMode,
		final Runnable onCancel,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onPreparingResources(access, levelDataTag);
	}

	// 在 managedBlock 等待数据包加载期间按帧驱动占位渲染
	@WrapOperation(method = "loadWorldDataBlocking", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"))
	private void nls$interactiveResourceWait(final Minecraft minecraft, final BooleanSupplier done, final Operation<Void> original) {
		if (!NoLoadingScreen.preparingResources()) {
			original.call(minecraft, done);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			// 保持原版 managedBlock 调度顺序，仅在未取消时按帧渲染
			original.call(minecraft, (BooleanSupplier) () -> {
				if (done.getAsBoolean()) return true;
				if (!NoLoadingScreen.preparationCancelled()) {
					LoadingWaitLoop.frameIfDue(minecraft);
				}
				return done.getAsBoolean();
			});
		} finally {
			LoadingWaitLoop.end();
		}
	}

	// 准备阶段被取消时关闭 WorldStem 与存档锁，中止兼容性检查
	@WrapOperation(
		method = "openWorldLoadLevelStem",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/worldselection/WorldOpenFlows;openWorldCheckWorldStemCompatibility(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;Lnet/minecraft/server/WorldStem;Lnet/minecraft/server/packs/repository/PackRepository;Ljava/lang/Runnable;)V"
		)
	)
	private void nls$abortCancelledPreparation(
		final WorldOpenFlows flows,
		final LevelStorageSource.LevelStorageAccess access,
		final WorldStem stem,
		final PackRepository packs,
		final Runnable onCancel,
		final Operation<Void> original
	) {
		if (NoLoadingScreen.consumeCancelledPreparation()) {
			stem.close();
			access.safeClose();
			return;
		}
		original.call(flows, access, stem, packs, onCancel);
	}

	// 准备阶段被取消时弹出数据包并释放存档锁，中止进图
	@Inject(method = "openWorldDoLoad", at = @At("HEAD"), cancellable = true)
	private void nls$abortCancelledDoLoad(
		final LevelStorageSource.LevelStorageAccess access,
		final WorldStem stem,
		final PackRepository packs,
		final CallbackInfo ci
	) {
		if (NoLoadingScreen.consumeCancelledPreparation()) {
			this.minecraft.getDownloadedPackSource().popAll();
			stem.close();
			access.safeClose();
			ci.cancel();
		}
	}
}
