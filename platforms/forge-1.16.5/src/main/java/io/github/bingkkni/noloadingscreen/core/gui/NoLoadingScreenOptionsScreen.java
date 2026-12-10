package io.github.bingkkni.noloadingscreen.core.gui;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.AbstractOption;
import net.minecraft.client.GameSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.gui.DialogTexts;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SettingsScreen;
import net.minecraft.client.gui.widget.Widget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.client.gui.widget.list.OptionsRowList;
import net.minecraft.client.settings.BooleanOption;
import net.minecraft.util.IReorderingProcessor;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;

/** Two-column vanilla options screen with centered scenario group headers and multiline tooltips (1.16.5). */
public class NoLoadingScreenOptionsScreen extends SettingsScreen {
	private static final int TOOLTIP_WRAP_WIDTH = 200;

	private final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private OptionsRowList list;

	public NoLoadingScreenOptionsScreen(@Nullable final Screen lastScreen) {
		super(
			lastScreen,
			Minecraft.getInstance().options,
			new TranslationTextComponent("noloadingscreen.options.title")
		);
	}

	@Override
	protected void init() {
		this.list = new OptionsRowList(
			this.minecraft, this.width, this.height, 32, this.height - 32, 25
		);

		addCategoryHeader("master");
		this.list.addSmall(
			toggle(
				"enabled",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.enabled;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.enabled = value.booleanValue();
					}
				}
			),
			toggle(
				"loadingOverlay",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.loadingOverlay;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.loadingOverlay = value.booleanValue();
					}
				}
			)
		);

		config.normalize();
		addCategoryHeader("singleplayer");
		this.list.addSmall(
			toggle(
				"loadWorld",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.loadWorld;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.setLoadWorld(value.booleanValue());
					}
				}
			),
			toggle(
				"preloadMode",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.loadWorld && config.preloadMode;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.setPreloadMode(value.booleanValue());
					}
				}
			)
		);
		this.list.addSmall(
			toggle(
				"loadNewDimension",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.loadNewDimension;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.loadNewDimension = value.booleanValue();
					}
				}
			),
			toggle(
				"saveWorld",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.saveWorld;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.saveWorld = value.booleanValue();
					}
				}
			)
		);

		addCategoryHeader("multiplayer");
		this.list.addSmall(
			toggle(
				"joinServer",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.joinServer;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.joinServer = value.booleanValue();
					}
				}
			),
			toggle(
				"loadNewWorld",
				new BooleanSupplier() {
					@Override
					public boolean getAsBoolean() {
						return config.loadNewWorld;
					}
				},
				new Consumer<Boolean>() {
					@Override
					public void accept(final Boolean value) {
						config.loadNewWorld = value.booleanValue();
					}
				}
			)
		);

		this.children.add(this.list);
		this.addButton(new Button(
			this.width / 2 - 100,
			this.height - 27,
			200,
			20,
			DialogTexts.GUI_DONE,
			new Button.IPressable() {
				@Override
				public void onPress(final Button button) {
					NoLoadingScreenOptionsScreen.this.onClose();
				}
			}
		));
	}

	private void addCategoryHeader(final String categoryKey) {
		this.list.addBig(new CategoryHeaderOption("noloadingscreen.options.category." + categoryKey));
	}

	private AbstractOption toggle(
		final String key,
		final BooleanSupplier getter,
		final Consumer<Boolean> setter
	) {
		final ITextComponent tooltip = new TranslationTextComponent("noloadingscreen.option." + key + ".tooltip");
		return new BooleanOption(
			"noloadingscreen.option." + key,
			new Predicate<GameSettings>() {
				@Override
				public boolean test(final GameSettings settings) {
					return getter.getAsBoolean();
				}
			},
			new BiConsumer<GameSettings, Boolean>() {
				@Override
				public void accept(final GameSettings settings, final Boolean value) {
					setter.accept(value);
				}
			}
		) {
			@Override
			public Widget createButton(final GameSettings settings, final int x, final int y, final int width) {
				this.setTooltip(splitMultilineTooltip(NoLoadingScreenOptionsScreen.this.font, tooltip));
				return super.createButton(settings, x, y, width);
			}
		};
	}

	public static List<IReorderingProcessor> splitMultilineTooltip(
		final FontRenderer font, final ITextComponent tooltip
	) {
		String[] paragraphs = tooltip.getString().split("\n", -1);
		List<IReorderingProcessor> lines = new ArrayList<IReorderingProcessor>(paragraphs.length * 2);
		for (String paragraph : paragraphs) {
			lines.addAll(font.split(new StringTextComponent(paragraph), TOOLTIP_WRAP_WIDTH));
		}
		return lines;
	}

	public OptionsRowList optionList() {
		return this.list;
	}

	@Override
	public void render(final MatrixStack poseStack, final int mouseX, final int mouseY, final float partialTicks) {
		this.renderBackground(poseStack);
		this.list.render(poseStack, mouseX, mouseY, partialTicks);
		drawCenteredString(poseStack, this.font, this.title, this.width / 2, 15, 0xFFFFFF);
		super.render(poseStack, mouseX, mouseY, partialTicks);
		List<IReorderingProcessor> tooltip = tooltipAt(this.list, mouseX, mouseY);
		if (tooltip != null) {
			this.renderTooltip(poseStack, tooltip, mouseX, mouseY);
		}
	}

	@Override
	public void removed() {
		this.config.save();
		super.removed();
	}

	@Override
	public void onClose() {
		this.config.save();
		super.onClose();
	}

	private static final class CategoryHeaderOption extends AbstractOption {
		CategoryHeaderOption(final String translationKey) {
			super(translationKey);
		}

		@Override
		public Widget createButton(final GameSettings settings, final int x, final int y, final int width) {
			return new CenteredHeaderWidget(x, y, width, 20, this.getCaption());
		}
	}

	private static final class CenteredHeaderWidget extends Widget {
		CenteredHeaderWidget(final int x, final int y, final int width, final int height, final ITextComponent label) {
			super(x, y, width, height, label);
			this.active = false;
		}

		@Override
		public void renderButton(
			final MatrixStack poseStack, final int mouseX, final int mouseY, final float partialTicks
		) {
			FontRenderer font = Minecraft.getInstance().font;
			drawCenteredString(
				poseStack,
				font,
				this.getMessage(),
				this.x + this.width / 2,
				this.y + (this.height - 8) / 2 + 2,
				0xFFFFFF
			);
		}

		@Override
		public boolean mouseClicked(final double mouseX, final double mouseY, final int button) {
			return false;
		}

		@Override
		public void playDownSound(final SoundHandler handler) {}
	}
}
