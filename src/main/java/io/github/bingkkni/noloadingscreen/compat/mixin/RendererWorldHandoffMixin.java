package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 切换世界前先解绑旧世界，避免 Sodium 重复重建旧世界区块。 */
@Mixin(LevelExtractor.class)
public abstract class RendererWorldHandoffMixin {
	@Shadow private @Nullable ClientLevel level;

	// 换入新世界前先传 null 解绑旧世界
	@WrapMethod(method = "setLevel")
	private void nls$detachBeforeWorldReplacement(
		final @Nullable ClientLevel incoming, final Operation<Void> original
	) {
		if (this.level != null
			&& incoming != null
			&& this.level != incoming
			&& NoLoadingScreen.acceleratesLoading()) {
			original.call((Object) null);
		}
		original.call(incoming);
	}
}
