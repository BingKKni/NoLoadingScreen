package io.github.bingkkni.noloadingscreen.core.mixin;

import javax.annotation.Nullable;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(WorldRenderer.class)
public interface WorldRendererAccessor {
	@Invoker("countRenderedChunks")
	int nls$countRenderedChunks();

	@Accessor("generateClouds")
	void nls$setGenerateClouds(boolean generateClouds);

	@Nullable
	@Accessor("cloudBuffer")
	VertexBuffer nls$cloudBuffer();
}
