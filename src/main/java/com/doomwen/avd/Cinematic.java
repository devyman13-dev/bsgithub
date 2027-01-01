package com.doomwen.avd;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemDisplay.ItemDisplayTransform;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Rebirth / Corruption cutscene. The player watches from spectator while a stand-in body
 * wearing the real wing, halo and horn models changes side. The role itself is changed by the
 * caller before this starts, so nothing is lost if the scene is cut short.
 */
final class Cinematic implements Listener {
   private static final int LENGTH = 160;
   private static final int BURST = 80;
   private static final String[] PARTS = {"wri", "wro", "wli", "wlo"};

   private final AngelsVsDemons pl;
   private final Map<UUID, Scene> scenes = new HashMap<>();
   private final NamespacedKey key;

   private static final class Scene {
      GameMode mode;
      Location start;
      boolean angel; // the side being turned into
      ArmorStand body;
      ItemDisplay camera;
      ItemDisplay relic;
      ItemDisplay head;
      final Map<String, ItemDisplay> wings = new HashMap<>();
      final List<Entity> all = new ArrayList<>();
      BukkitRunnable task;
   }

   Cinematic(AngelsVsDemons pl) {
      this.pl = pl;
      this.key = new NamespacedKey(pl, "cinematic");
   }

   boolean active(Player p) {
      return this.scenes.containsKey(p.getUniqueId());
   }

   /** Why the player can't start a scene right now, or null if they can. */
   String blocked(Player p) {
      if (this.active(p) || this.pl.split.active(p) || p.getGameMode() == GameMode.SPECTATOR) {
         return "&cYou can't do that right now";
      }
      if (!p.isOnGround() || p.isInsideVehicle() || p.isSleeping()) {
         return "&cStand on solid ground first";
      }
      return null;
   }

   void start(final Player p, boolean toAngel) {
      final Scene s = new Scene();
      s.angel = toAngel;
      s.mode = p.getGameMode();
      s.start = p.getLocation().clone();

      // saved on the player, so a crash mid-scene is undone on the next join
      p.getPersistentDataContainer().set(this.key, PersistentDataType.STRING, s.mode.name() + ";"
         + s.start.getWorld().getName() + ";" + s.start.getX() + ";" + s.start.getY() + ";" + s.start.getZ());
      this.scenes.put(p.getUniqueId(), s);
      this.pl.cosmetics.forget(p);

      Location feet = s.start.clone();
      feet.setPitch(0.0F);
      s.body = this.spawnBody(p, feet, !toAngel);
      s.all.add(s.body);

      String old = toAngel ? "demon" : "angel";
      s.head = this.display(s, feet, old.equals("angel") ? "avd:item/halo" : "avd:item/horns");
      for (String part : PARTS) {
         s.wings.put(part, this.display(s, feet, wingModel(old, part)));
      }
      s.relic = this.display(s, feet, toAngel ? "avd:item/rebirth" : "avd:item/corruption");
      s.relic.setItemDisplayTransform(ItemDisplayTransform.FIXED);
      this.animate(s, 0);

      Location cam = this.cameraAt(s, 0);
      s.camera = p.getWorld().spawn(cam, ItemDisplay.class, d -> {
         d.setPersistent(false);
         d.addScoreboardTag("avd");
         d.setTeleportDuration(2);
      });
      s.all.add(s.camera);

      p.setGameMode(GameMode.SPECTATOR);
      p.teleport(cam);

      s.task = new BukkitRunnable() {
         int t = 0;

         public void run() {
            if (!p.isOnline() || !s.camera.isValid() || !s.body.isValid() || p.getWorld() != s.start.getWorld()) {
               Cinematic.this.end(p, false);
               return;
            }
            if (++this.t >= LENGTH) {
               Cinematic.this.end(p, true);
               return;
            }
            s.camera.teleport(Cinematic.this.cameraAt(s, this.t));
            if (p.getSpectatorTarget() != s.camera) {
               p.setSpectatorTarget(s.camera);
            }
            Cinematic.this.animate(s, this.t);
            Cinematic.this.effects(s, this.t);
         }
      };
      s.task.runTaskTimer(this.pl, 2L, 1L);
   }

