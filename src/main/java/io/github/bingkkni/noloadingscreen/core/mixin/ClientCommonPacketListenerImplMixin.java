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

/** 拦截加载期聊天发包，隔离占位监听器的断线回调。 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {
	// 保留连接层清理，在其他模组的 HEAD 注入前隔离占位监听器。
	@WrapMethod(method = "onDisconnect")
	private void nls$ignoreOfflinePlaceholderDisconnect(final DisconnectionDetails details, final Operation<Void> original) {
		if (((ClientCommonPacketListenerImplAccessor) this).nls$connection() instanceof PlaceholderConnection) return;
		original.call(details);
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
