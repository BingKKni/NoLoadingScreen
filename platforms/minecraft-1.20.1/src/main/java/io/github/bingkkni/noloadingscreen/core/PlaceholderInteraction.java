package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.InventoryAccess;
import io.github.bingkkni.noloadingscreen.core.platform.LevelAccess;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 1.18.2–1.20.1 占位世界本地手部交互、方块放置、中键取块与背包操作。 */
public final class PlaceholderInteraction {
	private static final InteractionHand[] HANDS = InteractionHand.values();
	private int useDelay;

	public void reset() {
		this.useDelay = 0;
	}

	public void tick() {
		if (this.useDelay > 0) this.useDelay--;
		PlaceholderMining.tick();
	}

	private static double blockReach(final LocalPlayer player) {
		return player.isCreative() ? 5.0D : 4.5D;
	}

	// 占位左键攻击与本地挖掘入口
	public static void swing(final LocalPlayer player) {
		if (PlaceholderWorld.owns(player) && !player.isSpectator()) {
			PlaceholderMining.attack(player);
			PlayerAnimation.swingAttack(player);
		}
	}

	// 占位右键使用物品（按 4 tick 节流尝试双手法杖/方块放置）
	public void use(final LocalPlayer player) {
		if (this.useDelay > 0 || !PlaceholderWorld.owns(player)) return;
		this.useDelay = 4;
		HitResult target = player.pick(blockReach(player), 1.0F, false);
		if (target instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			for (InteractionHand hand : HANDS) {
				if (placeBlock(player, hand, hit)) {
					PlayerAnimation.swingUse(player, hand);
					return;
				}
			}
		}
	}

	// 在已加载区块内本地放置方块，不向服务端发包
	public static boolean placeBlock(final LocalPlayer player, final InteractionHand hand, final BlockHitResult hit) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator() || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return false;
		ClientLevel level = (ClientLevel) LevelAccess.entityLevel(player);
		if (!player.getAbilities().mayBuild
			&& !LevelAccess.canPlaceInAdventureMode(level, stack, hit.getBlockPos())) {
			return false;
		}
		BlockPlaceContext context = new BlockPlaceContext(new UseOnContext(player, hand, hit));
		if (!level.isLoaded(hit.getBlockPos())
			|| !level.isLoaded(context.getClickedPos())
			|| level.isOutsideBuildHeight(context.getClickedPos())) {
			return false;
		}
		int before = stack.getCount();
		if (!item.place(context).consumesAction()) return false;
		stack.setCount(player.isCreative() ? before : before - 1);
		return true;
	}

	public static boolean pickBlock(final LocalPlayer player) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator()) return false;
		HitResult target = player.pick(blockReach(player), 1.0F, false);
		return target instanceof BlockHitResult hit && pickBlock(player, hit);
	}

	// 占位中键取块，支持创造模式取块与 Ctrl 复制方块实体 NBT
	public static boolean pickBlock(final LocalPlayer player, final BlockHitResult hit) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator() || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		ClientLevel level = (ClientLevel) LevelAccess.entityLevel(player);
		BlockPos pos = hit.getBlockPos();
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) return false;
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) return false;
		ItemStack picked = state.getBlock().getCloneItemStack(level, pos, state);
		if (picked.isEmpty() || !LevelAccess.isItemEnabled(level, picked)) return false;
		BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
		if (state.hasBlockEntity() && blockEntity == null) return false;
		if (blockEntity != null && Screen.hasControlDown()) {
			blockEntity.saveToItem(picked);
		}
		Inventory inventory = player.getInventory();
		int existing = inventory.findSlotMatchingItem(picked);
		if (Inventory.isHotbarSlot(existing)) {
			inventory.selected = existing;
		} else if (existing >= 0) {
			inventory.pickSlot(existing);
		} else if (player.isCreative()) {
			inventory.setPickedItem(picked);
		} else {
			return false;
		}
		return true;
	}

	private static final class Screen {
		private static boolean hasControlDown() {
			return net.minecraft.client.gui.screens.Screen.hasControlDown();
		}
	}

	public static void selectSlot(final LocalPlayer player, final int slot) {
		if (PlaceholderWorld.owns(player) && !player.isSpectator() && Inventory.isHotbarSlot(slot)) {
			player.getInventory().selected = slot;
		}
	}

	public static void swapOffhand(final LocalPlayer player) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator()) return;
		Inventory inventory = player.getInventory();
		int selected = inventory.selected;
		ItemStack main = inventory.getItem(selected);
		inventory.setItem(selected, inventory.getItem(Inventory.SLOT_OFFHAND));
		inventory.setItem(Inventory.SLOT_OFFHAND, main);
	}

	public static void clickSlot(
		final LocalPlayer player, final int slotId, final int button, final InventoryClick clickType
	) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator()) return;
		if (clickType == InventoryClick.THROW && slotId >= 5 && slotId < player.inventoryMenu.slots.size()) {
			var slot = player.inventoryMenu.getSlot(slotId);
			if (slot.hasItem() && slot.mayPickup(player)) {
				PlaceholderItems.drop(player, slot.remove(button == 0 ? 1 : slot.getItem().getCount()));
			}
			return;
		}
		if (clickType == InventoryClick.PICKUP && slotId == -999) {
			ItemStack carried = player.inventoryMenu.getCarried();
			if (!carried.isEmpty()) {
				PlaceholderItems.drop(player, carried.split(button == 0 ? carried.getCount() : 1));
			}
			return;
		}
		if (clickType == InventoryClick.THROW || clickType == InventoryClick.CLONE) return;
		if (slotId < 0 && clickType != InventoryClick.QUICK_CRAFT) return;
		if (slotId >= 0 && (slotId < 5 || slotId >= player.inventoryMenu.slots.size())) return;
		if (clickType == InventoryClick.SWAP) {
			if (slotId < 0 || !((button >= 0 && button < 9) || button == 40)) return;
			var target = player.inventoryMenu.slots.get(slotId);
			ItemStack source = player.getInventory().getItem(button);
			if (!target.getItem().isEmpty() && source.getCount() > target.getMaxStackSize(source)) return;
		}
		InventoryAccess.click(player, slotId, button, clickType);
	}
}
