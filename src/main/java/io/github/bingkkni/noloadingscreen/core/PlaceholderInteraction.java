package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.core.platform.InventoryAccess;
import io.github.bingkkni.noloadingscreen.core.platform.PlaceholderMining;
import io.github.bingkkni.noloadingscreen.core.platform.PlayerAnimation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 占位世界中的纯本地挖掘、放置、拾取方块与背包槽位操作。 */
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

	// 左键本地挖掘与挥手动画
	public static void swing(final LocalPlayer player) {
		if (PlaceholderWorld.owns(player) && !player.isSpectator()) {
			PlaceholderMining.attack(player);
			PlayerAnimation.swingAttack(player);
		}
	}

	// 右键在冷却结束后尝试使用双手方块物品
	public void use(final LocalPlayer player) {
		if (this.useDelay > 0 || !PlaceholderWorld.owns(player)) return;
		this.useDelay = 4;
		HitResult target = player.pick(player.blockInteractionRange(), 1.0F, false);
		if (target instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			for (InteractionHand hand : HANDS) {
				if (placeBlock(player, hand, hit)) {
					PlayerAnimation.swingUse(player, hand);
					return;
				}
			}
		}
	}

	// 本地放置方块并校验建造权限与区块已加载范围
	public static boolean placeBlock(final LocalPlayer player, final InteractionHand hand, final BlockHitResult hit) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator() || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return false;
		ClientLevel level = (ClientLevel) player.level();
		if (!player.getAbilities().mayBuild
			&& !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, hit.getBlockPos(), false))) {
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
		HitResult target = player.pick(player.blockInteractionRange(), 1.0F, false);
		return target instanceof BlockHitResult hit && pickBlock(player, hit);
	}

	// 中键本地选取方块，含方块实体 NBT 复制与创造模式补给
	public static boolean pickBlock(final LocalPlayer player, final BlockHitResult hit) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator() || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		ClientLevel level = (ClientLevel) player.level();
		BlockPos pos = hit.getBlockPos();
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) return false;
		var state = level.getBlockState(pos);
		if (state.isAir()) return false;
		ItemStack picked = state.getCloneItemStack(level, pos, true);
		if (picked.isEmpty() || !picked.isItemEnabled(level.enabledFeatures())) return false;
		var blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
		if (state.hasBlockEntity() && blockEntity == null) return false;
		if (blockEntity != null) {
			try (var reporter = new ProblemReporter.ScopedCollector(blockEntity.problemPath(), NoLoadingScreen.LOGGER)) {
				TagValueOutput output = TagValueOutput.createWithContext(reporter, level.registryAccess());
				blockEntity.saveCustomOnly(output);
				blockEntity.removeComponentsFromTag(output);
				BlockItem.setBlockEntityData(picked, blockEntity.getType(), output);
				picked.applyComponents(blockEntity.collectComponents());
			}
		}
		Inventory inventory = player.getInventory();
		int existing = inventory.findSlotMatchingItem(picked);
		if (Inventory.isHotbarSlot(existing)) {
			inventory.setSelectedSlot(existing);
		} else if (existing >= 0) {
			inventory.pickSlot(existing);
		} else if (player.isCreative()) {
			inventory.addAndPickItem(picked);
		} else {
			return false;
		}
		return true;
	}

	public static void selectSlot(final LocalPlayer player, final int slot) {
		if (PlaceholderWorld.owns(player) && !player.isSpectator() && Inventory.isHotbarSlot(slot)) {
			player.getInventory().setSelectedSlot(slot);
		}
	}

	public static void swapOffhand(final LocalPlayer player) {
		if (!PlaceholderWorld.owns(player) || player.isSpectator()) return;
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		ItemStack main = inventory.getItem(selected);
		inventory.setItem(selected, inventory.getItem(Inventory.SLOT_OFFHAND));
		inventory.setItem(Inventory.SLOT_OFFHAND, main);
	}

	// 按本地安全白名单执行背包槽位点击与丢弃操作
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
