package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 合成空占位世界时缩小有效视距，避免分配完整渲染区段图。 */
@Mixin(Options.class)
public abstract class OptionsMixin {
	// 合成占位场景返回较小视距，不修改真实配置也不缩小保留世界
	@ModifyReturnValue(method = "getEffectiveRenderDistance", at = @At("RETURN"))
	private int nls$smallSyntheticView(final int original) {
		return NoLoadingScreenConfig.effective().enabled && PlaceholderWorld.syntheticActive()
			? PlaceholderWorld.syntheticViewRadius(original)
			: original;
	}
}
