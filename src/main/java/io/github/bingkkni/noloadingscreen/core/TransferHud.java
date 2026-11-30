package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;

/** Retains HUD state across server reconfiguration and hands text animations off cleanly. */
public final class TransferHud {
	private static boolean retained;

	private TransferHud() {}

	public static void retain() {
		retained = true;
	}

	public static boolean retained() {
		return retained;
	}

	/** Clears old-server overlays once the new world arrives while letting titles and actionbar finish. */
	public static void worldArriving(final Minecraft minecraft) {
		if (!retained) return;
		retained = false;
		ClientUi.resetTransferOverlays(minecraft);
		TextEffects effects = ClientUi.hudTextEffects(minecraft);
		if (effects != null) effects.nls$finishTextTransfer();
	}

	/** Ignores a single boilerplate resetTitles packet emitted during initial chunk reception. */
	public static boolean consumeJoinTitleReset(final Minecraft minecraft) {
		TextEffects effects = ClientUi.hudTextEffects(minecraft);
		return effects != null && effects.nls$consumeJoinTitleReset();
	}

	public static void disconnect() {
		retained = false;
	}

	public interface TextEffects {
		void nls$finishTextTransfer();

		boolean nls$consumeJoinTitleReset();
	}
}
