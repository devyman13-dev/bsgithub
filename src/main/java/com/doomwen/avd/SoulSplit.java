package com.doomwen.avd;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitRunnable;

/** Soul Splitter: the hit player becomes a spectator soul and their body stays as a zombie with their gear. */
public final class SoulSplit implements Listener {
   private static final class Split {
      Zombie body;
      org.bukkit.entity.ItemDisplay statue;
      GameMode mode;
      BukkitRunnable task;
   }

   private final AngelsVsDemons pl;
   private final Map<UUID, Split> splits = new HashMap<>();
   private final Map<UUID, GameMode> pending = new HashMap<>();

   SoulSplit(AngelsVsDemons plugin) {
      this.pl = plugin;
   }

   boolean active(Player p) {
      return this.splits.containsKey(p.getUniqueId());
   }

   boolean isBody(Entity entity) {
      return this.splits.values().stream().anyMatch(split -> split.body.equals(entity));
   }

   void start(final Player p, final int seconds) {
      if (this.active(p)) {
         return;
      }

      final Split s = new Split();
      s.mode = p.getGameMode() == GameMode.SPECTATOR ? GameMode.SURVIVAL : p.getGameMode();
      Location loc = p.getLocation();
      s.body = loc.getWorld().spawn(loc, Zombie.class, z -> {
         z.setBaby(false);
         z.setAI(false);
         z.setSilent(true);
         z.setPersistent(false);
         z.setRemoveWhenFarAway(false);
         z.setCanPickupItems(false);
         z.setShouldBurnInDay(false);
         z.setInvisible(true);
         z.addScoreboardTag("avd");
         double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
         z.getAttribute(Attribute.MAX_HEALTH).setBaseValue(max);
         z.setHealth(Math.max(0.5, Math.min(max, p.getHealth())));
         z.getEquipment().setHelmet(p.getInventory().getHelmet());
         z.getEquipment().setChestplate(p.getInventory().getChestplate());
         z.getEquipment().setLeggings(p.getInventory().getLeggings());
         z.getEquipment().setBoots(p.getInventory().getBoots());
         z.getEquipment().setItemInMainHand(p.getInventory().getItemInMainHand());
         z.getEquipment().setItemInOffHand(p.getInventory().getItemInOffHand());
         for (EquipmentSlot slot : EquipmentSlot.values()) {
            z.getEquipment().setDropChance(slot, 0.0F);
         }
      });
      if (this.pl.b("use_pack")) {
         Location sl = loc.clone().add(0.0, -0.5, 0.0);
         sl.setPitch(0.0F);
         s.statue = loc.getWorld().spawn(sl, org.bukkit.entity.ItemDisplay.class, d -> {
            d.setItemStack(AngelsVsDemons.modelItem(org.bukkit.Material.STONE, "avd:item/statue"));
            d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.HEAD);
            d.setPersistent(false);
            d.addScoreboardTag("avd");
         });
      }

