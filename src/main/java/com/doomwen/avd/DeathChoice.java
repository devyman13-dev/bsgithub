package com.doomwen.avd;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** When an angel dies they pick in a 3 row menu: stay an angel or become a demon. */
public final class DeathChoice implements Listener {
   private static final int ANGEL_SLOT = 11;
   private static final int DEMON_SLOT = 15;
   private final AngelsVsDemons pl;
   private final Map<UUID, Inventory> open = new HashMap<>();
   private final Map<UUID, Integer> reopened = new HashMap<>();

   DeathChoice(AngelsVsDemons plugin) {
      this.pl = plugin;
   }

   boolean choosing(Player p) {
      return this.open.containsKey(p.getUniqueId());
   }

   private ItemStack icon(Material m, String name, List<String> lore) {
      ItemStack item = new ItemStack(m);
      ItemMeta meta = item.getItemMeta();
      meta.setDisplayName(AngelsVsDemons.c(name));
      meta.setLore(lore.stream().map(AngelsVsDemons::c).toList());
      item.setItemMeta(meta);
      return item;
   }

   void show(Player p) {
      Inventory inv = Bukkit.createInventory(null, 27, AngelsVsDemons.c("&8Your choice"));
      ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
      ItemMeta fm = filler.getItemMeta();
      fm.setDisplayName(" ");
      filler.setItemMeta(fm);
      for (int i = 0; i < 27; i++) {
         inv.setItem(i, filler);
      }

      inv.setItem(ANGEL_SLOT, this.icon(Material.FEATHER, "&f&lStay an Angel", List.of("&7Respawn as an angel", "&7You keep your fall damage immunity")));
      inv.setItem(DEMON_SLOT, this.icon(Material.BLAZE_POWDER, "&c&lBecome a Demon", List.of("&7Fall into the nether as a demon")));
      this.open.put(p.getUniqueId(), inv);
      p.openInventory(inv);
   }

   private void finish(Player p, boolean demon) {
      UUID id = p.getUniqueId();
      this.open.remove(id);
      this.reopened.remove(id);
      p.closeInventory();
      if (demon) {
         this.pl.becomeDemon(p);
      } else {
         p.sendTitle(AngelsVsDemons.c("&f&lSTILL AN ANGEL"), AngelsVsDemons.c("&7You stay an &fAngel"), 10, 50, 10);
         p.playSound(p.getLocation(), "block.beacon.power_select", 1.0F, 1.5F);
      }
   }

   @EventHandler
   public void onClick(InventoryClickEvent e) {
      if (!(e.getWhoClicked() instanceof Player p) || this.open.get(p.getUniqueId()) == null) {
         return;
      }

      if (e.getView().getTopInventory() != this.open.get(p.getUniqueId())) {
         return;
      }

      e.setCancelled(true);
      if (e.getClickedInventory() != e.getView().getTopInventory()) {
         return;
      }

      if (e.getSlot() == ANGEL_SLOT) {
         this.finish(p, false);
      } else if (e.getSlot() == DEMON_SLOT) {
         this.finish(p, true);
      }
   }

   @EventHandler
   public void onDrag(InventoryDragEvent e) {
      if (e.getWhoClicked() instanceof Player p && this.open.get(p.getUniqueId()) == e.getView().getTopInventory()) {
         e.setCancelled(true);
      }
   }

   // closing the menu without picking opens it again a couple of times, then they stay an angel
   @EventHandler
   public void onClose(InventoryCloseEvent e) {
      if (!(e.getPlayer() instanceof Player p)) {
         return;
      }

      UUID id = p.getUniqueId();
      if (this.open.get(id) != e.getInventory()) {
         return;
      }

      int n = this.reopened.merge(id, 1, Integer::sum);
      if (n > 3) {
         this.open.remove(id);
         this.reopened.remove(id);
         p.sendMessage(AngelsVsDemons.c("&fYou stayed an &fAngel"));
         return;
      }

      Bukkit.getScheduler().runTaskLater(this.pl, () -> {
         if (p.isOnline() && this.open.get(id) == e.getInventory()) {
            p.openInventory(e.getInventory());
         }
      }, 2L);
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.open.remove(e.getPlayer().getUniqueId());
      this.reopened.remove(e.getPlayer().getUniqueId());
   }
}
