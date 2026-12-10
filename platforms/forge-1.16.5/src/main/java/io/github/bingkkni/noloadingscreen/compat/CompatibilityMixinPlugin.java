package io.github.bingkkni.noloadingscreen.compat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Enables non-intrusive vanilla-targeted compatibility mixins and yields replaced WorldRenderer hooks to Sodium ports. */
public final class CompatibilityMixinPlugin implements IMixinConfigPlugin {
	@Override
	public void onLoad(final String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(
		final String target, final ClassNode node, final String mixin, final IMixinInfo info
	) {}

	@Override
	public void postApply(
		final String target, final ClassNode node, final String mixin, final IMixinInfo info
	) {}

	@Override
	public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
		if (mixinClassName.endsWith(".RetainedEntityVisibilityMixin")
			|| mixinClassName.endsWith(".RetainedBlockEntityVisibilityMixin")) {
			return enableForMod(EntityCullingCompatibility.MOD_ID, mixinClassName);
		}
		if (mixinClassName.endsWith(".RendererWorldHandoffMixin")) {
			return enableForRenderer(mixinClassName);
		}
		if (mixinClassName.endsWith(".VanillaWorldRendererDistanceMixin")) {
			return !SodiumCompatibility.enabled();
		}
		return false;
	}

	private static boolean enableForRenderer(final String mixinClassName) {
		for (String modId : SodiumCompatibility.RENDERER_MOD_IDS) {
			if (enableForMod(modId, mixinClassName)) return true;
		}
		return false;
	}

	private static boolean enableForMod(final String modId, final String mixinClassName) {
		Optional<String> version = CompatibilityProbe.modVersion(modId);
		if (!version.isPresent()) return false;
		String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
		CompatibilityProbe.LOGGER.info(
			"Applying compatibility mixin {} for {} ({})", simpleName, modId, version.get()
		);
		return true;
	}
}
