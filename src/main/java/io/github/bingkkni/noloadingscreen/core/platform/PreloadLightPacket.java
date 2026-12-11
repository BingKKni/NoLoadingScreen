package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.BitSet;
import net.minecraft.network.FriendlyByteBuf;

final class PreloadLightPacket {
	private PreloadLightPacket() {}

	static void writeMask(final FriendlyByteBuf buffer, final BitSet mask) {
		buffer.writeBitSet(mask);
	}
}
