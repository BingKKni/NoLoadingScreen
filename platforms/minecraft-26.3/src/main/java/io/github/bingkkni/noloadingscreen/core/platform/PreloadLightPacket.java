package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.BitSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;

/** 26.3 预加载光照包位掩码编码适配（使用 ByteBufCodecs.BIT_SET）。 */
final class PreloadLightPacket {
	private PreloadLightPacket() {}

	static void writeMask(final FriendlyByteBuf buffer, final BitSet mask) {
		ByteBufCodecs.BIT_SET.encode(buffer, mask);
	}
}
