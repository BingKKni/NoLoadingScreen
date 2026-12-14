package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** 双列设置页共享布局与配置保存逻辑。 */
abstract class ScenarioOptionsScreen extends OptionsScreenBase {
	private final Screen lastScreen;
	protected final NoLoadingScreenConfig config = NoLoadingScreenConfig.get();
	private final boolean submenu;

	protected ScenarioOptionsScreen(final Screen lastScreen, final String titleKey, final boolean submenu) {
		super(titleKey);
		this.lastScreen = lastScreen;
		this.submenu = submenu;
	}

	@Override
	protected final void init() {
		config.normalize();
		this.headers.clear();
		addScenarioOptions();
		int backWidth = Math.min(200, this.width - 20);
		Component label = this.submenu ? optionText("options.back") : CommonComponents.GUI_DONE;
		Component tooltip = this.submenu ? optionText("options.back.tooltip") : null;
		addActionButton(this.width / 2 - backWidth / 2, this.height - 27, backWidth, label, tooltip, this::onClose);
	}

	protected abstract void addScenarioOptions();

	protected final void header(final String key, final int y) {
		this.headers.put(y, optionText("options.category." + key));
	}

	protected final void submenu(final String key, final int column, final int y, final Runnable open) {
		int buttonWidth = buttonWidth();
		addActionButton(columnX(column, buttonWidth), y, buttonWidth,
			optionText("option." + key), optionText("option." + key + ".tooltip"), open);
	}

	protected final void toggle(final String key, final int column, final int y, final boolean value,
		final boolean active, final Consumer<Boolean> change) {
		int buttonWidth = buttonWidth();
		addToggleButton(columnX(column, buttonWidth), y, buttonWidth, key, value, active, change);
	}

	private int buttonWidth() {
		return Math.min(150, (this.width - 20) / 2);
	}

	private int columnX(final int column, final int buttonWidth) {
		return this.width / 2 + (column == 0 ? -buttonWidth - 5 : 5);
	}

	@Override
	public void removed() {
		config.save();
	}

	@Override
	public void onClose() {
		config.normalize();
		config.save();
		ClientUi.setScreen(this.minecraft, this.lastScreen);
	}
}
