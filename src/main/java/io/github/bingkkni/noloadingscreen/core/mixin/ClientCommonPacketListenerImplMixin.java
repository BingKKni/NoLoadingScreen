package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import org.spongepowered.asm.mixin.Mixin;

/** Blocks chat and command packets emitted from confirmation callbacks while loading. */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {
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