      this.splits.put(p.getUniqueId(), s);
      this.pending.put(p.getUniqueId(), s.mode);
      p.setGameMode(GameMode.SPECTATOR);
      // throw the soul back and up, away from the body, still facing it
      double away = this.pl.getConfig().getDouble("soul_split_distance", 10.0);
      Location far = loc.clone().add(Math.sin(Math.toRadians(loc.getYaw())) * away, 3.0, -Math.cos(Math.toRadians(loc.getYaw())) * away);
      far.setPitch(15.0F);
      p.teleport(far);
      p.sendTitle("§b§lSOUL SPLIT", "§7Find your body and right click it", 5, 60, 10);
      p.getWorld().playSound(loc, "particle.soul_escape", 2.0F, 0.8F);
      final int limit = Math.max(3, seconds) * 20;
      s.task = new BukkitRunnable() {
         int t = 0;

         public void run() {
            if (!p.isOnline() || !s.body.isValid()) {
               this.cancel();
               return;
            }

            if (this.t++ >= limit) {
               SoulSplit.this.merge(p);
               return;
            }

            if (this.t % 5 == 0) {
               s.body.getWorld().spawnParticle(Particle.SOUL, s.body.getLocation().add(0.0, 1.0, 0.0), 2, 0.3, 0.6, 0.3, 0.01, null, false);
            }
         }
      };
      s.task.runTaskTimer(this.pl, 0L, 1L);
   }

   /** The soul goes back into the body: it takes the body's health and position. */
   void merge(Player p) {
      Split s = this.splits.remove(p.getUniqueId());
      if (s == null) {
         return;
      }

      this.pending.remove(p.getUniqueId());
      if (s.task != null) {
         s.task.cancel();
      }

      Location at = s.body.isValid() ? s.body.getLocation() : p.getLocation();
      double hp = s.body.isValid() ? s.body.getHealth() : p.getHealth();
      s.body.remove();
      if (s.statue != null) {
         s.statue.remove();
      }

      p.setGameMode(s.mode);
      p.teleport(at);
      p.setHealth(Math.max(0.5, Math.min(p.getAttribute(Attribute.MAX_HEALTH).getValue(), hp)));
      p.getWorld().spawnParticle(Particle.SOUL, at.clone().add(0.0, 1.0, 0.0), 30, 0.3, 0.8, 0.3, 0.05, null, false);
      p.getWorld().playSound(at, "particle.soul_escape", 2.0F, 1.2F);
   }

   void shutdown() {
      for (UUID id : new java.util.ArrayList<>(this.splits.keySet())) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            this.merge(p);
         } else {
            Split s = this.splits.remove(id);
            s.body.remove();
            if (s.statue != null) {
               s.statue.remove();
            }
         }
      }
   }

   private Player ownerOf(Entity body) {
      for (Map.Entry<UUID, Split> e : this.splits.entrySet()) {
         if (e.getValue().body.equals(body)) {
            return Bukkit.getPlayer(e.getKey());
         }
      }

      return null;
   }

   @EventHandler
   public void onClickBody(PlayerInteractEntityEvent e) {
      Split s = this.splits.get(e.getPlayer().getUniqueId());
      if (s != null && s.body.equals(e.getRightClicked())) {
         e.setCancelled(true);
         this.merge(e.getPlayer());
      }
   }

   // backup: sneaking while close to your body also puts you back in
   @EventHandler
   public void onSneak(PlayerToggleSneakEvent e) {
      Split s = this.splits.get(e.getPlayer().getUniqueId());
      if (s != null && e.isSneaking() && s.body.getWorld().equals(e.getPlayer().getWorld()) && s.body.getLocation().distanceSquared(e.getPlayer().getLocation()) < 9.0) {
         this.merge(e.getPlayer());
      }
   }

   // the body died: the player dies with it, with their gear
   @EventHandler
   public void onBodyDeath(EntityDeathEvent e) {
      Player p = this.ownerOf(e.getEntity());
      if (p == null) {
         return;
      }

      e.getDrops().clear();
      e.setDroppedExp(0);
      Split s = this.splits.remove(p.getUniqueId());
      this.pending.remove(p.getUniqueId());
      if (s.task != null) {
         s.task.cancel();
      }

      if (s.statue != null) {
         s.statue.remove();
      }

      Location at = e.getEntity().getLocation();
      p.setGameMode(s.mode);
      p.teleport(at);
      p.setHealth(0.0);
   }

   @EventHandler
   public void onPlayerDeath(PlayerDeathEvent e) {
      Split s = this.splits.remove(e.getEntity().getUniqueId());
      if (s != null) {
         this.pending.remove(e.getEntity().getUniqueId());
         if (s.task != null) {
            s.task.cancel();
         }

         s.body.remove();
         if (s.statue != null) {
            s.statue.remove();
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      if (this.active(e.getPlayer())) {
         this.merge(e.getPlayer());
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      // after a crash the player could still be stuck in spectator
      GameMode gm = this.pending.remove(e.getPlayer().getUniqueId());
      if (gm != null && e.getPlayer().getGameMode() == GameMode.SPECTATOR) {
         e.getPlayer().setGameMode(gm);
      }
   }
}
