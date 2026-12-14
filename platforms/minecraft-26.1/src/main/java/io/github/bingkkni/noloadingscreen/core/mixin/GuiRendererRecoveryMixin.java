package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import io.github.bingkkni.noloadingscreen.core.platform.FrameAbort;
import java.util.List;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/** 帧中断时仅清理 GuiRenderer 未完成的 CPU 网格，不关闭共享后端。 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererRecoveryMixin implements FrameAbort {
	@Shadow @Final private List<?> draws;
	@Shadow @Final private List<? extends AutoCloseable> meshesToDraw;
	@Shadow @Final @Mutable private ByteBufferBuilder byteBufferBuilder;
	@Shadow private BufferBuilder bufferBuilder;
	@Shadow private net.minecraft.client.gui.navigation.ScreenRectangle previousScissorArea;
	@Shadow private com.mojang.blaze3d.pipeline.RenderPipeline previousPipeline;
	@Shadow private net.minecraft.client.gui.render.TextureSetup previousTextureSetup;
	@Shadow @Final private GuiRenderState renderState;
	@Shadow private int firstDrawIndexAfterBlur;
	@Shadow protected abstract void invalidateItemAtlas();

	// 释放未提交网格并重建缓冲池，清空残余绘制状态
	@Override public void nls$abortFrame() {
		try {
			// Result.close 幂等，已由 recordDraws 关闭的网格也可安全重调
			for (AutoCloseable mesh : meshesToDraw) mesh.close();
		} catch (Exception failure) { throw new IllegalStateException("Could not release GUI meshes", failure); }
		meshesToDraw.clear();
		draws.clear();
		bufferBuilder = null;
		previousScissorArea = null;
		previousPipeline = null;
		previousTextureSetup = null;
		// discard 会残留未完成写入字节，直接替换独占缓冲池彻底复位
		byteBufferBuilder.close();
		byteBufferBuilder = new ByteBufferBuilder(786432);
		renderState.reset();
		firstDrawIndexAfterBlur = Integer.MAX_VALUE;
		invalidateItemAtlas();
	}
}