   private ArmorStand spawnBody(Player p, Location at, boolean angelNow) {
      ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
      SkullMeta sm = (SkullMeta)skull.getItemMeta();
      sm.setOwningPlayer(p);
      skull.setItemMeta(sm);
      Color color = angelNow ? Color.fromRGB(235, 235, 245) : Color.fromRGB(60, 15, 20);
      ItemStack chest = p.getInventory().getChestplate();
      ItemStack legs = p.getInventory().getLeggings();
      ItemStack boots = p.getInventory().getBoots();

      return at.getWorld().spawn(at, ArmorStand.class, a -> {
         a.setPersistent(false);
         a.addScoreboardTag("avd");
         a.setInvisible(true);
         a.setMarker(true);
         a.setGravity(false);
         a.setInvulnerable(true);
         a.getEquipment().setHelmet(skull);
         a.getEquipment().setChestplate(chest != null && chest.getType() != Material.ELYTRA ? chest.clone() : dyed(Material.LEATHER_CHESTPLATE, color));
         a.getEquipment().setLeggings(legs != null ? legs.clone() : dyed(Material.LEATHER_LEGGINGS, color));
         a.getEquipment().setBoots(boots != null ? boots.clone() : dyed(Material.LEATHER_BOOTS, color));
      });
   }

   private static ItemStack dyed(Material type, Color color) {
      ItemStack item = new ItemStack(type);
      LeatherArmorMeta meta = (LeatherArmorMeta)item.getItemMeta();
      meta.setColor(color);
      item.setItemMeta(meta);
      return item;
   }

   private ItemDisplay display(Scene s, Location feet, String model) {
      Location at = feet.clone().add(0.0, 1.8, 0.0); // where a passenger would sit
      at.setYaw(0.0F);
      ItemDisplay out = at.getWorld().spawn(at, ItemDisplay.class, d -> {
         d.setItemStack(AngelsVsDemons.modelItem(Material.STONE, model));
         d.setItemDisplayTransform(ItemDisplayTransform.NONE);
         d.setPersistent(false);
         d.addScoreboardTag("avd");
         d.setInterpolationDuration(2);
         d.setTeleportDuration(2);
      });
      s.all.add(out);
      return out;
   }

   private static String wingModel(String side, String part) {
      String lr = part.charAt(1) == 'r' ? "right" : "left";
      String io = part.charAt(2) == 'i' ? "inner" : "outer";
      return "avd:item/" + side + "_wing_" + lr + "_" + io;
   }

   // 0..1 progress of tick t between a and b, eased
   private static double ease(int t, int a, int b) {
      double x = Math.max(0.0, Math.min(1.0, (t - a) / (double)(b - a)));
      return x * x * (3.0 - 2.0 * x);
   }

   private static double height(int t) {
      return 1.2 * ease(t, 20, 70) - 1.2 * ease(t, 125, 155);
   }

   private Location cameraAt(Scene s, int t) {
      double yaw = Math.toRadians(s.start.getYaw() - 35.0 + 70.0 * ease(t, 0, LENGTH));
      Vector back = new Vector(Math.sin(yaw), 0.15, -Math.cos(yaw)).normalize();
      Location focus = s.start.clone().add(0.0, 1.4 + height(t), 0.0);
      double dist = 4.5;
      RayTraceResult hit = focus.getWorld().rayTraceBlocks(focus, back, dist, FluidCollisionMode.NEVER, true);
      if (hit != null) {
         dist = Math.max(0.6, hit.getHitPosition().distance(focus.toVector()) - 0.3);
      }
      Location cam = focus.clone().add(back.clone().multiply(dist));
      cam.setDirection(focus.toVector().subtract(cam.toVector()));
      return cam;
   }

