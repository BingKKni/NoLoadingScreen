package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.GameSettings;
import net.minecraft.client.renderer.WorldRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Caps synthetic placeholder view-frustum allocation when no third-party chunk renderer replaces WorldRenderer. */
@Mixin(WorldRenderer.class)
public abstract class VanillaWorldRendererDistanceMixin {
	@Redirect(
		method = {"allChanged", "setupRender"},
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/GameSettings;renderDistance:I",
			opcode = Opcodes.GETFIELD
		),
		require = 1
	)
	private int nls$smallVanillaSyntheticViewDistance(final GameSettings settings) {
		int actual = settings.renderDistance;
		return NoLoadingScreenConfig.effective().enabled && PlaceholderWorld.syntheticActive()
			? PlaceholderWorld.syntheticViewRadius(actual)
			: actual;
	}
}
