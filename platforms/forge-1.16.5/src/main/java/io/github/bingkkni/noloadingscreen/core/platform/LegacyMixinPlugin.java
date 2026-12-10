package io.github.bingkkni.noloadingscreen.core.platform;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Initializes the bundled Java 8 injectors before the client Mixins are prepared. */
public final class LegacyMixinPlugin implements IMixinConfigPlugin {
	@Override
	public void onLoad(final String mixinPackage) {
		MixinExtrasBootstrap.init();
	}

	@Override public String getRefMapperConfig() { return null; }
	@Override public boolean shouldApplyMixin(final String target, final String mixin) { return true; }
	@Override public void acceptTargets(final Set<String> mine, final Set<String> others) {}
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(final String target, final ClassNode node, final String mixin, final IMixinInfo info) {}
	@Override public void postApply(final String target, final ClassNode node, final String mixin, final IMixinInfo info) {}
}
