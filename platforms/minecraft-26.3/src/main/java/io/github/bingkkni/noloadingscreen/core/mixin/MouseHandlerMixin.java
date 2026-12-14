package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;

/** 26.3 鼠标按键与滚轮回调占位绑定（输入调度已迁至 SDLEventHandler）。 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	// 按键回调期间临时绑定占位世界并在 finally 解绑
	@WrapMethod(method = "onButton")
	private void nls$bindPlaceholderButton(final long handle, final MouseButtonInfo buttonInfo, final int action, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, buttonInfo, action);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 滚轮回调临时绑定占位世界，复用原版快捷栏切槽且不发网络包
	@WrapMethod(method = "onScroll")
	private void nls$scrollPlaceholder(final long handle, final double x, final double y, final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call(handle, x, y);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
