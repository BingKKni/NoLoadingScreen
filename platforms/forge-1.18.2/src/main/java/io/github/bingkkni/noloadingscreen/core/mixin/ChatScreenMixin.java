package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** 拦截 1.18.2 聊天界面，本地处理 /nls 指令并屏蔽加载期外发消息。 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	// 仅在仍位于当前聊天页时允许关闭界面
	@WrapWithCondition(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private boolean nls$closeChat(final Minecraft client, final Screen next) {
		return next != null || ClientUi.screen(client) == (Object) this;
	}

	@Shadow protected EditBox input;
	@Unique private boolean nls$keepChatOpen;

	// 拦截聊天提交，优先执行 /nls 并阻止加载期发送
	@WrapOperation(
		method = "keyPressed",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/ChatScreen;sendMessage(Ljava/lang/String;)V"
		)
	)
	private void nls$handleChatSubmit(
		final ChatScreen self, final String message, final Operation<Void> original
	) {
		this.nls$keepChatOpen = false;
		String trimmed = message.strip();
		if (SettingsCommand.matches(trimmed)) {
			ClientUi.chat(Minecraft.getInstance()).addRecentChat(trimmed);
			if (this.input != null) this.input.setValue("");
			SettingsCommand.execute(trimmed);
			return;
		}
		if (!message.isBlank() && NoLoadingScreen.blockOutgoingMessage(message.stripLeading().startsWith("/"))) {
			this.nls$keepChatOpen = true;
			return;
		}
		if (NoLoadingScreen.isLoading()) {
			this.nls$keepChatOpen = true;
			return;
		}
		original.call(self, message);
	}

	// 已打开设置页或消息被拦时，跳过关闭聊天框的 setScreen(null)
	@WrapOperation(
		method = "keyPressed",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"
		)
	)
	private void nls$preserveOpenedSettingsOrBlockedChat(
		final Minecraft minecraft, final @Nullable Screen screen, final Operation<Void> original
	) {
		boolean keepOpen = this.nls$keepChatOpen;
		this.nls$keepChatOpen = false;
		if (screen == null && (keepOpen || ClientUi.screen(minecraft) != (Object) this)) {
			return;
		}
		original.call(minecraft, screen);
	}

	// 聊天页初始化时临时绑定占位世界
	@WrapMethod(method = "init")
	private void nls$initLoadingChat(final Operation<Void> original) {
		boolean bound = PlaceholderWorld.bind();
		try {
			original.call();
		} finally {
			// 恢复绑定前的世界上下文
			if (bound) PlaceholderWorld.unbind();
		}
	}

	// 聊天页点击事件期间临时绑定占位世界
	@WrapMethod(method = "mouseClicked")
	private boolean nls$loadingChatClick(
		final double mouseX, final double mouseY, final int button, final Operation<Boolean> original
	) {
		boolean bound = PlaceholderWorld.bind();
		try {
			return original.call(mouseX, mouseY, button);
		} finally {
			// 恢复绑定前的世界上下文
			if (bound) PlaceholderWorld.unbind();
		}
	}
}
