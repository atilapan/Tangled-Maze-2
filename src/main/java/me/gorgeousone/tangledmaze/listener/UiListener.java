package me.gorgeousone.tangledmaze.listener;

import me.gorgeousone.tangledmaze.ui.UiHandler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

public class UiListener implements Listener {
	private final UiHandler uiHandler;

	public UiListener(UiHandler uiHandler) {
		this.uiHandler = uiHandler;
	}

	@EventHandler
	public void onUiClick(InventoryClickEvent event) {
		Player player = (Player) event.getWhoClicked();
		Inventory menu = event.getInventory();
		if (!uiHandler.ownsMenu(player, menu)) {
			return;
		}
		event.setCancelled(true);
		int slot = event.getRawSlot();
		if (slot >= 0 && slot < menu.getSize() && (event.getClick() == ClickType.LEFT || event.getClick() == ClickType.RIGHT)) {
			uiHandler.handleClick(player, menu, slot);
		}
	}

	@EventHandler
	public void onUiDrag(InventoryDragEvent event) {
		if (uiHandler.ownsMenu((Player) event.getWhoClicked(), event.getInventory())) {
			event.setCancelled(true);
		}
	}

	@EventHandler
	public void onUiClose(InventoryCloseEvent event) {
		uiHandler.handleClose((Player) event.getPlayer(), event.getInventory());
	}
}
