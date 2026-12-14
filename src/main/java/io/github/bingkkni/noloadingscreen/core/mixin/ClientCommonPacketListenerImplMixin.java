package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截加载期聊天发包，并抑制退役占位监听器的断线提示。 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {
	// 忽略离线占位连接的断线回调
	@Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
	private void nls$ignoreOfflinePlaceholderDisconnect(final DisconnectionDetails details, final CallbackInfo ci) {
		if (((ClientCommonPacketListenerImplAccessor) this).nls$connection() instanceof PlaceholderConnection) {
			ci.cancel();
		}
	}

	// 加载期拦截聊天与命令数据包外发
	@WrapMethod(method = "send")
	private void nls$blockLoadingMessage(final Packet<?> packet, final Operation<Void> original) {
		boolean command = packet instanceof ServerboundChatCommandPacket
			|| packet instanceof ServerboundChatCommandSignedPacket;
		if ((command || packet instanceof ServerboundChatPacket)
			&& NoLoadingScreen.blockOutgoingMessage(command)) {
			return;
		}
		original.call(packet);
	}
}
