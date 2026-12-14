package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import java.util.Collections;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelDataManager;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 保护 Forge 异步区块编译在 Minecraft.level 为空时不触发 NPE 并耗尽缓冲池。 */
@Mixin(SectionCompiler.class)
public abstract class ForgeSectionCompilerMixin {
	// 异步编译读取空 level 时回退到占位或晋升中的 ClientLevel
	@WrapOperation(
		method = "compile",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.GETFIELD
		)
	)
	private @Nullable ClientLevel nls$resolveAsyncCompileLevel(
		final Minecraft minecraft, final Operation<ClientLevel> original
	) {
		ClientLevel live = original.call(minecraft);
		if (live != null) return live;
		ClientLevel placeholder = PlaceholderWorld.currentLevel();
		return placeholder != null ? placeholder : WorldPreload.promotingLevel();
	}

	// level 仍为空时跳过 ModelDataManager 获取
	@WrapOperation(
		method = "compile",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;getModelDataManager()Lnet/minecraftforge/client/model/data/ModelDataManager;"
		)
	)
	private @Nullable ModelDataManager nls$guardNullLevelModelData(
		final @Nullable ClientLevel level, final Operation<ModelDataManager> original
	) {
		return level != null ? original.call(level) : null;
	}

	// ModelDataManager 为空时返回空映射，避免区块任务异常泄漏缓冲
	@WrapOperation(
		method = "compile",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraftforge/client/model/data/ModelDataManager;getAt(Lnet/minecraft/core/SectionPos;)Ljava/util/Map;"
		)
	)
	private Map<BlockPos, ModelData> nls$fallbackEmptyModelData(
		final @Nullable ModelDataManager manager,
		final SectionPos sectionPos,
		final Operation<Map<BlockPos, ModelData>> original
	) {
		return manager != null ? original.call(manager, sectionPos) : Collections.emptyMap();
	}
}
