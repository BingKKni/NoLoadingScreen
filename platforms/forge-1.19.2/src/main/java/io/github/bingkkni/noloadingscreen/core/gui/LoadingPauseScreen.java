package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Lightweight pause screen shown when pressing Escape during a placeholder scene (1.18.2 - 1.19.2). */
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
			new Button(
				this.width / 2 - 100,
				this.height / 2 - 24,
				200,
				20,
				ClientUi.translatable("menu.returnToGame"),
				button -> this.onClose()
			)
		);
		if (this.disconnect != null) {
			this.addRenderableWidget(
				new Button(
					this.width / 2 - 100,
					this.height / 2 + 4,
					200,
					20,
					ClientUi.translatable("menu.disconnect"),
					button -> {
						button.active = false;
						this.disconnect.run();
					}
				)
			);
		}
	}

	@Override
	public void render(final PoseStack poseStack, final int mouseX, final int mouseY, final float partialTick) {
		this.renderBackground(poseStack);
		GuiComponent.drawCenteredString(poseStack, this.font, this.title, this.width / 2, 40, 0xFFFFFFFF);
		super.render(poseStack, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
