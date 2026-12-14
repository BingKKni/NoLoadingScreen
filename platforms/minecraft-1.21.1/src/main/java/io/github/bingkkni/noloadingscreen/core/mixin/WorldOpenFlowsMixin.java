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

/** 1.21.1 单人读档资源准备阶段的可交互等待与取消中止挂钩。 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
	@Shadow @Final private Minecraft minecraft;

	// 开始加载存档数据时启动只读后台预取与占位场景准备
	@Inject(
		method = "openWorldLoadLevelStem",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;forceSetScreen(Lnet/minecraft/client/gui/screens/Screen;)V",
			shift = At.Shift.AFTER
		)
	)
	private void nls$preparingResources(
		final LevelStorageSource.LevelStorageAccess access,
		final Dynamic<?> levelDataTag,
		final boolean safeMode,
		final Runnable onCancel,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onPreparingResources(access, levelDataTag);
	}

	// 阻塞等待数据包加载期间定时驱动等待帧以保持交互响应
	@WrapOperation(
		method = "loadWorldDataBlocking",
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
			// 资源等待结束关闭等待循环
			LoadingWaitLoop.end();
		}
	}

	// 若用户在准备阶段取消，关闭 stem 与存档锁并跳过兼容性检查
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

	// 若在进入实际载入前已取消，回收资源包、stem 与存档锁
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
