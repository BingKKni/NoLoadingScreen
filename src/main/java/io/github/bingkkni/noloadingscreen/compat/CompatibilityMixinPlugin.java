package io.github.bingkkni.noloadingscreen.compat;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Enables non-intrusive vanilla-targeted compatibility mixins when their peer mod is loaded. */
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
			return enableForMod(SodiumCompatibility.MOD_ID, mixinClassName);
		}
		return false;
	}

	private static boolean enableForMod(final String modId, final String mixinClassName) {
		var version = CompatibilityProbe.modVersion(modId);
		if (version.isEmpty()) return false;
		String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
		CompatibilityProbe.LOGGER.info(
			"Applying compatibility mixin {} for {} ({})", simpleName, modId, version.get()
		);
		return true;
	}
}
