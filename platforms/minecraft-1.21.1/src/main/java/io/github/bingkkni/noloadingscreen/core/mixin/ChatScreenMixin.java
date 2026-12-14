package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 1.21.1 处理本地 /nls 配置命令并在加载期拦截外发聊天消息。 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	// 避免关闭聊天框时误清已打开的新界面（如设置页）
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

	@Shadow protected EditBox input;

	// 优先执行本地 /nls 命令，加载期拦截其他外发聊天与指令
	@WrapMethod(method = "handleChatInput")
	private void nls$blockLoadingChat(
		final String message, final boolean addToRecent, final Operation<Void> original
	) {
		String trimmed = message.strip();
		if (SettingsCommand.matches(trimmed)) {
			Minecraft minecraft = Minecraft.getInstance();
			if (addToRecent) ClientUi.chat(minecraft).addRecentChat(trimmed);
			if (this.input != null) this.input.setValue("");
			SettingsCommand.execute(trimmed);
			return;
		}
		if (!message.isBlank() && NoLoadingScreen.blockOutgoingMessage(message.stripLeading().startsWith("/"))) {
			return;
		}
		if (!NoLoadingScreen.isLoading()) original.call(message, addToRecent);
	}

	// 初始化聊天界面时临时绑定占位世界并在 finally 解绑
	@WrapMethod(method = "init")
	private void nls$initLoadingChat(final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call();
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 聊天界面点击时临时绑定占位世界并在 finally 解绑
	@WrapMethod(method = "mouseClicked")
	private boolean nls$loadingChatClick(
		final double mouseX, final double mouseY, final int button, final Operation<Boolean> original
	) {
		boolean bound = PlaceholderWorld.bind();
		try {
			return original.call(mouseX, mouseY, button);
		} finally {
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
