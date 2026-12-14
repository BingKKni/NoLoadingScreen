package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.injection.Group;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 接管本地 /nls 命令并在加载期拦截外发聊天与临时绑定占位世界。 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	// 防止 /nls 打开配置页后被关闭聊天逻辑清屏（旧路径）
	@Group(name = "nls$chatClose", min = 1)
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0)
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

	// 防止 /nls 打开配置页后被关闭聊天逻辑清屏（26.2+ Gui 路径）
	@Group(name = "nls$chatClose", min = 1)
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0, remap = false)
	private boolean nls$closeHudChat(final Gui client, final Screen next) {
		return next != null || ClientUi.screen(Minecraft.getInstance()) == (Object) this;
	}

	@Shadow protected EditBox input;

	// 优先执行本地 /nls 命令，并在加载期拦截外发消息
	@WrapMethod(method = "handleChatInput")
	private void nls$blockLoadingChat(
		final String message, final boolean addToRecent, final Operation<Void> original
	) {
		String trimmed = message.strip();
		if (SettingsCommand.matches(trimmed)) {
			Minecraft minecraft = Minecraft.getInstance();
			if (addToRecent) ClientUi.chat(minecraft).addRecentChat(trimmed);
			// 清空输入框，避免切屏后残留草稿
			if (this.input != null) this.input.setValue("");
			SettingsCommand.execute(trimmed);
			return;
		}
		if (!message.isBlank() && NoLoadingScreen.blockOutgoingMessage(message.stripLeading().startsWith("/"))) {
			return;
		}
		if (!NoLoadingScreen.isLoading()) original.call(message, addToRecent);
	}

	// 加载期初始化聊天框时临时绑定占位世界
	@WrapMethod(method = "init")
	private void nls$initLoadingChat(final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call();
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 加载期点击聊天框时临时绑定占位世界
	@WrapMethod(method = "mouseClicked")
	private boolean nls$loadingChatClick(
		final MouseButtonEvent event, final boolean doubleClick, final Operation<Boolean> original
	) {
		boolean bound = PlaceholderWorld.bind();
		try {
			return original.call(event, doubleClick);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
