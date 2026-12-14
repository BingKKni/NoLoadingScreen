package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.BitSet;
import net.minecraft.network.FriendlyByteBuf;

/** 光照掩码字节流写入适配。 */
final class PreloadLightPacket {
	private PreloadLightPacket() {}

	static void writeMask(final FriendlyByteBuf buffer, final BitSet mask) {
		buffer.writeBitSet(mask);
	}
}