   private void animate(Scene s, int t) {
      String old = s.angel ? "demon" : "angel";
      String next = s.angel ? "angel" : "demon";
      String glowColor = s.angel ? "_white" : "_purple";

      Location feet = s.start.clone().add(0.0, height(t), 0.0);
      feet.setPitch(0.0F);
      s.body.teleport(feet);
      Location origin = feet.clone().add(0.0, 1.8, 0.0);
      origin.setYaw(0.0F);

      // model swaps: flicker, solid glow, change side, fade back to normal
      if (t == 30 || t == 42 || t == 52) {
         this.wings(s, old, glowColor);
      } else if (t == 36 || t == 48) {
         this.wings(s, old, "");
      } else if (t == BURST) {
         this.wings(s, next, glowColor);
         s.head.setItemStack(AngelsVsDemons.modelItem(Material.STONE, next.equals("angel") ? "avd:item/halo" : "avd:item/horns"));
      } else if (t == 115) {
         this.wings(s, next, "");
      }

      boolean before = t < BURST;
      String side = before ? old : next;
      boolean angelShape = side.equals("angel");

      // wings: spread while glowing, vanish at the burst, grow back with a small overshoot and one beat
      double open = ease(t, 30, 72) - ease(t, 120, 150);
      double beat = t > 98 && t < 120 ? Math.sin((t - 98) / 22.0 * Math.PI * 2.0) : 0.0;
      double sweep = 6.0 - 24.0 * open + 22.0 * beat;
      double lift = 4.0 + 10.0 * open + 10.0 * beat;
      double grow = before
         ? 1.0 - ease(t, BURST - 5, BURST)
         : ease(t, BURST, BURST + 12) * 1.25 - ease(t, BURST + 12, BURST + 20) * 0.25;
      double wingScale = Math.max(0.001, this.pl.d("wing_scale") * grow);

      double[] yaw = Cosmetics.qaxis('y', -s.start.getYaw());
      double[] zero = {0.0, 0.0, 0.0};
      double[] innerAnchor = angelShape ? new double[]{0.1125, -0.875, -0.2375} : new double[]{0.1125, -0.75, -0.2375};
      double[] outerAnchor = angelShape ? new double[]{0.474, -0.1583, -0.4646} : new double[]{0.5615, -0.0519, -0.549};
      for (int x : new int[]{-1, 1}) {
         String lr = x < 0 ? "wr" : "wl";
         double[] rot = Cosmetics.qmul(Cosmetics.qaxis('y', x * sweep), Cosmetics.qaxis('z', x * lift));
         double[] inner = {x * innerAnchor[0], innerAnchor[1], innerAnchor[2]};
         double[] outer = {x * outerAnchor[0], outerAnchor[1], outerAnchor[2]};
         double[] shoulder = {x * 0.13, -0.47 + this.pl.cfg.getDouble("wings_height", -0.3), -0.15};
         pose(s.wings.get(lr + "i"), origin, yaw, zero, shoulder, rot, wingScale, inner);
         double[] joint = Cosmetics.qrot(rot, new double[]{
            wingScale * (outer[0] - inner[0]), wingScale * (outer[1] - inner[1]), wingScale * (outer[2] - inner[2])});
         double[] elbow = {shoulder[0] + joint[0], shoulder[1] + joint[1], shoulder[2] + joint[2]};
         pose(s.wings.get(lr + "o"), origin, yaw, zero, elbow, rot, wingScale, outer);
      }

      // halo or horns: the old one lifts off and shrinks, the new one comes down from above
      double headGrow = before ? 1.0 - ease(t, 66, BURST) : ease(t, 90, 104);
      double above = before ? 0.5 * ease(t, 60, BURST) : 0.7 * (1.0 - ease(t, 90, 118));
      double[] neck = {0.0, -0.39, 0.0};
      if (angelShape) {
         pose(s.head, origin, yaw, neck, new double[]{0.0, 0.27 + above, 0.0},
            Cosmetics.qaxis('y', before ? 0.0 : t * 6.0 * (1.0 - ease(t, 120, 150))),
            Math.max(0.001, this.pl.d("halo_scale") * headGrow), new double[]{0.0, -0.4375, 0.0});
      } else {
         pose(s.head, origin, yaw, neck, new double[]{0.0, -0.06 + above, 0.0}, new double[]{1.0, 0.0, 0.0, 0.0},
            Math.max(0.001, this.pl.d("horns_scale") * headGrow), new double[]{0.0, -0.5, 0.0});
      }

      // the item rises behind your back, spins faster and sinks in between the wings
      double size = Math.max(0.001, 0.7 * (ease(t, 2, 18) - ease(t, 66, BURST)));
      pose(s.relic, origin, yaw, zero, new double[]{0.0, -0.9 + 0.35 * ease(t, 2, 30), -1.1 + 0.9 * ease(t, 55, BURST)},
         Cosmetics.qaxis('y', t * t * 0.18), size, zero);
   }

   private void wings(Scene s, String side, String glow) {
      for (String part : PARTS) {
         ItemDisplay d = s.wings.get(part);
         String model = wingModel(side, part) + (glow.isEmpty() ? "" : "_glow" + glow);
         d.setItemStack(AngelsVsDemons.modelItem(Material.STONE, model));
         d.setBrightness(glow.isEmpty() ? null : new Display.Brightness(15, 15));
      }
   }

