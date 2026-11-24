package io.nightbeam.studio.xauctions.gui.framework;

import io.nightbeam.studio.xauctions.XAuctionsPlugin;
import io.nightbeam.studio.xauctions.gui.AbstractMenu;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Enhanced base menu class with action handling.
 */
public abstract class BaseMenu extends AbstractMenu {

    protected final Map<Integer, MenuItem> menuItems = new HashMap<>();

    public BaseMenu(XAuctionsPlugin plugin, String title, int size) {
        super(plugin, title, size);
    }

    public void open(Player player) {
        plugin.getGuiManager().openMenu(player, this);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        // Handle action if item exists
        int slot = event.getSlot();
        if (menuItems.containsKey(slot)) {
            MenuItem menuItem = menuItems.get(slot);
            if (menuItem.hasAction()) {
                // Play sound
                if (plugin.getPluginConfig().isGuiSoundsEnabled() && event.getWhoClicked() instanceof Player player) {
                    try {
                        String soundName = plugin.getPluginConfig().getSound("click");
                        player.playSound(player.getLocation(), soundByName(soundName), 1.0f, 1.0f);
                    } catch (IllegalArgumentException ignored) {
                        // Invalid sound
                    }
                }

                menuItem.getAction().execute(event);
            }
        }
    }

    /**
     * Sound by its constant name (e.g. UI_BUTTON_CLICK). Sound was an enum up to 1.21.2 and is an interface with the
     * same constants since 1.21.3, so Sound.valueOf doesn't link on newer servers; the static field works on both.
     */
    static Sound soundByName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("No sound name");
        }
        try {
            Object value = Sound.class.getField(name).get(null);
            if (value instanceof Sound sound) {
                return sound;
            }
        } catch (ReflectiveOperationException ignored) {
            // Unknown name: handled below like Sound.valueOf did.
        }
        throw new IllegalArgumentException("Unknown sound: " + name);
    }

    protected void setItem(int slot, MenuItem menuItem) {
        this.inventory.setItem(slot, menuItem.getItemStack());
        this.menuItems.put(slot, menuItem);
    }

    @Override
    protected void setItem(int slot, ItemStack item) {
        setItem(slot, new MenuItem(item));
    }

    protected void setItem(int slot, ItemStack item, MenuAction action) {
        setItem(slot, new MenuItem(item, action));
    }

    protected void fillBorders(ItemStack glass) {
        // Top
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i) == null)
                setItem(i, glass);
        }
        // Bottom
        for (int i = size - 9; i < size; i++) {
            if (inventory.getItem(i) == null)
                setItem(i, glass);
        }
        // Sides
        for (int i = 9; i < size - 9; i += 9) {
            if (inventory.getItem(i) == null)
                setItem(i, glass);
            if (inventory.getItem(i + 8) == null)
                setItem(i + 8, glass);
        }
    }
}
