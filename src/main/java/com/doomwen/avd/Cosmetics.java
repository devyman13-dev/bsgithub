package com.doomwen.avd;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.Particle.DustOptions;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.ItemDisplay.ItemDisplayTransform;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Cosmetics {
   private final AngelsVsDemons pl;
   private long t = 0L;
   private static long poseTick = 0L;
   private static int poseInterval = 1;
   private boolean wingsFlap = false;
   private boolean wingsFollow = true;
   private boolean wingsRigid = true;
   private final Map<UUID, Cosmetics.S> st = new HashMap<>();

   Cosmetics(AngelsVsDemons var1) {
      this.pl = var1;
   }

   private Cosmetics.S s(Player var1) {
      return this.st.computeIfAbsent(var1.getUniqueId(), var0 -> new Cosmetics.S());
   }

   void start() {
      (new BukkitRunnable() {
         int clean = 0;

         public void run() {
            Cosmetics.this.t++;
            Cosmetics.poseTick = Cosmetics.this.t;
            int var5 = Cosmetics.this.pl.cfg.getInt("cosmetics_update_interval", 0);
            Cosmetics.poseInterval = var5 > 0 ? Math.min(var5, 4) : Math.max(1, Math.min(3, Cosmetics.this.pl.cfg.getInt("deco_smoothing", 1)));
            Cosmetics.this.wingsFlap = Cosmetics.this.pl.cfg.getBoolean("wings_flap", false);
            Cosmetics.this.wingsFollow = Cosmetics.this.pl.cfg.getBoolean("wings_follow_view", true);
            Cosmetics.this.wingsRigid = Cosmetics.this.pl.cfg.getBoolean("wings_rigid", true);

            for (Player var2 : Bukkit.getOnlinePlayers()) {
               try {
                  Cosmetics.this.tick(var2);
               } catch (RuntimeException var4) {
                  Cosmetics.this.pl.getLogger().warning("cosmetics: " + var4);
               }
            }

            if (++this.clean >= 200) {
               this.clean = 0;
               Cosmetics.this.removeOrphans();
            }
         }
      }).runTaskTimer(this.pl, 1L, 1L);
   }

   void rebuild(Player var1) {
      this.clear(var1);
      this.s(var1).kind = "rebuild";
   }

   void spread(Player var1, int var2) {
      this.s(var1).spread = var2;
   }

   void swing(Player var1) {
      this.s(var1).swing = 6;
   }

   void forget(Player var1) {
      this.clear(var1);
      this.st.remove(var1.getUniqueId());
   }

   void shutdown() {
      for (Cosmetics.S var2 : this.st.values()) {
         for (ItemDisplay var4 : var2.parts.values()) {
            if (var4.isValid()) {
               var4.remove();
            }
         }
      }

      this.st.clear();
      this.removeLeftovers();
   }

   void removeLeftovers() {
      for (World var2 : Bukkit.getWorlds()) {
         for (Entity var4 : var2.getEntities()) {
            if (var4.getScoreboardTags().contains("avd")) {
               var4.remove();
            }
         }
      }
   }

   private void removeOrphans() {
      for (World var2 : Bukkit.getWorlds()) {
         for (ItemDisplay var4 : var2.getEntitiesByClass(ItemDisplay.class)) {
            if (var4.getVehicle() == null && var4.getScoreboardTags().contains("avd_deco")) {
               var4.remove();
            }
         }
      }
   }

   static void actionBar(Player var0, String var1) {
      var0.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(var1));
   }

   private void clear(Player var1) {
      Cosmetics.S var2 = this.st.get(var1.getUniqueId());
      if (var2 != null) {
         for (ItemDisplay var4 : var2.parts.values()) {
            if (var4.isValid()) {
               var4.remove();
            }
         }

         var2.parts.clear();
      }
   }

   void combat(Player player) {
      this.s(player).combat = Math.max(0, this.pl.cfg.getInt("combat_hide_seconds", 8)) * 20;
   }

   // only the wearer's view changes; everyone else keeps seeing the cosmetics
   private void updateOwnView(Player player, Cosmetics.S state) {
      if (state.combat > 0) {
         state.combat--;
      }

      for (Map.Entry<String, ItemDisplay> part : state.parts.entrySet()) {
         boolean wing = !part.getKey().equals("head");
         boolean hide = state.combat > 0
            || this.pl.cfg.getBoolean(wing ? "hide_own_wings" : "hide_own_head_piece", false);
         if (hide == player.canSee(part.getValue())) {
            if (hide) {
               player.hideEntity(this.pl, part.getValue());
            } else {
               player.showEntity(this.pl, part.getValue());
            }
         }
      }
   }

   private ItemDisplay spawnPiece(Player var1, String var2) {
      Location var3 = var1.getLocation().clone();
      var3.setYaw(0.0F);
      var3.setPitch(0.0F);
      ItemStack var4 = AngelsVsDemons.modelItem(Material.STONE, var2);
      int var5 = Math.max(0, this.pl.i("deco_smoothing"));
      ItemDisplay var6 = (ItemDisplay)var1.getWorld().spawn(var3, ItemDisplay.class, var2x -> {
         var2x.setItemStack(var4);
         var2x.setItemDisplayTransform(ItemDisplayTransform.NONE);
         var2x.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.01F, 0.01F, 0.01F), new Quaternionf()));
         var2x.setInterpolationDuration(var2.contains("_wing_") ? Math.max(0, Math.min(10, this.pl.cfg.getInt("wing_smoothing", 4))) : Math.max(0, Math.min(10, this.pl.cfg.getInt("head_smoothing", var5))));
         var2x.setPersistent(false);
         var2x.addScoreboardTag("avd");
         var2x.addScoreboardTag("avd_deco");
      });
      var1.addPassenger(var6);
      // others still see the wings; the head piece has its own setting
      if (var2.contains("_wing_") && this.pl.cfg.getBoolean("hide_own_wings", true)) {
         var1.hideEntity(this.pl, var6);
      }

      return var6;
   }

   private String wanted(Player var1) {
      if (this.pl.b("use_pack") && !var1.isDead()) {
         if (var1.getGameMode() == GameMode.SPECTATOR) {
            return "none";
         } else if (var1.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            return "none";
         } else if (!var1.isGliding() && !var1.isSwimming() && !var1.isSleeping()) {
            String var2 = this.pl.role(var1);
            if (this.pl.b("wings")) {
               boolean var3 = true;
               if (this.pl.b("hide_wings_with_elytra")) {
                  ItemStack var4 = var1.getInventory().getChestplate();
                  if (var4 != null && var4.getType() == Material.ELYTRA) {
                     var3 = false;
                  }
               }

               if (var3) {
                  var2 = var2 + "+wings";
               }
            }

            return var2;
         } else {
            return "none";
         }
      } else {
         return "none";
      }
   }

   private void build(Player var1, String var2) {
      Cosmetics.S var3 = this.s(var1);
      var3.age = 0;
      var3.still = 0;
      String var4 = var2.startsWith("angel") ? "angel" : "demon";
      ItemDisplay var5 = this.spawnPiece(var1, var4.equals("angel") ? "avd:item/halo" : "avd:item/horns");
      if (this.pl.cfg.getBoolean("hide_own_head_piece", true)) {
         var1.hideEntity(this.pl, var5);
      }

      var3.parts.put("head", var5);
      if (var2.contains("wings")) {
         var3.parts.put("wri", this.spawnPiece(var1, "avd:item/" + var4 + "_wing_right_inner"));
         var3.parts.put("wro", this.spawnPiece(var1, "avd:item/" + var4 + "_wing_right_outer"));
         var3.parts.put("wli", this.spawnPiece(var1, "avd:item/" + var4 + "_wing_left_inner"));
         var3.parts.put("wlo", this.spawnPiece(var1, "avd:item/" + var4 + "_wing_left_outer"));
      }
   }

   static double[] qaxis(char var0, double var1) {
      double var3 = Math.cos(Math.toRadians(var1 / 2.0));
      double var5 = Math.sin(Math.toRadians(var1 / 2.0));

      return switch (var0) {
         case 'x' -> new double[]{var3, var5, 0.0, 0.0};
         case 'y' -> new double[]{var3, 0.0, var5, 0.0};
         default -> new double[]{var3, 0.0, 0.0, var5};
      };
   }

   static double[] qaxisv(double[] var0, double var1) {
      double var3 = Math.cos(Math.toRadians(var1 / 2.0));
      double var5 = Math.sin(Math.toRadians(var1 / 2.0));
      return new double[]{var3, var0[0] * var5, var0[1] * var5, var0[2] * var5};
   }

   static double[] qmul(double[] var0, double[] var1) {
      return new double[]{
         var0[0] * var1[0] - var0[1] * var1[1] - var0[2] * var1[2] - var0[3] * var1[3],
         var0[0] * var1[1] + var0[1] * var1[0] + var0[2] * var1[3] - var0[3] * var1[2],
         var0[0] * var1[2] - var0[1] * var1[3] + var0[2] * var1[0] + var0[3] * var1[1],
         var0[0] * var1[3] + var0[1] * var1[2] - var0[2] * var1[1] + var0[3] * var1[0]
      };
   }

   static double[] qrot(double[] var0, double[] var1) {
      double var2 = 2.0 * (var0[2] * var1[2] - var0[3] * var1[1]);
      double var4 = 2.0 * (var0[3] * var1[0] - var0[1] * var1[2]);
      double var6 = 2.0 * (var0[1] * var1[1] - var0[2] * var1[0]);
      return new double[]{
         var1[0] + var0[0] * var2 + var0[2] * var6 - var0[3] * var4,
         var1[1] + var0[0] * var4 + var0[3] * var2 - var0[1] * var6,
         var1[2] + var0[0] * var6 + var0[1] * var4 - var0[2] * var2
      };
   }

   static double wrap(double var0) {
      return ((var0 + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
   }

   static double flapShape(double var0) {
      double var2 = (var0 % 1.0 + 1.0) % 1.0;
      return var2 < 0.4 ? Math.cos(var2 / 0.4 * Math.PI) : -Math.cos((var2 - 0.4) / 0.6 * Math.PI);
   }

   static double foldShape(double var0) {
      double var2 = (var0 % 1.0 + 1.0) % 1.0;
      return var2 < 0.4 ? 0.0 : Math.sin((var2 - 0.4) / 0.6 * Math.PI);
   }

   private static void pose(ItemDisplay var0, double[] var1, double[] var2, double[] var3, double[] var4, double var5, double[] var7) {
      if (poseInterval > 1 && poseTick % (long)poseInterval != 0L) {
         return;
      }

      double[] var8 = qrot(var4, new double[]{var5 * var7[0], var5 * var7[1], var5 * var7[2]});
      double[] var9 = qrot(var1, new double[]{var3[0] - var2[0] - var8[0], var3[1] - var2[1] - var8[1], var3[2] - var2[2] - var8[2]});
      double[] var10 = qmul(var1, var4);
      var0.setTransformation(
         new Transformation(
            new Vector3f((float)(var2[0] + var9[0]), (float)(var2[1] + var9[1]), (float)(var2[2] + var9[2])),
            new Quaternionf((float)var10[1], (float)var10[2], (float)var10[3], (float)var10[0]),
            new Vector3f((float)var5, (float)var5, (float)var5),
            new Quaternionf()
         )
      );
      var0.setInterpolationDelay(0);
   }

   private void tick(Player var1) {
      Cosmetics.S var2 = this.s(var1);
      String var3 = this.wanted(var1);
      if (var3.equals("none")) {
         for (Entity var5 : new ArrayList<Entity>(var1.getPassengers())) {
            if (var5.getScoreboardTags().contains("avd") || var5.getScoreboardTags().contains("avd_deco")) {
               var5.remove();
            }
         }
      }

      if (!var3.equals(var2.kind)) {
         this.clear(var1);
         var2.kind = var3;
         if (var3.equals("none")) {
            return;
         }

         this.build(var1, var3);
      }

      if (!var3.equals("none")) {
         this.updateOwnView(var1, var2);
         for (Entity var82 : new ArrayList<Entity>(var1.getPassengers())) {
            if (!var2.parts.containsValue(var82) && (var82.getScoreboardTags().contains("avd") || var82.getScoreboardTags().contains("avd_deco"))) {
               var82.remove();
            }
         }

         for (ItemDisplay var83 : var2.parts.values()) {
            if (!var83.isValid()) {
               var2.kind = "rebuild";
               return;
            }

            if (var83.getVehicle() != var1) {
               if (var83.getWorld() != var1.getWorld()) {
                  var2.kind = "rebuild";
                  return;
               }

               var1.addPassenger(var83);
            }
         }

         Location var81 = var1.getLocation();
         double var84 = var81.getYaw();
         double var7 = var81.getPitch();
         double var9 = var2.by == null ? var84 : var2.by;
         double var13 = 0.0;
         double var15 = var9;
         if (var2.lastLoc != null && var2.lastLoc.getWorld() == var81.getWorld()) {
            double var17 = var81.getX() - var2.lastLoc.getX();
            double var19 = var81.getZ() - var2.lastLoc.getZ();
            var13 = var81.getY() - var2.lastLoc.getY();
            if (var17 * var17 + var19 * var19 > 0.0025) {
               var15 = Math.toDegrees(Math.atan2(var19, var17)) - 90.0;
               if (Math.abs(wrap(var84 - var15)) > 95.0) {
                  var15 -= 180.0;
               }
            }
         }

         var2.lastLoc = var81;
         if (var2.swing > 0) {
            var2.swing--;
            var15 = var84;
         }

         var9 += wrap(var15 - var9) * 0.3;
         double var87 = wrap(var84 - var9);
         if (var87 > 50.0) {
            var9 += var87 - 50.0;
         } else if (var87 < -50.0) {
            var9 += var87 + 50.0;
         }

         double var86 = wrap(var9);
         var2.tv = var2.tv + (wrap(var86 - var9) - var2.tv) * 0.3;
         var2.by = var86;
         double var88 = Math.max(-28.0, Math.min(28.0, var2.tv * 2.4));
         var2.lagv = (var2.lagv + (var88 - var2.lag) * 0.18) * 0.78;
         var2.lag = var2.lag + var2.lagv;
         double var21 = Math.max(-22.0, Math.min(22.0, var2.tv * 1.6));
         var2.sn = var2.sn + ((var1.isSneaking() ? 1 : 0) - var2.sn) * 0.45;
         double var23 = var2.sn;
         var2.age++;
         double var25 = Math.min(1.0, var2.age / 12.0);
         double var27 = Math.max(0.02, 1.0 - (1.0 - var25) * (1.0 - var25) * (1.0 - var25));
         // once a player has held the same pose for a while, there is nothing to update
         boolean moved = Math.abs(wrap(var84 - var2.seenYaw)) > 0.5 || Math.abs(var7 - var2.seenPitch) > 0.5
            || Math.abs(wrap(var86 - var2.seenBody)) > 0.5 || var1.isSneaking() != var2.seenSneak;
         if (moved) {
            var2.seenYaw = var84;
            var2.seenPitch = var7;
            var2.seenBody = var86;
            var2.seenSneak = var1.isSneaking();
            var2.still = 0;
         } else if (++var2.still > 30 && !this.wingsFlap && !this.pl.cfg.getBoolean("halo_animation", false)) {
            return;
         }

         boolean var29 = this.pl.isAngel(var1);
         boolean haloAnimated = this.pl.cfg.getBoolean("halo_animation", false);
         ItemDisplay var30 = var2.parts.get("head");
         if (var30 != null) {
            double[] var31 = qmul(qaxis('y', -var84), qaxis('x', var7));
            double[] var32 = new double[]{0.0, -0.39 - 0.07 * var23, 0.0};
            if (var29) {
               pose(
                  var30,
                  var31,
                  var32,
                  new double[]{0.0, 0.27 - 0.07 * var23 + (haloAnimated ? 0.025 * Math.sin(Math.toRadians(this.t * 5L)) : 0.0), 0.0},
                  qaxis('y', haloAnimated ? this.t * 2.5 % 360.0 : 0.0),
                  this.pl.d("halo_scale") * var27,
                  new double[]{0.0, -0.4375, 0.0}
               );
            } else {
               pose(
                  var30,
                  var31,
                  var32,
                  new double[]{0.0, -0.06 - 0.07 * var23, 0.0},
                  new double[]{1.0, 0.0, 0.0, 0.0},
                  this.pl.d("horns_scale") * var27,
                  new double[]{0.0, -0.5, 0.0}
               );
            }
         }

         if (var2.parts.containsKey("wri")) {
            if (var2.spread > 0) {
               var2.spread--;
            }

            if (var2.burst > 0) {
               var2.burst--;
            }

            if (this.pl.b("idle_flap") && this.wingsFlap) {
               int var89 = this.pl.i("idle_flap_min") * 20;
               int var91 = Math.max(var89 + 1, this.pl.i("idle_flap_max") * 20);
               if (var2.nextFlap < 0) {
                  var2.nextFlap = ThreadLocalRandom.current().nextInt(var89, var91 + 1);
               }

               if (--var2.nextFlap <= 0) {
                  var2.nextFlap = ThreadLocalRandom.current().nextInt(var89, var91 + 1);
                  if (var1.isOnGround() && !var1.isSneaking()) {
                     var2.burst = ThreadLocalRandom.current().nextInt(26, 41);
                     if (this.pl.b("idle_flap_sound")) {
                        this.pl.sfx(var1.getLocation(), var29 ? "entity.phantom.flap" : "entity.ender_dragon.flap", var29 ? 0.35F : 0.3F, var29 ? 1.6F : 1.4F);
                     }
                  }
               }
            }

            var2.air = var1.isOnGround() ? 0 : var2.air + 1;
            double var90 = 6.0;
            double var33 = 4.0;
            double var35 = 10.0;
            double var37 = 9.0;
            if (var2.spread > 0) {
               var90 = -18.0;
               var33 = 14.0;
               var35 = 7.0;
               var37 = 16.0;
            } else if (var1.isFlying()) {
               var90 = -8.0;
               var33 = 8.0;
               var35 = 26.0;
               var37 = 32.0;
            } else if (var2.air > 12) {
               if (var13 < -0.3) {
                  var90 = -10.0;
                  var33 = 10.0;
                  var35 = 22.0;
                  var37 = 30.0;
               } else {
                  var90 = -2.0;
                  var33 = 12.0;
               }
            } else if (!var1.isOnGround()) {
               var90 = 2.0;
               var33 = 9.0;
            } else if (var1.isSprinting()) {
               var90 = 18.0;
               var33 = -3.0;
            } else if (var1.isSneaking()) {
               var90 = 14.0;
               var33 = -4.0;
               var35 = 0.0;
            } else if (var2.burst > 0) {
               var90 = -8.0;
               var33 = 12.0;
               var35 = 24.0;
               var37 = 34.0;
               if (var2.burst < 8) {
                  var35 = 10.0;
                  var37 = 22.0;
               }
            }

            if (!var29) {
               var37 *= 0.8;
               var35 *= 1.1;
            }

            boolean var39 = this.wingsFlap;
            if (!var39) {
               var35 = 0.0;
               var90 = var1.isSneaking() ? 14.0 : 6.0;
               var33 = var1.isSneaking() ? -4.0 : 4.0;
            }

            var2.wfo = var2.wfo + (var90 - var2.wfo) * 0.25;
            var2.wli = var2.wli + (var33 - var2.wli) * 0.25;
            var2.wam = var2.wam + (var35 - var2.wam) * (var2.burst > 0 ? 0.35 : 0.2);
            var2.wph = (var2.wph + var37) % 360.0;
            double var40 = var2.wph / 360.0;
            double var42 = var2.wam;
            double var44 = flapShape(var40);
            double var46 = flapShape(var40 - 0.09) - var44;
            double var48 = var2.wli + var42 * var44 + (this.wingsFlap ? 1.2 * Math.sin(Math.toRadians(this.t * 4L)) : 0.0);
            double var50 = var2.wfo + var42 * 0.35 * foldShape(var40);
            boolean var52 = this.wingsFollow;
            if (var52 || this.wingsRigid) {
               var21 = 0.0;
            }

            // turns arrive unevenly (none one tick, two the next), so ease toward the view direction
            var2.viewYaw = Double.isNaN(var2.viewYaw) ? var84 : wrap(var2.viewYaw + wrap(var84 - var2.viewYaw) * 0.5);
            double[] var53 = qaxis('y', var52 ? -var2.viewYaw : -(var86 - (this.wingsRigid ? 0.0 : var2.lag)));
            double[] var54 = new double[]{0.0, 0.0, 0.0};
            double[] var55 = qaxis('x', 28.0 * var23);
            double var56 = this.pl.d("wing_scale") * var27;
            double[] var58 = var29 ? new double[]{0.1125, -0.875, -0.2375} : new double[]{0.1125, -0.75, -0.2375};
            double[] var59 = var29 ? new double[]{0.474, -0.1583, -0.4646} : new double[]{0.5615, -0.0519, -0.549};
            double[] var60 = var29 ? new double[]{1.1294, -0.565, -0.8614} : new double[]{0.6557, 0.452, -0.6346};
            double[] var61 = new double[]{0.7697, -0.3993, -0.4981};
            boolean var62 = this.pl.b("wing_particles") && var42 > 8.0 && this.t % 3L == 0L;

            for (int var66 : new int[]{-1, 1}) {
               String var67 = var66 < 0 ? "wr" : "wl";
               double[] var68 = qmul(var55, qmul(qaxis('y', var66 * var50), qaxis('z', var66 * (var48 + var66 * var21))));
               double[] var69;
               if (!var29) {
                  double var70 = var42 * 0.9 * var46 + var42 * 0.25 * var44;
                  var69 = qaxisv(new double[]{var66 * var61[0], var61[1], var61[2]}, var66 * var70);
               } else {
                  double var92 = var42 * 0.75 * var46 + var42 * 0.15 * var44;
                  double var72 = var42 * 0.55 * foldShape(var40 - 0.04);
                  var69 = qmul(qaxis('y', var66 * var72), qaxis('z', var66 * var92));
               }

               double[] var93 = new double[]{var66 * var58[0], var58[1], var58[2]};
               double[] var71 = new double[]{var66 * var59[0], var59[1], var59[2]};
               double[] var94 = new double[]{var66 * 0.13, -0.47 + this.pl.cfg.getDouble("wings_height", -0.3) + 0.079 * var23, -0.15 - 0.015 * var23};
               ItemDisplay var73 = var2.parts.get(var67 + "i");
               ItemDisplay var74 = var2.parts.get(var67 + "o");
               if (var73 != null) {
                  pose(var73, var53, var54, var94, var68, var56, var93);
               }

               double[] var75 = qrot(var68, new double[]{var56 * (var71[0] - var93[0]), var56 * (var71[1] - var93[1]), var56 * (var71[2] - var93[2])});
               double[] var76 = new double[]{var94[0] + var75[0], var94[1] + var75[1], var94[2] + var75[2]};
               double[] var77 = qmul(var68, var69);
               if (var74 != null) {
                  pose(var74, var53, var54, var76, var77, var56, var71);
               }

               if (var62) {
                  double[] var78 = qrot(
                     var77, new double[]{var56 * (var66 * var60[0] - var71[0]), var56 * (var60[1] - var71[1]), var56 * (var60[2] - var71[2])}
                  );
                  var78 = qrot(var53, new double[]{var76[0] + var78[0], var76[1] + var78[1], var76[2] + var78[2]});
                  wingParticle(var1, var78, var29);
               }
            }
         }
      }
   }

   private static void wingParticle(Player var0, double[] var1, boolean var2) {
      double var3 = var0.isSneaking() ? 1.5 : 1.8;
      Location var5 = var0.getLocation().add(var1[0], var1[1] + var3, var1[2]);
      World var6 = var0.getWorld();
      if (var2) {
         var6.spawnParticle(Particle.DUST, var5, 1, 0.05, 0.05, 0.05, 0.0, new DustOptions(Color.fromRGB(255, 255, 255), 0.9F), false);
         var6.spawnParticle(Particle.END_ROD, var5, 1, 0.05, 0.05, 0.05, 0.01, null, false);
      } else {
         var6.spawnParticle(Particle.FLAME, var5, 1, 0.05, 0.05, 0.05, 0.005, null, false);
         var6.spawnParticle(Particle.DUST, var5, 1, 0.05, 0.05, 0.05, 0.0, new DustOptions(Color.fromRGB(120, 0, 0), 1.0F), false);
      }
   }

   private static final class S {
      String kind = "rebuild";
      final Map<String, ItemDisplay> parts = new LinkedHashMap<>();
      Double by;
      Location lastLoc;
      double tv;
      double lag;
      double lagv;
      double sn;
      double wfo = 6.0;
      double wli = 4.0;
      double wam = 0.0;
      double wph = 0.0;
      int age;
      int still;
      int combat;
      double seenYaw;
      double viewYaw = Double.NaN;
      double seenPitch;
      double seenBody;
      boolean seenSneak;
      int swing;
      int spread;
      int burst;
      int air;
      int nextFlap = -1;
   }
}
