package io.github.bingkkni.noloadingscreen.core.gui;

import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.ItemSlotMouseAction;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;

/** 占位阶段纯本地生存背包界面，不触发服务端容器同步。 */
public final class LoadingInventoryScreen extends InventoryScreenAdapter {
	public LoadingInventoryScreen(final LocalPlayer player) {
		super(player);
	}

	@Override
	protected void addItemSlotMouseAction(final ItemSlotMouseAction action) {
		// 跳过会触发发包的收纳袋滚轮扩展动作
	}


	@Override
	protected void handleSlotStateChanged(final int slotId, final int containerId, final boolean newState) {
		// 本地占位容器无需同步槽位状态
	}

	@Override
	public void resize(final int width, final int height) {
		this.withPlayer(() -> {
			super.resize(width, height);
			return true;
		});
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		return this.withPlayer(() -> super.mouseClicked(event, doubleClick));
	}

	@Override
	public boolean mouseReleased(final MouseButtonEvent event) {
		return this.withPlayer(() -> super.mouseReleased(event));
	}

	@Override
	public boolean mouseDragged(final MouseButtonEvent event, final double dx, final double dy) {
		return this.withPlayer(() -> super.mouseDragged(event, dx, dy));
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		return this.withPlayer(() -> super.keyPressed(event));
	}

	// 临时绑定占位玩家并在 finally 恢复
	private boolean withPlayer(final BooleanSupplier action) {
		if (!PlaceholderWorld.bind()) return false;
		try {
			return PlaceholderWorld.owns(this.player) && action.getAsBoolean();
		} finally {
			PlaceholderWorld.unbind();
		}
	}

	@Override
	public void onClose() {
		// 直接清空界面，避免 LocalPlayer.closeContainer 发包
		ClientUi.setScreen(this.minecraft, null);
	}

	@Override
	public void removed() {
		// 保留本地光标与合成栏物品，登录交接时随占位玩家一并丢弃
	}
}
