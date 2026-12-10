package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import javax.annotation.Nullable;
import net.minecraft.client.gui.DialogTexts;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TranslationTextComponent;

/** Lightweight pause screen shown when pressing Escape during a placeholder scene. */
public final class LoadingPauseScreen extends Screen {
	@Nullable
	private final Runnable disconnect;

	public LoadingPauseScreen(final ITextComponent title, final NetworkManager connection) {
		this(title, new Runnable() {
			@Override
			public void run() {
				NoLoadingScreen.onDisconnected();
				connection.disconnect(new TranslationTextComponent("connect.aborted"));
				connection.handleDisconnection();
			}
		});
	}

	public LoadingPauseScreen(final ITextComponent title, @Nullable final Runnable disconnect) {
		super(title);
		this.disconnect = disconnect;
	}

	@Override
	protected void init() {
		this.addButton(new Button(
			this.width / 2 - 100,
			this.height / 2 - 24,
			200,
			20,
			new TranslationTextComponent("menu.returnToGame"),
			new Button.IPressable() {
				@Override
				public void onPress(final Button button) {
					LoadingPauseScreen.this.onClose();
				}
			}
		));
		if (this.disconnect != null) {
			this.addButton(new Button(
				this.width / 2 - 100,
				this.height / 2 + 4,
				200,
				20,
				DialogTexts.GUI_CANCEL,
				new Button.IPressable() {
					@Override
					public void onPress(final Button button) {
						button.active = false;
						LoadingPauseScreen.this.disconnect.run();
					}
				}
			));
		}
	}

	@Override
	public void render(final MatrixStack poseStack, final int mouseX, final int mouseY, final float partialTicks) {
		this.renderBackground(poseStack);
		drawCenteredString(poseStack, this.font, this.title, this.width / 2, this.height / 2 - 50, 0xFFFFFF);
		super.render(poseStack, mouseX, mouseY, partialTicks);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