   // same maths as Cosmetics.pose, so the pieces sit exactly where the real ones do
   private static void pose(ItemDisplay d, Location origin, double[] body, double[] base, double[] at, double[] rot, double scale, double[] anchor) {
      double[] a = Cosmetics.qrot(rot, new double[]{scale * anchor[0], scale * anchor[1], scale * anchor[2]});
      double[] o = Cosmetics.qrot(body, new double[]{at[0] - base[0] - a[0], at[1] - base[1] - a[1], at[2] - base[2] - a[2]});
      double[] q = Cosmetics.qmul(body, rot);
      d.teleport(origin);
      d.setInterpolationDelay(0);
      d.setTransformation(new Transformation(
         new Vector3f((float)(base[0] + o[0]), (float)(base[1] + o[1]), (float)(base[2] + o[2])),
         new Quaternionf((float)q[1], (float)q[2], (float)q[3], (float)q[0]),
         new Vector3f((float)scale, (float)scale, (float)scale),
         new Quaternionf()));
   }

   private void effects(Scene s, int t) {
      Location mid = s.start.clone().add(0.0, 1.2 + height(t), 0.0);
      Particle main = s.angel ? Particle.END_ROD : Particle.SOUL_FIRE_FLAME;

      if (t == 2) {
         this.pl.sfx(mid, "block.beacon.activate", 1.0F, s.angel ? 1.4F : 0.6F);
      }
      if (t == 30) {
         this.pl.sfx(mid, "block.beacon.power_select", 2.0F, s.angel ? 1.5F : 0.6F);
      }
      // two strands circling up around the body
      if (t > 20 && t < BURST) {
         for (int k = 0; k < 2; k++) {
            double a = t * 0.3 + k * Math.PI;
            mid.getWorld().spawnParticle(main, mid.clone().add(Math.cos(a) * 1.3, -1.2 + (t - 20) / 30.0, Math.sin(a) * 1.3), 1, 0.0, 0.0, 0.0, 0.0);
         }
      }
      if (t == BURST) {
         mid.getWorld().spawnParticle(main, mid, 120, 0.2, 0.3, 0.2, 0.25);
         this.pl.sfx(mid, s.angel ? "item.totem.use" : "entity.wither.spawn", 0.8F, s.angel ? 1.4F : 1.2F);
      }
      if (t > BURST && t < 130 && t % 3 == 0) {
         mid.getWorld().spawnParticle(main, mid, 3, 0.9, 0.7, 0.9, 0.01);
      }
   }

   /** Puts the player back. finished = the scene played to the end. */
   private void end(Player p, boolean finished) {
      Scene s = this.scenes.remove(p.getUniqueId());
      if (s == null) {
         return;
      }
      if (s.task != null) {
         s.task.cancel();
      }
      if (p.getSpectatorTarget() != null && p.getGameMode() == GameMode.SPECTATOR) {
         p.setSpectatorTarget(null);
      }
      p.teleport(s.start);
      p.setGameMode(s.mode);
      p.setFallDistance(0.0F);
      p.getPersistentDataContainer().remove(this.key);
      s.all.forEach(Entity::remove);
      this.pl.cosmetics.rebuild(p);

      if (finished) {
         p.sendTitle(
            AngelsVsDemons.c(s.angel ? "&f&lREBORN" : "&4&lCORRUPTED"),
            AngelsVsDemons.c(s.angel ? "&7You are an &fAngel &7once again" : "&7You are now a &cDemon"),
            5, 40, 10);
      }
   }

   void shutdown() {
      for (UUID id : new ArrayList<>(this.scenes.keySet())) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            this.end(p, false);
         }
      }
   }

   // sneaking would otherwise let them fly off mid-scene
   @EventHandler
   public void onStopSpectating(PlayerStopSpectatingEntityEvent e) {
      Scene s = this.scenes.get(e.getPlayer().getUniqueId());
      if (s != null && s.camera != null && s.camera.isValid() && e.getSpectatorTarget() == s.camera) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onQuit(PlayerQuitEvent e) {
      this.end(e.getPlayer(), false);
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      String saved = p.getPersistentDataContainer().get(this.key, PersistentDataType.STRING);
      if (saved == null) {
         return;
      }
      String[] v = saved.split(";");
      if (Bukkit.getWorld(v[1]) != null) {
         p.teleport(new Location(Bukkit.getWorld(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]), Double.parseDouble(v[4])));
      }
      p.setGameMode(GameMode.valueOf(v[0]));
      p.getPersistentDataContainer().remove(this.key);
   }
}
