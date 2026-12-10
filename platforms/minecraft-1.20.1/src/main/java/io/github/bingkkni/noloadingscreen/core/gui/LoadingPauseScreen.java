package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Lightweight pause screen shown when pressing Escape during a placeholder scene (1.20.1). */
public final class LoadingPauseScreen extends Screen {
	private final @Nullable Runnable disconnect;

	public LoadingPauseScreen(final Component title, final Connection connection) {
		this(title, () -> {
			NoLoadingScreen.onDisconnected();
			connection.disconnect(ClientUi.abortConnection());
			connection.handleDisconnection();
		});
	}

	public LoadingPauseScreen(final Component title, final @Nullable Runnable disconnect) {
		super(title);
		this.disconnect = disconnect;
	}

	@Override
	protected void init() {
		this.addRenderableWidget(
			Button.builder(Component.translatable("menu.returnToGame"), button -> this.onClose())
				.bounds(this.width / 2 - 100, this.height / 2 - 24, 200, 20)
				.build()
		);
		if (this.disconnect != null) {
			this.addRenderableWidget(
				Button.builder(Component.translatable("menu.disconnect"), button -> {
					button.active = false;
					this.disconnect.run();
				})
					.bounds(this.width / 2 - 100, this.height / 2 + 4, 200, 20)
					.build()
			);
		}
	}

	@Override
	public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(graphics);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 40, 0xFFFFFFFF);
		super.render(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
