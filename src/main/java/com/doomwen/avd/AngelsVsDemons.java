package com.doomwen.avd;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.Particle.DustOptions;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.ItemDisplay.ItemDisplayTransform;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

public final class AngelsVsDemons extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
   FileConfiguration cfg;
   private File dataFile;
   private YamlConfiguration data;
   final Map<UUID, String> roles = new HashMap<>();
   final Map<UUID, Integer> levels = new HashMap<>();
   private final Map<UUID, Set<UUID>> trust = new HashMap<>();
   private final Set<UUID> controls = new HashSet<>();
   private Location demonSpawn;
   private boolean maceCrafted;
   private boolean pvp = true;
   private final Map<UUID, Map<String, Integer>> cds = new HashMap<>();
   final SoulSplit split = new SoulSplit(this);
   final DeathChoice choice = new DeathChoice(this);
   private final Set<UUID> askChoice = new HashSet<>();
   private final Map<UUID, Integer> souls = new HashMap<>();
   private final Map<UUID, java.util.ArrayDeque<Long>> soulTimes = new HashMap<>();

   int soulCount(UUID var1) {
      java.util.ArrayDeque<Long> var2 = this.soulTimes.get(var1);
      if (var2 == null) {
         return 0;
      } else {
         long var3 = System.currentTimeMillis();
         long var5 = Math.max(1, this.cfg.getInt("soul_duration", 4)) * 1000L;

         while (!var2.isEmpty() && var3 - var2.peekFirst() >= var5) {
            var2.pollFirst();
         }

         this.souls.put(var1, var2.size());
         return var2.size();
      }
   }

   void addSoul(UUID var1) {
      this.soulCount(var1);
      java.util.ArrayDeque<Long> var2 = this.soulTimes.computeIfAbsent(var1, var0 -> new java.util.ArrayDeque<>());
      if (var2.size() < this.i("max_souls")) {
         var2.addLast(System.currentTimeMillis());
      }

      this.souls.put(var1, var2.size());
   }

   void clearSouls(UUID var1) {
      this.soulTimes.remove(var1);
      this.souls.put(var1, 0);
   }
   private final Map<UUID, Integer> furyHits = new HashMap<>();
   private final Map<UUID, Integer> bladeHits = new HashMap<>();
   private final Set<UUID> toNether = new HashSet<>();
   private final Map<UUID, UUID> fireballs = new HashMap<>();
   private final Map<UUID, UUID> skulls = new HashMap<>();
   private final Set<UUID> ownExplosions = new HashSet<>();
   private final Map<UUID, Location> lastPos = new HashMap<>();
   private final Map<UUID, Integer> spin = new HashMap<>();
   Cosmetics cosmetics;
   Cinematic cinematic;

   public void onEnable() {
      this.saveDefaultConfig();
      this.reloadConfig();
      this.cfg = this.getConfig();
      this.loadData();
      Bukkit.getPluginManager().registerEvents(this, this);
      Bukkit.getPluginManager().registerEvents(this.split, this);
      Bukkit.getPluginManager().registerEvents(this.choice, this);

      for (String var2 : Arrays.asList(
         "ability1",
         "ability2",
         "controls",
         "levelinfo",
         "level",
         "settype",
         "select",
         "cooldown",
         "trust",
         "untrust",
         "weapons",
         "levelitem",
         "pvp",
         "demonspawn",
         "avdreload"
      )) {
         PluginCommand var3 = this.getCommand(var2);
         if (var3 != null) {
            var3.setExecutor(this);
            var3.setTabCompleter(this);
         }
      }

      this.registerRecipes();
      this.cosmetics = new Cosmetics(this);
      this.cosmetics.removeLeftovers();
      this.cosmetics.start();
      this.cinematic = new Cinematic(this);
      Bukkit.getPluginManager().registerEvents(this.cinematic, this);
      (new BukkitRunnable() {
         public void run() {
            AngelsVsDemons.this.secondTick();
         }
      }).runTaskTimer(this, 20L, 20L);
      (new BukkitRunnable() {
         public void run() {
            for (Player var2 : Bukkit.getOnlinePlayers()) {
               AngelsVsDemons.this.actionbar(var2);
            }
         }
      }).runTaskTimer(this, 10L, 20L);
      (new BukkitRunnable() {
         public void run() {
            for (Player var2 : Bukkit.getOnlinePlayers()) {
               if (var2.getGameMode() != GameMode.SPECTATOR) {
                  AngelsVsDemons.this.auras(var2);
               }
            }
         }
      }).runTaskTimer(this, 4L, 4L);
      (new BukkitRunnable() {
         public void run() {
            AngelsVsDemons.this.saveData();
         }
      }).runTaskTimer(this, 6000L, 6000L);

      for (Player var5 : Bukkit.getOnlinePlayers()) {
         this.ensurePlayer(var5);
         this.refreshName(var5);
      }

      this.getLogger().info("Angels vs Demons enabled.");
   }

   public void onDisable() {
      if (this.split != null) {
         this.split.shutdown();
      }

      if (this.cinematic != null) {
         this.cinematic.shutdown();
      }

      if (this.cosmetics != null) {
         this.cosmetics.shutdown();
      }

      Bukkit.removeRecipe(new NamespacedKey(this, "angelic_blade"));
      Bukkit.removeRecipe(new NamespacedKey(this, "demonic_blade"));
      Bukkit.removeRecipe(new NamespacedKey(this, "rebirth"));
      Bukkit.removeRecipe(new NamespacedKey(this, "corruption"));
      this.saveData();
   }

   int i(String var1) {
      return this.cfg.getInt(var1);
   }

   double d(String var1) {
      return this.cfg.getDouble(var1);
   }

   boolean b(String var1) {
      return this.cfg.getBoolean(var1);
   }

   String s(String var1) {
      String var2 = this.cfg.getString(var1);
      return var2 == null ? "" : var2;
   }

   static String c(String var0) {
      return ChatColor.translateAlternateColorCodes('&', var0);
   }

   private void loadData() {
      this.dataFile = new File(this.getDataFolder(), "data.yml");
      this.data = YamlConfiguration.loadConfiguration(this.dataFile);
      this.roles.clear();
      this.levels.clear();
      this.trust.clear();
      this.controls.clear();
      ConfigurationSection var1 = this.data.getConfigurationSection("players");
      if (var1 != null) {
         Iterator<String> var2 = var1.getKeys(false).iterator();

         label49:
         while (true) {
            String var3;
            UUID var4;
            while (true) {
               if (!var2.hasNext()) {
                  break label49;
               }

               var3 = (String)var2.next();

               try {
                  var4 = UUID.fromString(var3);
                  break;
               } catch (IllegalArgumentException var10) {
               }
            }

            this.roles.put(var4, this.data.getString("players." + var3 + ".role", "angel"));
            this.levels.put(var4, this.data.getInt("players." + var3 + ".level", 0));
            if (this.data.getBoolean("players." + var3 + ".controls", false)) {
               this.controls.add(var4);
            }

            HashSet<UUID> var5 = new HashSet<>();

            for (String var7 : this.data.getStringList("players." + var3 + ".trust")) {
               try {
                  var5.add(UUID.fromString(var7));
               } catch (IllegalArgumentException var9) {
               }
            }

            this.trust.put(var4, var5);
         }
      }

      this.maceCrafted = this.data.getBoolean("mace_crafted", false);
      this.pvp = this.data.getBoolean("pvp", true);
      String var11 = this.data.getString("demonspawn.world");
      if (var11 != null && Bukkit.getWorld(var11) != null) {
         this.demonSpawn = new Location(
            Bukkit.getWorld(var11),
            this.data.getDouble("demonspawn.x"),
            this.data.getDouble("demonspawn.y"),
            this.data.getDouble("demonspawn.z"),
            (float)this.data.getDouble("demonspawn.yaw"),
            (float)this.data.getDouble("demonspawn.pitch")
         );
      }
   }

   void saveData() {
      if (this.data != null) {
         this.data.set("players", null);
         HashSet<UUID> var1 = new HashSet<>(this.roles.keySet());
         var1.addAll(this.levels.keySet());

         for (UUID var3 : var1) {
            String var4 = "players." + var3;
            this.data.set(var4 + ".role", this.roles.getOrDefault(var3, "angel"));
            this.data.set(var4 + ".level", this.levels.getOrDefault(var3, 0));
            this.data.set(var4 + ".controls", this.controls.contains(var3));
            ArrayList<String> var5 = new ArrayList<>();

            for (UUID var7 : this.trust.getOrDefault(var3, new HashSet<>())) {
               var5.add(var7.toString());
            }

            this.data.set(var4 + ".trust", var5);
         }

         this.data.set("mace_crafted", this.maceCrafted);
         this.data.set("pvp", this.pvp);
         if (this.demonSpawn != null && this.demonSpawn.getWorld() != null) {
            this.data.set("demonspawn.world", this.demonSpawn.getWorld().getName());
            this.data.set("demonspawn.x", this.demonSpawn.getX());
            this.data.set("demonspawn.y", this.demonSpawn.getY());
            this.data.set("demonspawn.z", this.demonSpawn.getZ());
            this.data.set("demonspawn.yaw", (double)this.demonSpawn.getYaw());
            this.data.set("demonspawn.pitch", (double)this.demonSpawn.getPitch());
         }

         try {
            this.data.save(this.dataFile);
         } catch (IOException var8) {
            this.getLogger().warning("Could not save data.yml: " + var8.getMessage());
         }
      }
   }

   String role(Player var1) {
      return this.roles.getOrDefault(var1.getUniqueId(), "angel");
   }

   boolean isAngel(Player var1) {
      return this.role(var1).equals("angel");
   }

   int getLevel(Player var1) {
      return this.levels.getOrDefault(var1.getUniqueId(), 0);
   }

   void setLevel(Player var1, int var2) {
      this.levels.put(var1.getUniqueId(), Math.max(0, Math.min(var2, this.i("max_level"))));
   }

   void setRole(Player var1, String var2) {
      this.roles.put(var1.getUniqueId(), var2);
      this.refreshName(var1);
      if (this.cosmetics != null) {
         this.cosmetics.rebuild(var1);
      }
   }

   private void ensurePlayer(Player var1) {
      if (!this.roles.containsKey(var1.getUniqueId())) {
         this.roles.put(var1.getUniqueId(), "angel");
         this.levels.put(var1.getUniqueId(), 0);
      }
   }

   void refreshName(Player var1) {
      String var2 = this.isAngel(var1) ? c(this.s("angel_icon") + " &7| &f" + var1.getName()) : c(this.s("demon_icon") + " &7| &c" + var1.getName());
      var1.setDisplayName(var2);
      var1.setPlayerListName(var2);
   }

   int cd(Player var1, String var2) {
      Map<String, Integer> var3 = this.cds.get(var1.getUniqueId());
      return var3 == null ? 0 : var3.getOrDefault(var2, 0);
   }

   void setCd(Player var1, String var2, int var3) {
      this.cds.computeIfAbsent(var1.getUniqueId(), var0 -> new HashMap<>()).put(var2, var3);
   }

   private String cdText(Player var1, String var2) {
      int var3 = this.cd(var1, var2);
      return var3 <= 0 ? "&aReady" : "&c" + var3 + "s";
   }

   boolean canHurt(Entity var1, Entity var2) {
      return this.trust.getOrDefault(var1.getUniqueId(), new HashSet<>()).contains(var2.getUniqueId())
         ? false
         : !this.trust.getOrDefault(var2.getUniqueId(), new HashSet<>()).contains(var1.getUniqueId());
   }

   void notify(Player var1, String var2) {
      this.setCd(var1, "bar", 2);
      Cosmetics.actionBar(var1, c(var2));
   }

   void sfx(Location var1, String var2, float var3, float var4) {
      if (var1.getWorld() != null) {
         for (Player var6 : var1.getWorld().getPlayers()) {
            if (var6.getLocation().distance(var1) <= 24.0) {
               var6.playSound(var1, var2, var3, var4);
            }
         }
      }
   }

   private static String nameOf(ItemStack var0) {
      if (var0 != null && var0.hasItemMeta()) {
         ItemMeta var1 = var0.getItemMeta();
         return var1 != null && var1.hasDisplayName() ? ChatColor.stripColor(var1.getDisplayName()) : "";
      } else {
         return "";
      }
   }

   boolean wrongBlade(Player var1, ItemStack var2) {
      if (this.isAngelBlade(var2) && !this.isAngel(var1)) {
         return true;
      } else {
         return this.isDemonBlade(var2) && this.isAngel(var1);
      }
   }

   boolean isAngelBlade(ItemStack var1) {
      return var1 != null && var1.getType() == Material.NETHERITE_SWORD && nameOf(var1).contains("Angelic Blade");
   }

   boolean isDemonBlade(ItemStack var1) {
      return var1 != null && var1.getType() == Material.NETHERITE_SWORD && nameOf(var1).contains("Demonic Blade");
   }

   void overlay(Player var1, String var2, String var3) {
      if (this.b("use_pack")) {
         var1.sendTitle(var3 + var2, "", 0, 20, 10);
      }
   }

   void trueDamage(LivingEntity var1, double var2, Entity var4) {
      if (!var1.isDead()) {
         if (var1.getHealth() - var2 <= 0.0) {
            var1.damage(1000.0, var4);
         } else {
            var1.setHealth(var1.getHealth() - var2);
         }
      }
   }

   static ItemStack named(Material var0, String var1, List<String> var2) {
      ItemStack var3 = new ItemStack(var0);
      ItemMeta var4 = var3.getItemMeta();
      if (var4 != null) {
         var4.setDisplayName(c(var1));
         ArrayList<String> var5 = new ArrayList<>();

         for (String var7 : var2) {
            var5.add(c(var7));
         }

         var4.setLore(var5);
         var3.setItemMeta(var4);
      }

      return var3;
   }

   ItemStack levelItem() {
      return this.packItem(named(Material.ECHO_SHARD, "&aExtra Level", List.of("&bRight click to consume")), "avd:item/extra_level");
   }

   ItemStack rebirthItem() {
      return this.packItem(named(Material.AMETHYST_SHARD, "&d&lRebirth", List.of("&7Become an Angel.. Again")), "avd:item/rebirth");
   }

   ItemStack corruptionItem() {
      return this.packItem(named(Material.PRISMARINE_SHARD, "&4&lCorruption", List.of("&7Fall, and become a Demon")), "avd:item/corruption");
   }

   private ItemStack packItem(ItemStack item, String model) {
      if (this.b("use_pack")) {
         ItemMeta meta = item.getItemMeta();
         meta.setItemModel(NamespacedKey.fromString(model));
         item.setItemMeta(meta);
      }

      return item;
   }

   ItemStack blade(boolean var1) {
      ItemStack var2 = var1
         ? named(
            Material.NETHERITE_SWORD,
            "&f&lAngelic Blade",
            List.of("&6ᴀʙɪʟɪᴛʏ", "&b(Offhand) &7Next hit turns your enemy into a statue", "&7Every 10th hit flashbangs your enemy")
         )
         : named(
            Material.NETHERITE_SWORD,
            "&c&lDemonic Blade",
            List.of("&6ᴀʙɪʟɪᴛʏ", "&b(Offhand) &7Shoot 3 wither skulls", "&b(Shift + Offhand) &7Spend souls to heal", "&7Every hit or mob kill gives you a soul", "&7Souls fade after a few seconds")
         );
      ItemMeta var3 = var2.getItemMeta();
      if (var3 != null) {
         var3.addEnchant(Enchantment.SHARPNESS, 5, true);
         if (var1) {
            var3.addEnchant(Enchantment.SMITE, 5, true);
         } else {
            var3.addEnchant(Enchantment.FIRE_ASPECT, 4, true);
         }

         if (this.b("use_pack")) {
            NamespacedKey var4 = NamespacedKey.fromString(this.s(var1 ? "angel_blade_model" : "demon_blade_model"));
            if (var4 != null) {
               var3.setItemModel(var4);
            }
         }

         var2.setItemMeta(var3);
      }

      return var2;
   }

   static ItemStack modelItem(Material var0, String var1) {
      ItemStack var2 = new ItemStack(var0);
      ItemMeta var3 = var2.getItemMeta();
      NamespacedKey var4 = NamespacedKey.fromString(var1);
      if (var3 != null && var4 != null) {
         var3.setItemModel(var4);
         var2.setItemMeta(var3);
      }

      return var2;
   }

   static void dust(Location var0, int var1, int var2, int var3, float var4) {
      if (var0.getWorld() != null) {
         var0.getWorld().spawnParticle(Particle.DUST, var0, 1, 0.0, 0.0, 0.0, 0.0, new DustOptions(Color.fromRGB(var1, var2, var3), var4), false);
      }
   }

   static void ring(Location var0, double var1, int var3, int var4, int var5, int var6, float var7) {
      int count = Math.max(8, var3 / 2);

      for (int var8 = 1; var8 <= count; var8++) {
         double var9 = Math.toRadians(var8 * 360.0 / count);
         dust(var0.clone().add(var1 * Math.cos(var9), 0.0, var1 * Math.sin(var9)), var4, var5, var6, var7);
      }
   }

   static void crown(Location var0) {
      for (int var1 = 1; var1 <= 6; var1++) {
         double var2 = Math.toRadians(var1 * 60);

         for (int var4 = 1; var4 <= 3; var4++) {
            double var5 = 0.26 + 0.03 * var4;
            dust(var0.clone().add(var5 * Math.cos(var2), 0.1 * var4, var5 * Math.sin(var2)), 170, 0, 0, 0.8F);
         }
      }
   }

   // frozen by the statue ability, or the body / soul of a soul split
   boolean isStatue(Entity entity) {
      if (entity instanceof Player player) {
         return this.cd(player, "frozen") > 0 || this.split.active(player);
      }

      return this.split.isBody(entity);
   }

   void ability1(Player var1) {
      if (!this.isStatue(var1) && !this.isStunned(var1)) {
         if (this.getLevel(var1) < this.i("level_ability1")) {
            this.notify(var1, "&c\ud83d\udd12 Reach level " + this.i("level_ability1") + " to unlock this ability");
         } else {
            if (this.isAngel(var1)) {
               this.divineLight(var1);
            } else {
               this.hellChains(var1);
            }
         }
      }
   }

   void ability2(Player var1) {
      if (!this.isStatue(var1) && !this.isStunned(var1)) {
         if (this.getLevel(var1) < this.i("level_ability2")) {
            this.notify(var1, "&c\ud83d\udd12 Reach level " + this.i("level_ability2") + " to unlock this ability");
         } else {
            if (this.isAngel(var1)) {
               this.angelFury(var1);
            } else {
               this.hellfire(var1);
            }
         }
      }
   }


   private org.bukkit.entity.BlockDisplay spawnGlow(
      Location var1, Material var2, org.joml.Vector3f var3, org.joml.Quaternionf var4, org.joml.Vector3f var5
   ) {
      return var1.getWorld().spawn(var1, org.bukkit.entity.BlockDisplay.class, var5x -> {
         var5x.setBlock(var2.createBlockData());
         var5x.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
         var5x.setTransformation(new org.bukkit.util.Transformation(var3, var4, var5, new org.joml.Quaternionf()));
         var5x.setViewRange(4.0F);
         var5x.setPersistent(false);
         var5x.addScoreboardTag("avd");
      });
   }

   private void lightPillar(Entity target) {
      // copy without the target's look direction, otherwise the pillar leans with it
      Location var1 = target.getLocation().clone();
      var1.setYaw(0.0F);
      var1.setPitch(0.0F);
      if (this.b("use_pack") && this.cfg.getBoolean("lightning_model", true)) {
         this.lightningStrike(var1);
         return;
      }

      final float var2 = (float)target.getWidth();
      final org.bukkit.entity.BlockDisplay var3 = this.spawnGlow(
         var1, Material.WHITE_STAINED_GLASS, new org.joml.Vector3f(-var2 / 2.0F, -2.0F, -var2 / 2.0F), new org.joml.Quaternionf(), new org.joml.Vector3f(var2, 60.0F, var2)
      );
      final org.bukkit.entity.BlockDisplay var4 = this.spawnGlow(
         var1, Material.WHITE_STAINED_GLASS, new org.joml.Vector3f(var2 / 2.0F, -2.0F, -var2 / 2.0F), new org.joml.Quaternionf(), new org.joml.Vector3f(-var2, 60.0F, var2)
      );
      (new BukkitRunnable() {
            int n = 0;

            public void run() {
               if (!var3.isValid()) {
                  var4.remove();
                  this.cancel();
               } else {
                  if (this.n == 6) {
                     var3.setInterpolationDelay(0);
                     var3.setInterpolationDuration(10);
                     var3.setTransformation(
                        new org.bukkit.util.Transformation(
                           new org.joml.Vector3f(-0.02F, -2.0F, -0.02F),
                           new org.joml.Quaternionf(),
                           new org.joml.Vector3f(0.04F, 60.0F, 0.04F),
                           new org.joml.Quaternionf()
                        )
                     );
                     var4.setInterpolationDelay(0);
                     var4.setInterpolationDuration(10);
                     var4.setTransformation(
                        new org.bukkit.util.Transformation(
                           new org.joml.Vector3f(0.02F, -2.0F, -0.02F),
                           new org.joml.Quaternionf(),
                           new org.joml.Vector3f(-0.04F, 60.0F, 0.04F),
                           new org.joml.Quaternionf()
                        )
                     );
                  }

                  if (this.n >= 18) {
                     var3.remove();
                     var4.remove();
                     this.cancel();
                  }

                  this.n++;
               }
            }
         })
         .runTaskTimer(this, 0L, 1L);
   }

   // a glass block that grows from the caster out to the ability's radius.
   // the second, mirrored copy makes it visible from inside as well
   private void expandBlock(Location center, double radius, Material material, long lifeTicks, Player hideFrom) {
      if (center.getWorld() == null) {
         return;
      }

      Location origin = center.clone();
      origin.setYaw(0.0F);
      origin.setPitch(0.0F);
      float size = (float)(radius * 2.0);

      for (float side : new float[]{1.0F, -1.0F}) {
         org.bukkit.entity.BlockDisplay cube = this.spawnGlow(
            origin, material, new org.joml.Vector3f(0.0F, 1.0F, 0.0F), new org.joml.Quaternionf(), new org.joml.Vector3f(side * 0.01F, 0.01F, 0.01F)
         );
         if (hideFrom != null) {
            hideFrom.hideEntity(this, cube);
         }

         // grow fast then ease into place, and shrink away at the end instead of popping out
         Bukkit.getScheduler().runTaskLater(this, () -> this.glideBlock(cube, side, size * 0.75F, 4), 2L);
         Bukkit.getScheduler().runTaskLater(this, () -> this.glideBlock(cube, side, size, 6), 6L);
         Bukkit.getScheduler().runTaskLater(this, () -> this.glideBlock(cube, side, 0.01F, 6), Math.max(12L, lifeTicks - 6L));
         Bukkit.getScheduler().runTaskLater(this, cube::remove, Math.max(12L, lifeTicks - 6L) + 7L);
      }
   }

   // one round dome from the resource pack: grows out to the radius, then shrinks away
   private void packDome(Location center, double radius) {
      if (center.getWorld() == null) {
         return;
      }

      // the model is half a block in radius at scale 1
      float size = (float)(radius * 2.0);
      org.bukkit.entity.ItemDisplay dome = center.getWorld().spawn(this.level(center.clone()), org.bukkit.entity.ItemDisplay.class, display -> {
         display.setItemStack(modelItem(Material.FIRE_CHARGE, "avd:item/divine_dome"));
         display.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
         display.setViewRange(4.0F);
         display.setPersistent(false);
         display.addScoreboardTag("avd");
      });
      this.scaleDome(dome, 0.01F, 0);
      Bukkit.getScheduler().runTaskLater(this, () -> this.scaleDome(dome, size, 8), 2L);
      Bukkit.getScheduler().runTaskLater(this, () -> this.scaleDome(dome, 0.01F, 6), 30L);
      Bukkit.getScheduler().runTaskLater(this, dome::remove, 37L);
   }

   private void scaleDome(org.bukkit.entity.ItemDisplay dome, float size, int ticks) {
      if (dome.isValid()) {
         dome.setInterpolationDelay(0);
         dome.setInterpolationDuration(ticks);
         dome.setTransformation(
            new org.bukkit.util.Transformation(
               new org.joml.Vector3f(), new org.joml.Quaternionf(), new org.joml.Vector3f(size, size, size), new org.joml.Quaternionf()
            )
         );
      }
   }

   private void glideBlock(org.bukkit.entity.BlockDisplay cube, float side, float size, int ticks) {
      if (cube.isValid()) {
         cube.setInterpolationDelay(0);
         cube.setInterpolationDuration(ticks);
         cube.setTransformation(
            new org.bukkit.util.Transformation(
               new org.joml.Vector3f(-side * size / 2.0F, 1.0F - size / 2.0F, -size / 2.0F),
               new org.joml.Quaternionf(),
               new org.joml.Vector3f(side * size, size, size),
               new org.joml.Quaternionf()
            )
         );
      }
   }

   // dense dome of dust that grows from the caster out to the radius.
   // each point sends 3 particles in one packet
   private void expandParticles(Location center, double radius, Color color, final int points) {
      final Location base = center.clone();
      final DustOptions dustOptions = new DustOptions(color, 2.5F);
      (new BukkitRunnable() {
         int step = 1;

         public void run() {
            World world = base.getWorld();
            if (this.step > 5 || world == null) {
               this.cancel();
               return;
            }

            double reach = radius * this.step / 5.0;

            for (int i = 0; i < points; i++) {
               double height = (i + 0.5) / points;
               double flat = Math.sqrt(1.0 - height * height);
               double angle = i * 2.39996;
               Location point = base.clone().add(reach * flat * Math.cos(angle), reach * height, reach * flat * Math.sin(angle));
               world.spawnParticle(Particle.DUST, point, 3, 0.2, 0.2, 0.2, 0.0, dustOptions, false);
            }

            this.step++;
         }
      }).runTaskTimer(this, 0L, 2L);
   }

   static void fireImpact(Location var0) {
      if (var0.getWorld() != null) {
         var0.getWorld().spawnParticle(Particle.FLAME, var0, 25, 1.0, 0.6, 1.0, 0.06, null, false);
         var0.getWorld().spawnParticle(Particle.LAVA, var0, 12, 1.0, 0.5, 1.0, 0.0, null, false);
         ring(var0.clone().add(0.0, 0.2, 0.0), 1.5, 30, 255, 120, 20, 1.6F);
         ring(var0.clone().add(0.0, 0.2, 0.0), 2.6, 44, 200, 40, 0, 1.4F);
      }
   }

   static void soulImpact(Location var0) {
      if (var0.getWorld() != null) {
         var0.getWorld().spawnParticle(Particle.SOUL, var0, 20, 0.8, 0.6, 0.8, 0.03, null, false);
         var0.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, var0, 25, 0.6, 0.5, 0.6, 0.04, null, false);
         ring(var0.clone().add(0.0, 0.2, 0.0), 1.4, 28, 150, 40, 220, 1.5F);
      }
   }

   private void trail(final Entity var1, final Particle var2, final int var3, final int var4, final int var5) {
      (new BukkitRunnable() {
            int n = 0;

            public void run() {
               if (this.n++ <= 50 && var1.isValid()) {
                  Location var1x = var1.getLocation();
                  if (var1x.getWorld() != null) {
                     var1x.getWorld().spawnParticle(var2, var1x, 2, 0.05, 0.05, 0.05, 0.0, null, false);
                     AngelsVsDemons.dust(var1x, var3, var4, var5, 1.6F);
                  }
               } else {
                  this.cancel();
               }
            }
         })
         .runTaskTimer(this, 0L, 2L);
   }

   private void burstRings(final Location var1, final int var2, final int var3, final int var4) {
      (new BukkitRunnable() {
            int k = 1;

            public void run() {
               if (this.k > 8) {
                  this.cancel();
               } else {
                  AngelsVsDemons.ring(var1.clone().add(0.0, 0.2, 0.0), this.k * 0.7, 18 + this.k * 4, var2, var3, var4, 1.4F);
                  this.k++;
               }
            }
         })
         .runTaskTimer(this, 0L, 1L);
   }

   private void furyAura(final Player var1) {
      final int var2 = Math.max(1, this.i("fury_duration")) * 20;
      (new BukkitRunnable() {
            int n = 0;

            public void run() {
               if (this.n < var2 && var1.isOnline() && !var1.isDead()) {
                  Location var1x = var1.getLocation();

                  for (int var2x = 0; var2x < 2; var2x++) {
                     for (int var3 = 0; var3 < 4; var3++) {
                        double var4 = (this.n * 0.09 + var3 * 0.55) % 2.2;
                        double var6 = var4 * 3.2 + var2x * Math.PI + this.n * 0.05;
                        AngelsVsDemons.dust(var1x.clone().add(Math.cos(var6) * 0.85, var4, Math.sin(var6) * 0.85), 255, 215, 90, 1.1F);
                     }
                  }

                  if (var1x.getWorld() != null) {
                     // dense white dust and sparkles all around the angel
                     var1x.getWorld().spawnParticle(Particle.DUST, var1x.clone().add(0.0, 1.0, 0.0), 14, 0.55, 0.9, 0.55, 0.0, new DustOptions(Color.WHITE, 1.4F), false);
                     var1x.getWorld().spawnParticle(Particle.END_ROD, var1x.clone().add(0.0, 1.0, 0.0), 3, 0.6, 0.9, 0.6, 0.01, null, false);
                  }

                  this.n += 4;
               } else {
                  this.cancel();
               }
            }
         })
         .runTaskTimer(this, 0L, 4L);
   }

   // soul particles that fly straight from all around into the chest
   private void soulSpiral(final Player var1) {
      (new BukkitRunnable() {
            int n = 0;

            public void run() {
               if (this.n < 20 && var1.isOnline()) {
                  Location chest = var1.getLocation().add(0.0, 1.0, 0.0);
                  double left = 1.0 - this.n / 20.0;

                  for (int i = 0; i < 8; i++) {
                     double angle = i * Math.PI / 4.0;
                     Location at = chest.clone().add(Math.cos(angle) * 1.8 * left, (i % 3 - 1) * 0.8 * left, Math.sin(angle) * 1.8 * left);
                     AngelsVsDemons.dust(at, 150, 40, 220, 1.1F);
                     if (at.getWorld() != null && this.n % 4 == 0) {
                        at.getWorld().spawnParticle(Particle.SOUL, at, 1, 0.0, 0.0, 0.0, 0.0, null, false);
                     }
                  }

                  this.n++;
               } else {
                  this.cancel();
               }
            }
         })
         .runTaskTimer(this, 0L, 1L);
   }

   private void divineLight(final Player var1) {
      int var2 = this.cd(var1, "divine");
      if (var2 > 0) {
         this.notify(var1, "&f☀ Divine Light &7on cooldown &c" + var2 + "s");
      } else {
         this.setCd(var1, "divine", this.i("divine_cooldown"));
         this.cosmetics.spread(var1, 30);
         final Location var3 = var1.getLocation().add(0.0, 0.2, 0.0);
         this.sfx(var3, "block.beacon.activate", 2.0F, 1.6F);
         this.sfx(var3, "entity.firework_rocket.twinkle", 2.0F, 0.8F);
         double var4 = this.d("divine_radius");

         for (Entity near : var1.getWorld().getNearbyEntities(var1.getLocation(), var4, var4, var4)) {
            if (near instanceof LivingEntity var7 && !(near instanceof org.bukkit.entity.ArmorStand) && var7 != var1
               && !(var7.getLocation().distance(var1.getLocation()) > var4) && this.canHurt(var1, var7)) {
               var7.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, this.i("divine_blind") * 20, 0));
               var7.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, this.i("divine_slow") * 20, 1));
               this.sfx(var7.getLocation(), "entity.lightning_bolt.thunder", 1.0F, 1.6F);
               org.bukkit.entity.Entity marker = this.prop("avd:divine_light", () -> var7.getLocation().add(0.0, var7.getHeight() - 0.2, 0.0), 1.0F,
                  this.i("divine_blind") * 20, () -> var7.isValid() && !var7.isDead());
               if (var7 instanceof Player blinded) {
                  // keep the model out of the blinded player's own view
                  if (marker != null) {
                     blinded.hideEntity(this, marker);
                  }
                  this.notify(blinded, "&f☀ &lBlinded by divine light");
               }
            }
         }

         if (this.cfg.getBoolean("divine_burst", true)) {
            if (this.b("use_pack")) {
               this.packDome(var3, var4);
            } else {
               this.expandBlock(var3, var4, Material.WHITE_STAINED_GLASS, 20L, null);
            }
         }
      }
   }

   private void angelFury(Player var1) {
      int var2 = this.cd(var1, "fury");
      if (var2 > 0) {
         this.notify(var1, "&e⚡ Angel Fury &7on cooldown &c" + var2 + "s");
      } else {
         this.setCd(var1, "fury", this.i("fury_cooldown"));
         this.setCd(var1, "furyon", this.i("fury_duration"));
         this.cosmetics.spread(var1, 60);
         // shown once where Fury was activated: it stays on that spot and dissipates after 2 seconds
         final Location furySpot = var1.getLocation().add(0.0, 1.0, 0.0);
         this.prop("avd:angel_fury", () -> furySpot.clone(), 1.0F, 40, () -> true);
         if (this.b("use_pack")) {
            Bukkit.getScheduler().runTaskLater(this,
               () -> furySpot.getWorld().spawnParticle(Particle.END_ROD, furySpot, 30, 0.8, 0.6, 0.8, 0.05, null, true), 38L);
         }
         if (this.cfg.getBoolean("fury_pillar", true)) {
            this.lightPillar(var1);
         }

         if (this.cfg.getBoolean("fury_glow", true)) {
            // the glowing outline shows even for players who have particles turned off
            var1.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, this.i("fury_duration") * 20, 0, false, false, false));
         }

         this.furyAura(var1);
         this.burstRings(var1.getLocation(), 255, 215, 90);

         this.furyHits.put(var1.getUniqueId(), 0);
         this.sfx(var1.getLocation(), "entity.lightning_bolt.thunder", 1.0F, 1.5F);
         this.sfx(var1.getLocation(), "block.amethyst_block.resonate", 2.0F, 1.0F);
         var1.sendTitle(c("&e&lANGEL FURY"), c("&f" + Math.round(this.d("fury_reduction") * 100.0) + "% less damage"), 10, 50, 10);
      }
   }

   // shows one ability model: follows "where" for "ticks", or until "alive" turns false
   // which animation frame a model shows at a given age (the "_anim" items in the resource pack)
   private static int frame(String model, int age, int ticks) {
      return switch (model) {
         case "avd:divine_light", "avd:skull_volley" -> age % 20;
         // wisps fly in once and vanish into the player
         case "avd:soul_consume" -> Math.min(age, 19);
         // orbits, then frames 12-23 break the blades apart and fade them out
         case "avd:angel_fury" -> age > ticks - 12 ? 12 + age - (ticks - 12) - 1 : age % 12;
         case "avd:hellfire" -> Math.min(age, 10);
         // frames 0-10 climb the legs, 11-18 burst apart at the end
         case "avd:statue" -> age > ticks - 8 ? Math.min(18, 10 + age - (ticks - 8)) : Math.min(age, 10);
         default -> 0;
      };
   }

   private static ItemStack frameItem(String model, int frame) {
      ItemStack item = modelItem(Material.FIRE_CHARGE, model + "_anim");
      ItemMeta meta = item.getItemMeta();
      org.bukkit.inventory.meta.components.CustomModelDataComponent data = meta.getCustomModelDataComponent();
      data.setFloats(List.of((float)frame));
      meta.setCustomModelDataComponent(data);
      item.setItemMeta(meta);
      return item;
   }

   private org.bukkit.entity.ItemDisplay prop(String model, java.util.function.Supplier<Location> where, float scale, int ticks, java.util.function.BooleanSupplier alive) {
      if (!this.b("use_pack")) {
         return null;
      }

      Location start = this.level(where.get());
      if (start.getWorld() == null) {
         return null;
      }

      org.bukkit.entity.ItemDisplay display = start.getWorld().spawn(start, org.bukkit.entity.ItemDisplay.class, d -> {
         d.setItemStack(frameItem(model, 0));
         d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
         d.setTransformation(
            new org.bukkit.util.Transformation(
               new org.joml.Vector3f(), new org.joml.Quaternionf(), new org.joml.Vector3f(scale, scale, scale), new org.joml.Quaternionf()
            )
         );
         d.setTeleportDuration(2);
         d.setViewRange(2.0F);
         d.setPersistent(false);
         d.addScoreboardTag("avd");
      });
      (new BukkitRunnable() {
         int age = 0;

         public void run() {
            if (this.age++ >= ticks || !display.isValid() || !alive.getAsBoolean()) {
               display.remove();
               this.cancel();
               return;
            }

            display.setItemStack(AngelsVsDemons.frameItem(model, AngelsVsDemons.frame(model, this.age, ticks)));
            display.teleport(AngelsVsDemons.this.level(where.get()));
         }
      }).runTaskTimer(this, 1L, 1L);
      return display;
   }

   // the animated wrap from the Hell Chains datapack, played on the stunned target
   private void chainGrab(LivingEntity target, int ticks) {
      if (!this.b("use_pack")) {
         return;
      }

      ItemStack item = modelItem(Material.STICK, "hellchains:grab");
      // the model stays on the anchor, so it never follows the target around
      Location start = this.level(this.chained.get(target.getUniqueId()).clone());
      org.bukkit.entity.ItemDisplay chains = start.getWorld().spawn(start, org.bukkit.entity.ItemDisplay.class, d -> {
         d.setItemStack(item);
         d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
         d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
         d.setTeleportDuration(2);
         d.setPersistent(false);
         d.addScoreboardTag("avd");
      });
      (new BukkitRunnable() {
         int age = 0;

         public void run() {
            if (this.age++ >= ticks || !chains.isValid() || !target.isValid() || target.isDead()) {
               chains.remove();
               this.cancel();
               return;
            }

            // twice the datapack's speed, so the wrap finishes within a short stun
            if (this.age <= 20) {
               ItemMeta meta = item.getItemMeta();
               org.bukkit.inventory.meta.components.CustomModelDataComponent data = meta.getCustomModelDataComponent();
               data.setFloats(List.of((float)(this.age * 2)));
               meta.setCustomModelDataComponent(data);
               item.setItemMeta(meta);
               chains.setItemStack(item);
            }
         }
      }).runTaskTimer(this, 1L, 1L);
   }

   // player id -> {when movement locks, when the stun ends}
   private final Map<UUID, long[]> stuns = new HashMap<>();

   // chained entities and the spot each one is held on
   private final Map<UUID, Location> chained = new HashMap<>();

   // drops the target to the floor, then keeps it on that exact spot until the chains let go
   private void pin(final LivingEntity target, final int ticks) {
      target.leaveVehicle();
      Location spot = target.getLocation();
      org.bukkit.util.RayTraceResult floor = target.getWorld().rayTraceBlocks(
         spot.clone().add(0.0, 0.1, 0.0), new Vector(0, -1, 0), 64.0, org.bukkit.FluidCollisionMode.ALWAYS, true);
      if (floor != null) {
         spot.setY(floor.getHitPosition().getY());
      }

      final Location anchor = spot;
      final UUID id = target.getUniqueId();
      this.chained.put(id, anchor);
      (new BukkitRunnable() {
         int age = 0;

         public void run() {
            // a newer chain replaces the anchor, and that chain's task takes over
            if (AngelsVsDemons.this.chained.get(id) != anchor) {
               this.cancel();
               return;
            }

            if (this.age++ >= ticks || !target.isValid() || target.isDead() || !target.getWorld().equals(anchor.getWorld())) {
               AngelsVsDemons.this.chained.remove(id);
               this.cancel();
               return;
            }

            Location now = target.getLocation();
            if (now.distanceSquared(anchor) > 0.0004) {
               Location back = anchor.clone();
               back.setYaw(now.getYaw());
               back.setPitch(now.getPitch());
               target.teleport(back);
            }

            target.setVelocity(new Vector());
            target.setFallDistance(0.0F);
         }
      }).runTaskTimer(this, 0L, 1L);
   }

   // other hits must not move a chained target
   @EventHandler
   public void onChainedKnockback(org.bukkit.event.entity.EntityKnockbackEvent event) {
      if (this.chained.containsKey(event.getEntity().getUniqueId()) || this.split.isBody(event.getEntity())) {
         event.setCancelled(true);
      }
   }

   private boolean isStunned(Player player) {
      long[] stun = this.stuns.get(player.getUniqueId());
      return stun != null && System.currentTimeMillis() < stun[1];
   }

   private void stun(LivingEntity target, int seconds) {
      target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, seconds * 20, 9));
      this.pin(target, seconds * 20);
      this.chainGrab(target, seconds * 20);
      if (target instanceof Player player) {
         // movement locks straight away
         long now = System.currentTimeMillis();
         this.stuns.put(player.getUniqueId(), new long[]{now, now + seconds * 1000L});
         player.sendTitle(c("&c&lSTUNNED"), "", 0, seconds * 20, 5);
      }
   }

   @EventHandler
   public void onStunMove(org.bukkit.event.player.PlayerMoveEvent event) {
      long[] stun = this.stuns.get(event.getPlayer().getUniqueId());
      long now = System.currentTimeMillis();
      if (stun == null || now < stun[0] || now >= stun[1]) {
         return;
      }

      // can still look around and fall, but not walk or jump
      Location from = event.getFrom();
      Location to = event.getTo();
      if (to.getX() != from.getX() || to.getZ() != from.getZ() || to.getY() > from.getY()) {
         Location held = from.clone();
         held.setY(Math.min(from.getY(), to.getY()));
         held.setYaw(to.getYaw());
         held.setPitch(to.getPitch());
         event.setTo(held);
      }
   }

   // no pearls, bows or other items while stunned
   @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
   public void onStunUse(PlayerInteractEvent event) {
      if (this.isStunned(event.getPlayer())) {
         event.setCancelled(true);
      }
   }

   // chains the first enemy in the line of sight in place
   private void hellChains(Player caster) {
      int left = this.cd(caster, "chains");
      if (left > 0) {
         this.notify(caster, "&c\u26d3 Hell Chains &7on cooldown &c" + left + "s");
         return;
      }

      this.setCd(caster, "chains", this.cfg.getInt("chains_cooldown", 30));
      this.cosmetics.spread(caster, 18);
      double range = this.cfg.getDouble("chains_range", 12.0);
      Location eye = caster.getEyeLocation();
      Vector look = eye.getDirection();
      // stops at walls, and never grabs statues, spectators or protected players
      org.bukkit.util.RayTraceResult hit = caster.getWorld().rayTrace(
         eye, look, range, org.bukkit.FluidCollisionMode.NEVER, true, 0.5,
         e -> e instanceof LivingEntity && !e.equals(caster) && !(e instanceof org.bukkit.entity.ArmorStand)
            && !(e instanceof Player p && (p.getGameMode() == GameMode.SPECTATOR || !this.pvp))
            && !this.isStatue(e) && this.canHurt(caster, e)
      );
      LivingEntity target = hit != null && hit.getHitEntity() instanceof LivingEntity living ? living : null;
      double length = hit != null ? hit.getHitPosition().distance(eye.toVector()) : range;
      for (double d = 1.0; d < length; d += 0.3) {
         Location link = eye.clone().add(look.clone().multiply(d)).add(0.0, -0.3, 0.0);
         dust(link, 170, 20, 0, 1.2F);
         if ((int)(d / 0.3) % 3 == 0) {
            caster.getWorld().spawnParticle(Particle.FLAME, link, 1, 0.0, 0.0, 0.0, 0.0, null, false);
         }
      }

      this.sfx(caster.getLocation(), "block.chain.place", 2.0F, 0.6F);
      if (target == null) {
         return;
      }

      // chains hold the target where it is: undo the knockback that damage applies, and don't pull
      Vector before = target.getVelocity();
      target.damage(this.cfg.getDouble("chains_damage", 4.0), caster);
      target.setVelocity(before);

      this.stun(target, this.cfg.getInt("chains_stun", 2));
      this.sfx(target.getLocation(), "block.chain.break", 2.0F, 0.7F);
   }

   private void hellfire(final Player var1) {
      int var2 = this.cd(var1, "hellfire");
      if (var2 > 0) {
         this.notify(var1, "&4\ud83d\udd25 Hellfire &7on cooldown &c" + var2 + "s");
      } else {
         this.setCd(var1, "hellfire", this.i("hellfire_cooldown"));
         this.cosmetics.spread(var1, (this.i("hellfire_charge") + this.i("hellfire_duration")) * 20 + 10);
         final Location var3 = var1.getLocation();
         final double var4 = this.d("hellfire_radius");
         this.sfx(var3, "block.portal.trigger", 1.0F, 0.6F);
         final int var6 = this.i("hellfire_charge") * 10;
         final int var7 = this.i("hellfire_duration") * 4;
         (new BukkitRunnable() {
               int k = 1;
               int pulse = 0;
               int wait = 0;

               public void run() {
                  if (this.k <= var6) {
                     AngelsVsDemons.ring(var3, var4 * (1.0 - (double)this.k / var6) + 0.5, 30, 200, 30, 0, 1.4F);
                     this.k++;
                     if (this.k > var6) {
                        AngelsVsDemons.this.sfx(var3, "entity.generic.explode", 2.0F, 0.5F);
                        AngelsVsDemons.this.sfx(var3, "entity.blaze.shoot", 2.0F, 0.5F);
                        // outer rune circle is 22 model pixels from the centre, so this puts it on the damage radius
                        float size = (float)(var4 * 16.0 / 22.0 * AngelsVsDemons.this.cfg.getDouble("hellfire_model_fit", 1.0));
                        // the model's floor is half a block below its centre (per scale), so lift by that to sit at the feet
                        AngelsVsDemons.this.prop("avd:hellfire", () -> var3.clone().add(0.0, 0.5 * size + 0.02, 0.0), size,
                           AngelsVsDemons.this.i("hellfire_duration") * 20 + 10, () -> true);
                        if (AngelsVsDemons.this.cfg.getInt("hellfire_plates", 1) > 0) {
                           AngelsVsDemons.this.expandBlock(
                              var3, var4, Material.ORANGE_STAINED_GLASS, AngelsVsDemons.this.i("hellfire_duration") * 20 + 10, null
                           );
                        }
                        if (AngelsVsDemons.this.cfg.getBoolean("hellfire_caster_overlay", false) && AngelsVsDemons.this.b("use_pack") && var1.isOnline()) {
                           var1.sendTitle("§f" + AngelsVsDemons.this.s("glyph_fire"), "", 0, AngelsVsDemons.this.i("hellfire_duration") * 20, 10);
                        }
                     }
                  } else if (this.wait-- <= 0) {
                     this.wait = 1;
                     if (this.pulse++ < var7 && var3.getWorld() != null) {
                        if (this.pulse % 2 == 1) {
                           AngelsVsDemons.ringOfFire(var3, var4, AngelsVsDemons.this.cfg.getInt("hellfire_particles", 80));
                           AngelsVsDemons.floorFire(var3, var4, AngelsVsDemons.this.cfg.getInt("hellfire_floor_particles", 40));
                           var3.getWorld().spawnParticle(Particle.LAVA, var3.clone().add(0.0, 1.0, 0.0), 8, var4 * 0.4, 1.0, var4 * 0.4, 0.0, null, false);
                        }

                        for (Entity var2x : var3.getWorld().getNearbyEntities(var3, var4, var4, var4)) {
                           if (var2x instanceof LivingEntity var3x
                              && var2x != var1
                              && !(var2x.getLocation().distance(var3) > var4)
                              && AngelsVsDemons.this.canHurt(var1, var2x)) {
                              var3x.setFireTicks(60);
                              AngelsVsDemons.this.trueDamage(var3x, AngelsVsDemons.this.d("hellfire_damage"), var1);
                              if (var2x instanceof Player var4x) {
                                 AngelsVsDemons.this.overlay(var4x, AngelsVsDemons.this.s("glyph_fog"), "§x§F§F§3§3§0§0");
                              }
                           }
                        }
                     } else {
                        this.cancel();
                     }
                  }
               }
            })
            .runTaskTimer(this, 0L, 2L);
      }
   }

   private void bladePrimary(final Player var1) {
      if (!this.isStatue(var1) && !this.isStunned(var1)) {
         if (this.isAngel(var1)) {
            int var2 = this.cd(var1, "statue");
            if (var2 > 0) {
               this.notify(var1, "&f\ud83d\uddff Statue &7on cooldown &c" + var2 + "s");
               return;
            }

            this.setCd(var1, "statue", this.i("blade_cooldown"));
            this.setCd(var1, "statueon", 15);
            this.sfx(var1.getLocation(), "block.amethyst_block.resonate", 2.0F, 0.6F);
            this.notify(var1, "&f\ud83d\uddff Your next hit turns the enemy into a statue");
         } else {
            int var3 = this.cd(var1, "skulls");
            if (var3 > 0) {
               this.notify(var1, "&5☠ Skulls &7on cooldown &c" + var3 + "s");
               return;
            }

            this.setCd(var1, "skulls", this.i("skull_cooldown"));
            this.cosmetics.spread(var1, 20);
            this.prop("avd:skull_volley", () -> var1.getLocation().add(0.0, 2.4, 0.0), 1.0F, 30, () -> var1.isOnline() && !var1.isDead());
            (new BukkitRunnable() {
               int n = 0;

               public void run() {
                  if (this.n++ < AngelsVsDemons.this.i("skull_count") && var1.isOnline()) {
                     Vector var2 = var1.getLocation().getDirection().multiply(AngelsVsDemons.this.d("skull_speed"));
                     Projectile var1x;
                     if (AngelsVsDemons.this.b("use_pack")) {
                        Snowball var3x = (Snowball)var1.launchProjectile(Snowball.class);
                        var3x.setGravity(false);
                        var3x.setItem(AngelsVsDemons.modelItem(Material.SNOWBALL, "avd:item/skull"));
                        var1x = var3x;
                     } else {
                        var1x = var1.launchProjectile(WitherSkull.class);
                     }

                     var1x.setVelocity(var2);
                     AngelsVsDemons.this.skulls.put(var1x.getUniqueId(), var1.getUniqueId());
                     AngelsVsDemons.this.trail(var1x, Particle.SOUL_FIRE_FLAME, 150, 40, 220);
                     AngelsVsDemons.this.sfx(var1.getLocation(), "entity.wither.shoot", 1.5F, 1.2F);
                  } else {
                     this.cancel();
                  }
               }
            }).runTaskTimer(this, 0L, 4L);
         }
      }
   }

   private void bladeSecondary(Player var1) {
      if (!this.isStatue(var1) && !this.isStunned(var1) && !this.isAngel(var1)) {
         int var2 = this.soulCount(var1.getUniqueId());
         if (var2 <= 0) {
            this.notify(var1, "&5☠ You have no souls");
         } else {
            double var3 = var2 * 0.5;

            double var5;
            try {
               var5 = var1.getMaxHealth();
            } catch (Throwable var8) {
               var5 = 20 + (var1.hasPotionEffect(PotionEffectType.HEALTH_BOOST) ? 4 * this.i("healthboost") : 0);
            }

            var1.setHealth(Math.min(var5, var1.getHealth() + var3));
            this.clearSouls(var1.getUniqueId());
            this.prop("avd:soul_consume", () -> var1.getLocation().add(0.0, 1.0, 0.0), 1.5F, 20, () -> var1.isOnline() && !var1.isDead());
            this.sfx(var1.getLocation(), "entity.wither.ambient", 1.5F, 1.5F);
            var1.getWorld().spawnParticle(Particle.HEART, var1.getLocation().add(0.0, 1.0, 0.0), 12, 0.5, 0.5, 0.5, 0.0, null, true);
            this.soulSpiral(var1);
            this.notify(var1, "&5☠ Souls consumed &7(+" + var3 + " hearts)");
         }
      }
   }

   // mobs currently turned to stone (split bodies are tracked by SoulSplit)
   private final java.util.Set<UUID> statueMobs = new java.util.HashSet<>();

   // a stone entity takes hits like an armor stand: a wooden knock, no flinch, no knockback
   @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
   public void onStatueHit(EntityDamageByEntityEvent event) {
      if (!(event.getEntity() instanceof LivingEntity stone) || stone instanceof Player
         || !(this.split.isBody(stone) || this.statueMobs.contains(stone.getUniqueId()))) {
         return;
      }

      double health = stone.getHealth() - event.getFinalDamage();
      if (health <= 0.0) {
         return;   // the killing blow goes through, so death and kill credit work as normal
      }

      event.setCancelled(true);
      // same half second of hit immunity vanilla gives, or spam clicking would shred it
      if (stone.getNoDamageTicks() <= 10) {
         stone.setHealth(health);
         stone.setNoDamageTicks(20);
         this.sfx(stone.getLocation(), "entity.armor_stand.hit", 1.0F, 1.0F);
      }
   }

   private void statue(LivingEntity var1) {
      if (!(var1 instanceof Player)) {
         int stoneTicks = this.i("blade_statue_time") * 20;
         this.statueMobs.add(var1.getUniqueId());
         Bukkit.getScheduler().runTaskLater(this, () -> this.statueMobs.remove(var1.getUniqueId()), stoneTicks);
         this.pin(var1, stoneTicks);
      }

      final int var2 = this.i("blade_statue_time");
      final Location feet = var1.getLocation();
      // the model has to last exactly as long as the statue, or it never reaches its burst frames
      boolean splits = var1 instanceof Player hit && this.cfg.getBoolean("soul_split", true) && hit.getGameMode() != GameMode.SPECTATOR
         && !this.split.active(hit);
      final int modelTicks = (splits ? this.cfg.getInt("soul_split_seconds", 15) : var2) * 20;
      Bukkit.getScheduler().runTask(this, () -> this.prop("avd:statue", () -> feet.clone().add(0.0, 0.77, 0.0), 1.5F,
         modelTicks,
         () -> var1 instanceof Player p ? this.isStatue(p) : var1.isValid() && var1.hasPotionEffect(PotionEffectType.SLOWNESS)));
      // soul splitter: the hit player becomes a spectator soul, their body stays as a zombie with their gear
      if (var1 instanceof Player sp && this.cfg.getBoolean("soul_split", true) && sp.getGameMode() != GameMode.SPECTATOR && !this.split.active(sp)) {
         this.sfx(var1.getLocation(), "block.stone.break", 2.0F, 0.6F);
         this.split.start(sp, this.cfg.getInt("soul_split_seconds", 15));
         return;
      }

      var1.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, var2 * 20, 9));
      var1.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, var2 * 20, 9));
      if (var1 instanceof Player var3) {
         this.setCd(var3, "frozen", var2);
         var3.sendTitle(c("&7&lSTATUE"), c("&fYou are frozen"), 10, 50, 10);
      }

      this.sfx(var1.getLocation(), "block.stone.break", 2.0F, 0.6F);
      final Location var6 = var1.getLocation();
      ItemDisplay var4t = null;
      if (this.b("use_pack")) {
         var1.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, var2 * 20, 0));
         Location var5 = var6.clone().add(0.0, -0.5, 0.0);
         var5.setPitch(0.0F);
         var4t = (ItemDisplay)var5.getWorld().spawn(var5, ItemDisplay.class, var0 -> {
            var0.setItemStack(modelItem(Material.STONE, "avd:item/statue"));
            var0.setItemDisplayTransform(ItemDisplayTransform.HEAD);
            var0.setPersistent(false);
            var0.addScoreboardTag("avd");
         });
      }

      final ItemDisplay var4 = var4t;
      (new BukkitRunnable() {
            int n = 0;

            public void run() {
               if (this.n++ >= var2 * 5) {
                  if (var4 != null) {
                     var4.remove();
                  }

                  AngelsVsDemons.this.sfx(var6, "block.stone.break", 2.0F, 1.2F);
                  if (var6.getWorld() != null) {
                  }

                  this.cancel();
               }
            }
         })
         .runTaskTimer(this, 0L, 4L);
   }

   // white smite bolt (no extra damage), a fog block around the target and, with the pack, fog on their screen
   private void blindEffect(final LivingEntity target, final int ticks) {
      if (this.cfg.getBoolean("divine_smite", true)) {
         final Location strike = target.getLocation();
         this.smiteBolt(strike);
         Bukkit.getScheduler().runTaskLater(this, () -> this.smiteBolt(strike), 3L);
         this.sfx(strike, "entity.lightning_bolt.thunder", 1.0F, 1.6F);
      }

      if (target instanceof Player player && this.b("use_pack")) {
         // the pack's animated fog takes the colour of the text, here a pale grey
         player.sendTitle("§x§D§8§E§0§E§8" + this.s("glyph_fog"), "", 0, ticks, 10);
      }

      // dense fog made of lots of tiny light gray concrete block displays. it works with particles off
      final int count = Math.max(0, this.cfg.getInt("blind_fog_blocks", 60));
      final org.bukkit.entity.BlockDisplay[] puffs = new org.bukkit.entity.BlockDisplay[count];
      final double[][] offsets = new double[count][3];
      final java.util.Random random = new java.util.Random();
      final float height = (float)target.getHeight();
      final double reach = Math.max(0.6, target.getWidth() * 1.1);

      for (int i = 0; i < count; i++) {
         double angle = random.nextDouble() * Math.PI * 2.0;
         double distance = Math.sqrt(random.nextDouble()) * reach;
         offsets[i] = new double[]{Math.cos(angle) * distance, random.nextDouble() * (height + 0.4) - 0.1, Math.sin(angle) * distance};
         float size = 0.12F + random.nextFloat() * 0.16F;
         puffs[i] = this.spawnGlow(
            this.level(target.getLocation().add(offsets[i][0], offsets[i][1], offsets[i][2])),
            Material.LIGHT_GRAY_CONCRETE,
            new org.joml.Vector3f(-size / 2.0F, -size / 2.0F, -size / 2.0F),
            new org.joml.Quaternionf().rotateXYZ(random.nextFloat() * 3.0F, random.nextFloat() * 3.0F, random.nextFloat() * 3.0F),
            new org.joml.Vector3f(size, size, size)
         );
         puffs[i].setTeleportDuration(3);
      }

      (new BukkitRunnable() {
         int age = 0;

         public void run() {
            if (this.age++ >= ticks || target.isDead() || !target.isValid() || !target.hasPotionEffect(PotionEffectType.BLINDNESS)) {
               for (org.bukkit.entity.BlockDisplay puff : puffs) {
                  puff.remove();
               }

               this.cancel();
               return;
            }

            if (this.age % 4 == 1) {
               target.getWorld().spawnParticle(Particle.CLOUD, target.getLocation().add(0.0, 1.2, 0.0), 14, 0.7, 0.6, 0.7, 0.01, null, false);
            }

            // every few ticks the puffs drift to a new spot around the target
            if (this.age % 3 == 0) {
               for (int i = 0; i < puffs.length; i++) {
                  offsets[i][0] += (random.nextDouble() - 0.5) * 0.25;
                  offsets[i][1] += (random.nextDouble() - 0.4) * 0.2;
                  offsets[i][2] += (random.nextDouble() - 0.5) * 0.25;
                  offsets[i][0] = Math.max(-reach, Math.min(reach, offsets[i][0]));
                  offsets[i][2] = Math.max(-reach, Math.min(reach, offsets[i][2]));
                  offsets[i][1] = Math.max(-0.1, Math.min(height + 0.3, offsets[i][1]));
                  puffs[i].teleport(AngelsVsDemons.this.level(target.getLocation().add(offsets[i][0], offsets[i][1], offsets[i][2])));
               }
            }
         }
      }).runTaskTimer(this, 1L, 1L);
   }

   // thin jagged golden bolt from the sky down to the target, made of block displays (works with particles off)
   private void smiteBolt(Location ground) {
      World world = ground.getWorld();
      if (world == null) {
         return;
      }

      java.util.Random random = new java.util.Random();
      int steps = 20;
      double step = 1.3;
      double[][] points = new double[steps + 1][3];
      for (int i = 0; i <= steps; i++) {
         double wobble = (double)i / steps;
         points[i] = new double[]{(random.nextDouble() - 0.5) * 1.6 * wobble, i * step, (random.nextDouble() - 0.5) * 1.6 * wobble};
      }

      final java.util.List<org.bukkit.entity.BlockDisplay> parts = new java.util.ArrayList<>();
      float width = 0.07F;
      for (int i = 0; i < steps; i++) {
         org.joml.Vector3f from = new org.joml.Vector3f((float)points[i][0], (float)points[i][1], (float)points[i][2]);
         org.joml.Vector3f to = new org.joml.Vector3f((float)points[i + 1][0], (float)points[i + 1][1], (float)points[i + 1][2]);
         org.joml.Vector3f direction = new org.joml.Vector3f(to).sub(from);
         float length = direction.length();
         org.joml.Quaternionf rotation = new org.joml.Quaternionf().rotationTo(new org.joml.Vector3f(0.0F, 1.0F, 0.0F), direction.normalize());
         // centre the thin block on the line instead of on its corner
         org.joml.Vector3f shift = new org.joml.Vector3f(width / 2.0F, 0.0F, width / 2.0F);
         rotation.transform(shift);
         parts.add(
            this.spawnGlow(
               this.level(ground.clone().add(from.x, from.y, from.z)),
               Material.YELLOW_CONCRETE,
               shift.negate(),
               rotation,
               new org.joml.Vector3f(width, length + 0.04F, width)
            )
         );
      }

      for (int i = 0; i < 6; i++) {
         world.spawnParticle(Particle.ELECTRIC_SPARK, ground.clone().add(0.0, 0.2, 0.0), 6, 0.3, 0.1, 0.3, 0.2, null, false);
      }

      Bukkit.getScheduler().runTaskLater(this, () -> {
         for (org.bukkit.entity.BlockDisplay part : parts) {
            part.remove();
         }
      }, 5L);
   }

   // animated lightning strike drawn by the resource pack (two crossed quads, so it shows from every side)
   private void lightningStrike(Location ground) {
      World world = ground.getWorld();
      if (world == null) {
         return;
      }

      final float width = 3.5F;
      final float height = 28.0F;
      org.bukkit.entity.ItemDisplay bolt = world.spawn(ground, org.bukkit.entity.ItemDisplay.class, display -> {
         display.setItemStack(modelItem(Material.FIRE_CHARGE, "avd:item/lightning_strike"));
         display.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
         display.setTransformation(
            new org.bukkit.util.Transformation(
               new org.joml.Vector3f(0.0F, height / 2.0F, 0.0F),
               new org.joml.Quaternionf(),
               new org.joml.Vector3f(width, height, width),
               new org.joml.Quaternionf()
            )
         );
         display.setViewRange(2.0F);
         display.setPersistent(false);
         display.addScoreboardTag("avd");
      });
      Bukkit.getScheduler().runTaskLater(this, bolt::remove, 12L);
   }

   // same spot, without the look direction
   private Location level(Location location) {
      location.setYaw(0.0F);
      location.setPitch(0.0F);
      return location;
   }

   // red dust and low flames spread over the floor of the circle
   static void floorFire(Location center, double radius, int count) {
      World world = center.getWorld();
      if (world != null && count > 0) {
         java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
         DustOptions red = new DustOptions(Color.fromRGB(200, 20, 10), 1.6F);
         for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = Math.sqrt(random.nextDouble()) * radius;
            Location point = center.clone().add(dist * Math.cos(angle), 0.1, dist * Math.sin(angle));
            world.spawnParticle(Particle.DUST, point, 1, 0.1, 0.0, 0.1, 0.0, red, false);
            if (i % 3 == 0) {
               world.spawnParticle(Particle.FLAME, point, 1, 0.05, 0.0, 0.05, 0.01, null, false);
            }
         }
      }
   }

   static void ringOfFire(Location center, double radius, int points) {
      World world = center.getWorld();
      if (world != null) {
         for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            Location point = center.clone().add(radius * Math.cos(angle), 0.4, radius * Math.sin(angle));
            world.spawnParticle(Particle.FLAME, point, 4, 0.2, 0.45, 0.2, 0.01, null, false);
         }
      }
   }

   private void flashbang(LivingEntity var1) {
      var1.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
      var1.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));

      this.sfx(var1.getLocation(), "entity.firework_rocket.blast", 2.0F, 1.3F);
      ring(var1.getLocation().add(0.0, 1.0, 0.0), 1.0, 24, 255, 255, 230, 1.3F);
      ring(var1.getLocation().add(0.0, 1.0, 0.0), 1.8, 36, 255, 245, 190, 1.2F);
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
      Player var2 = var1.getPlayer();
      this.ensurePlayer(var2);
      this.refreshName(var2);
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      this.cosmetics.forget(var1.getPlayer());
      this.lastPos.remove(var2);
      this.spin.remove(var2);
   }

   @EventHandler
   public void onSwap(PlayerSwapHandItemsEvent var1) {
      Player var2 = var1.getPlayer();
      ItemStack var3 = var2.getInventory().getItemInMainHand();
      if (!this.isAngelBlade(var3) && !this.isDemonBlade(var3)) {
         if (this.controls.contains(var2.getUniqueId())) {
            var1.setCancelled(true);
            if (var2.isSneaking()) {
               this.ability2(var2);
            } else {
               this.ability1(var2);
            }
         }
      } else {
         var1.setCancelled(true);
         if (this.wrongBlade(var2, var3)) {
            this.notify(var2, "&c\u2716 &7This weapon rejects you");
            return;
         }

         if (var2.isSneaking()) {
            this.bladeSecondary(var2);
         } else {
            this.bladePrimary(var2);
         }
      }
   }

   @EventHandler
   public void onInteract(PlayerInteractEvent var1) {
      Action var2 = var1.getAction();
      if (var2 == Action.LEFT_CLICK_AIR || var2 == Action.LEFT_CLICK_BLOCK) {
         this.cosmetics.swing(var1.getPlayer());
      } else if (var2 == Action.RIGHT_CLICK_AIR || var2 == Action.RIGHT_CLICK_BLOCK) {
         if (var1.getHand() == EquipmentSlot.HAND && !this.isStunned(var1.getPlayer())) {
            Player var3 = var1.getPlayer();
            ItemStack var4 = var1.getItem();
            if (var4 != null) {
               if (var4.getType() == Material.AMETHYST_SHARD && nameOf(var4).contains("Rebirth")) {
                  if (this.cd(var3, "item") > 0) {
                     return;
                  }

                  this.setCd(var3, "item", 1);
                  if (!this.isAngel(var3)) {
                     boolean scene = this.b("use_pack") && this.cfg.getBoolean("transform_cinematic", true);
                     String blocked = scene ? this.cinematic.blocked(var3) : null;
                     if (blocked != null) {
                        this.notify(var3, blocked);
                        return;
                     }

                     var4.setAmount(var4.getAmount() - 1);
                     this.setRole(var3, "angel");
                     if (scene) {
                        this.cinematic.start(var3, true);
                     } else {
                        this.sfx(var3.getLocation(), "block.beacon.power_select", 2.0F, 1.5F);
                        var3.sendTitle(c("&f&lREBORN"), c("&7You are an &fAngel &7once again"), 10, 50, 10);
                        var3.getWorld().spawnParticle(Particle.END_ROD, var3.getLocation().add(0.0, 1.0, 0.0), 60, 0.6, 1.0, 0.6, 0.0, null, true);
                     }
                  } else {
                     var3.sendMessage(c("&cOnly demons can be reborn"));
                  }
               } else if (var4.getType() == Material.PRISMARINE_SHARD && nameOf(var4).contains("Corruption")) {
                  if (this.cd(var3, "item") > 0) {
                     return;
                  }

                  this.setCd(var3, "item", 1);
                  if (this.isAngel(var3)) {
                     boolean scene = this.b("use_pack") && this.cfg.getBoolean("transform_cinematic", true);
                     String blocked = scene ? this.cinematic.blocked(var3) : null;
                     if (blocked != null) {
                        this.notify(var3, blocked);
                        return;
                     }

                     var4.setAmount(var4.getAmount() - 1);
                     this.setRole(var3, "demon");
                     if (scene) {
                        this.cinematic.start(var3, false);
                     } else {
                        this.sfx(var3.getLocation(), "entity.wither.spawn", 0.6F, 1.4F);
                        var3.sendTitle(c("&4&lCORRUPTED"), c("&7You are now a &cDemon"), 10, 50, 10);
                        var3.getWorld().spawnParticle(Particle.FLAME, var3.getLocation().add(0.0, 1.0, 0.0), 60, 0.6, 1.0, 0.6, 0.02, null, true);
                     }
                  } else {
                     var3.sendMessage(c("&cOnly angels can be corrupted"));
                  }
               } else if (var4.getType() == Material.ECHO_SHARD && nameOf(var4).contains("Extra Level")) {
                  if (this.cd(var3, "item") > 0) {
                     return;
                  }

                  this.setCd(var3, "item", 1);
                  if (this.getLevel(var3) < this.i("max_level")) {
                     this.setLevel(var3, this.getLevel(var3) + 1);
                     var4.setAmount(var4.getAmount() - 1);
                     var3.sendMessage(c("&fYou are on &a" + this.getLevel(var3) + " &flevel(s)"));
                  } else {
                     var3.sendMessage(c("&cYou are &boverflowing &cwith power"));
                  }
               }
            }
         }
      }
   }

   // hitting or being hit by a player hides your own cosmetics for a few seconds
   @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
   public void onCombat(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
      Object attacker = event.getDamager();
      if (attacker instanceof org.bukkit.entity.Projectile projectile) {
         attacker = projectile.getShooter();
      }

      if (this.cosmetics != null && event.getEntity() instanceof Player victim && attacker instanceof Player hitter && !hitter.equals(victim)) {
         this.cosmetics.combat(victim);
         this.cosmetics.combat(hitter);
      }
   }

   @EventHandler
   public void onDamage(EntityDamageEvent var1) {
      if (var1.getEntity() instanceof Player var2) {
         if (var1.getCause() == DamageCause.FALL && this.isAngel(var2)) {
            var1.setCancelled(true);
            ring(var2.getLocation(), 1.3, 24, 217, 219, 186, 1.0F);
            return;
         }

         if (this.cd(var2, "furyon") > 0) {
            var1.setDamage(var1.getDamage() * (1.0 - this.d("fury_reduction")));
         }

         if (this.cd(var2, "frozen") > 0) {
            var1.setDamage(var1.getDamage() * this.cfg.getDouble("statue_damage_multiplier", 0.8));
         }
      }

      if (var1 instanceof EntityDamageByEntityEvent var9 && var9.getDamager() instanceof Player var10) {
         Entity var11 = var1.getEntity();
         if (this.cd(var10, "frozen") > 0 || this.isStunned(var10)) {
            var1.setCancelled(true);
         } else if (this.wrongBlade(var10, var10.getInventory().getItemInMainHand())) {
            var1.setCancelled(true);
            this.notify(var10, "&c\u2716 &7This weapon rejects you");
         } else {
            if (var11 instanceof Player) {
               if (!this.pvp) {
                  var1.setCancelled(true);
                  this.notify(var10, "&4PvP &fis &coff");
                  return;
               }

               if (!this.canHurt(var10, var11)) {
                  var1.setCancelled(true);
                  return;
               }
            }

            this.cosmetics.swing(var10);
            // hitting a statue never sets off hit abilities (normal damage still applies)
            if (this.isStatue(var11)) {
               return;
            }

            UUID var5 = var10.getUniqueId();
            ItemStack var6 = var10.getInventory().getItemInMainHand();
            if (this.cd(var10, "furyon") > 0) {
               int var7 = this.furyHits.getOrDefault(var5, 0) + 1;
               if (var7 >= this.i("fury_strike_every")) {
                  var7 = 0;
                  if (this.cfg.getBoolean("fury_strike_pillar", true)) {
                     this.lightPillar(var11);
                  }
                  var1.setDamage(var1.getDamage() + this.d("fury_strike_damage"));
               }

               this.furyHits.put(var5, var7);
            }

            if (this.isAngel(var10) && this.isAngelBlade(var6) && var11 instanceof LivingEntity var12) {
               int var8 = this.bladeHits.getOrDefault(var5, 0) + 1;
               if (var8 >= this.i("blade_flash_hits")) {
                  var8 = 0;
                  this.flashbang(var12);
               }

               this.bladeHits.put(var5, var8);
               if (this.cd(var10, "statueon") > 0) {
                  this.setCd(var10, "statueon", 0);
                  this.statue(var12);
               }
            }

            if (!this.isAngel(var10) && this.isDemonBlade(var6)) {
               this.addSoul(var5);
               int var13 = this.soulCount(var5);
               this.notify(var10, "&5☠ Souls &f" + var13 + "&7/" + this.i("max_souls"));
            }
         }
      }
   }

   @EventHandler
   public void onProjectileHit(ProjectileHitEvent var1) {
      Projectile var2 = var1.getEntity();
      UUID var3 = var2.getUniqueId();
      if (this.fireballs.containsKey(var3)) {
         this.fireballs.remove(var3);
         this.ownExplosions.add(var3);
         Location var11 = var2.getLocation();
         var2.remove();
         if (var11.getWorld() != null) {
            fireImpact(var11);
            var11.getWorld().createExplosion(var11, (float)this.d("fireball_power"));
         }

         Bukkit.getScheduler().runTaskLater(this, () -> this.ownExplosions.remove(var3), 100L);
      } else {
         if (this.skulls.containsKey(var3)) {
            Player var4 = Bukkit.getPlayer(this.skulls.remove(var3));
            this.ownExplosions.add(var3);
            Bukkit.getScheduler().runTaskLater(this, () -> this.ownExplosions.remove(var3), 100L);
            Location var5 = var2.getLocation();
            var2.remove();
            if (var5.getWorld() == null) {
               return;
            }

            this.sfx(var5, "entity.wither.break_block", 1.0F, 1.4F);
            soulImpact(var5);
            var5.getWorld().spawnParticle(Particle.DUST, var5, 12, 1.0, 1.0, 1.0, 0.0, new DustOptions(Color.fromRGB(40, 0, 60), 2.0F), false);
            double var6 = this.d("skull_radius");

            for (Entity var9 : var5.getWorld().getNearbyEntities(var5, var6, var6, var6)) {
               if (var9 instanceof LivingEntity var10
                  && !(var9.getLocation().distance(var5) > var6)
                  && (var4 == null || var9 != var4 && this.canHurt(var4, var9))) {
                  if (var9 instanceof Player) {
                     this.trueDamage(var10, this.d("skull_damage"), var4);
                  } else {
                     var10.damage(this.cfg.getDouble("skull_mob_damage", 6.0), var4);
                  }
               }
            }
         }
      }
   }

   @EventHandler
   public void onPrime(ExplosionPrimeEvent var1) {
      UUID var2 = var1.getEntity().getUniqueId();
      if (this.ownExplosions.contains(var2) || this.fireballs.containsKey(var2) || this.skulls.containsKey(var2)) {
         var1.setCancelled(true);
      }
   }

   @EventHandler
   public void onMobKill(org.bukkit.event.entity.EntityDeathEvent var1) {
      if (!(var1.getEntity() instanceof Player)) {
         Player var2 = var1.getEntity().getKiller();
         if (var2 != null && !this.isAngel(var2) && this.isDemonBlade(var2.getInventory().getItemInMainHand())) {
            int var3 = Math.max(0, this.cfg.getInt("soul_per_mob_kill", 1));
            if (var3 > 0) {
               for (int var4 = 0; var4 < var3; var4++) {
                  this.addSoul(var2.getUniqueId());
               }

               this.notify(var2, "&5☠ Souls &f" + this.soulCount(var2.getUniqueId()) + "&7/" + this.i("max_souls"));
            }
         }
      }
   }

   @EventHandler
   public void onDeath(PlayerDeathEvent var1) {
      Player var2 = var1.getEntity();
      UUID var3 = var2.getUniqueId();
      this.souls.remove(var3);
      this.soulTimes.remove(var3);
      this.cds.remove(var3);
      this.stuns.remove(var3);
      Player var4 = var2.getKiller();
      if (var4 != null && var4 != var2) {
         if (this.getLevel(var4) < this.i("max_level")) {
            this.setLevel(var4, this.getLevel(var4) + 1);
            var4.sendTitle("", c("&a+1 Level &7(" + this.getLevel(var4) + ")"), 10, 40, 10);
            var4.playSound(var4.getLocation(), "entity.player.levelup", 1.0F, 1.0F);
         } else {
            var2.getWorld().dropItemNaturally(var2.getLocation(), this.levelItem());
         }
      }

      // a death costs one level and never changes your side
      int before = this.getLevel(var2);
      if (before > 0) {
         this.setLevel(var2, before - 1);
      }
   }

   // an angel who chose to become a demon: demon role and a trip to the nether spawn
   void becomeDemon(Player player) {
      this.setRole(player, "demon");
      Location spot = this.demonSpawn;
      if (spot == null) {
         World nether = Bukkit.getWorld("world_nether");
         if (nether != null) {
            spot = new Location(nether, 0.0, 73.0, 0.0);
         }
      }

      if (spot != null) {
         player.teleport(spot);
      }

      player.sendTitle(c("&c&lYOU HAVE FALLEN"), c("&7You are now a &cDemon"), 10, 60, 20);
      player.playSound(player.getLocation(), "entity.wither.spawn", 1.0F, 0.6F);
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent var1) {
      Player var2 = var1.getPlayer();
      if (this.toNether.remove(var2.getUniqueId())) {
         Location var3 = this.demonSpawn;
         if (var3 == null) {
            World var4 = Bukkit.getWorld("world_nether");
            if (var4 != null) {
               var3 = new Location(var4, 0.0, 73.0, 0.0);
            }
         }

         if (var3 != null) {
            var1.setRespawnLocation(var3);
         }

         Bukkit.getScheduler().runTaskLater(this, () -> {
            if (var2.isOnline()) {
               var2.sendTitle(c("&c&lYOU HAVE FALLEN"), c("&7You are now a &cDemon"), 10, 60, 20);
               var2.playSound(var2.getLocation(), "entity.wither.spawn", 1.0F, 0.6F);
            }
         }, 2L);
      }

      if (this.askChoice.remove(var2.getUniqueId())) {
         Bukkit.getScheduler().runTaskLater(this, () -> {
            if (var2.isOnline() && !var2.isDead()) {
               this.choice.show(var2);
            }
         }, 5L);
      }

      this.cosmetics.rebuild(var2);
   }

   @EventHandler
   public void onCraft(CraftItemEvent var1) {
      if (var1.getRecipe().getResult().getType() == Material.MACE) {
         if (this.maceCrafted) {
            var1.setCancelled(true);
         } else {
            this.maceCrafted = true;
            this.saveData();
            final String var2 = var1.getWhoClicked().getName();
            final String[] var3 = new String[]{
               "&f&kMace Has Been Crafted",
               "&fMace &f&kHas Been Crafted",
               "&fMace Has &f&kBeen Crafted",
               "&fMace Has Been &f&kCrafted",
               "&fMace Has Been Crafted"
            };
            (new BukkitRunnable() {
               int n = 0;

               public void run() {
                  if (this.n < var3.length) {
                     for (Player var4 : Bukkit.getOnlinePlayers()) {
                        var4.sendTitle(AngelsVsDemons.c(var3[this.n]), "", 0, 25, 5);
                        var4.playSound(var4.getLocation(), "block.amethyst_block.resonate", 2.0F, 1.0F);
                     }

                     this.n++;
                  } else {
                     for (Player var2x : Bukkit.getOnlinePlayers()) {
                        var2x.sendTitle(AngelsVsDemons.c("&fMace Has Been Crafted"), AngelsVsDemons.c("&bBy &c&l" + var2), 0, 60, 20);
                        var2x.playSound(var2x.getLocation(), "block.beacon.deactivate", 1.0F, 1.6F);
                     }

                     this.cancel();
                  }
               }
            }).runTaskTimer(this, 0L, 20L);
         }
      }
   }

   private void secondTick() {
      for (Map<String, Integer> var2 : this.cds.values()) {
         var2.replaceAll((var0, var1) -> var1 - 1);
         var2.values().removeIf(var0 -> var0 <= 0);
      }

      for (Player var5 : Bukkit.getOnlinePlayers()) {
         int var3 = this.getLevel(var5);
         int tier = Math.min(var3, 2);
         if (this.isAngel(var5)) {
            // angels: level 1 = speed I, level 2 = speed II, level 3 adds health boost II
            if (tier > 0) {
               var5.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, tier - 1));
            }
            if (var3 >= 3) {
               var5.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST, 60, this.cfg.getInt("level3_healthboost", 2) - 1));
            }
         } else {
            // demons: fire resistance always, level 1 = strength I, level 2 and up = strength II
            var5.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 60, 0));
            if (tier > 0) {
               var5.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, tier - 1));
            }
         }
      }
   }

   private void actionbar(Player var1) {
      if (this.cd(var1, "bar") <= 0) {
         int var2 = this.getLevel(var1);
         boolean var3 = this.b("use_pack");
         String var4 = var3 ? "&f" + this.s("ico_divine") : "&f☀ ᴅɪᴠɪɴᴇ";
         String var5 = var3 ? "&f" + this.s("ico_fury") : "&e⚡ ꜰᴜʀʏ";
         String var6 = var3 ? "&f" + this.cfg.getString("ico_chains", "\uf893") : "&c\u26d3 ᴄʜᴀɪɴs";
         String var7 = var3 ? "&f" + this.s("ico_hellfire") : "&4\ud83d\udd25 ʜᴇʟʟꜰɪʀᴇ";
         StringBuilder var8 = new StringBuilder();
         if (this.isAngel(var1)) {
            var8.append(this.s("angel_icon")).append(" &7Lv &f").append(var2);
            if (var2 >= this.i("level_ability1")) {
               var8.append(" &8| ").append(var4).append(" ").append(this.cdText(var1, "divine"));
            }

            if (var2 >= this.i("level_ability2")) {
               var8.append(" &8| ").append(var5).append(" ").append(this.cdText(var1, "fury"));
            }
         } else {
            var8.append(this.s("demon_icon")).append(" &7Lv &f").append(var2);
            if (var2 >= this.i("level_ability1")) {
               var8.append(" &8| ").append(var6).append(" ").append(this.cdText(var1, "chains"));
            }

            if (var2 >= this.i("level_ability2")) {
               var8.append(" &8| ").append(var7).append(" ").append(this.cdText(var1, "hellfire"));
            }
         }

         Cosmetics.actionBar(var1, c(var8.toString()));
      }
   }

   private void auras(Player var1) {
      // these particles are only the fallback for servers without the resource pack
      if (this.b("use_pack")) {
         return;
      }

      UUID var2 = var1.getUniqueId();
      Location var3 = var1.getLocation();
      Location var4 = this.lastPos.get(var2);
      boolean var5 = var4 != null && var4.getWorld() == var3.getWorld() && var4.distanceSquared(var3) < 0.0064;
      this.lastPos.put(var2, var3);
      int var6 = (this.spin.getOrDefault(var2, 0) + 20) % 360;
      this.spin.put(var2, var6);
      double var7 = Math.toRadians(var6);
      if (this.isAngel(var1)) {
         if (!this.b("use_pack")) {
            if (this.b("cool_particles")) {
               if (var5) {
                  ring(var3.clone().add(0.0, 2.25, 0.0), 0.35, 14, 255, 215, 90, 0.8F);
               }
            } else {
               var1.getWorld()
                  .spawnParticle(Particle.END_ROD, var3.clone().add(0.6 * Math.cos(var7), 1.6, 0.6 * Math.sin(var7)), 1, 0.0, 0.0, 0.0, 0.0, null, false);
               var1.getWorld()
                  .spawnParticle(Particle.END_ROD, var3.clone().add(-0.6 * Math.cos(var7), 1.6, -0.6 * Math.sin(var7)), 1, 0.0, 0.0, 0.0, 0.0, null, false);
            }
         }

      } else if (!this.b("use_pack")) {
         if (this.b("cool_particles")) {
            if (var5) {
               crown(var3.clone().add(0.0, 1.85, 0.0));
            }
         } else {
            var1.getWorld()
               .spawnParticle(Particle.FLAME, var3.clone().add(0.6 * Math.cos(var7), 1.6, 0.6 * Math.sin(var7)), 1, 0.0, 0.0, 0.0, 0.0, null, false);
            var1.getWorld()
               .spawnParticle(Particle.FLAME, var3.clone().add(-0.6 * Math.cos(var7), 1.6, -0.6 * Math.sin(var7)), 1, 0.0, 0.0, 0.0, 0.0, null, false);
         }
      }
   }

   private void registerRecipes() {
      NamespacedKey var1 = new NamespacedKey(this, "angelic_blade");
      NamespacedKey var2 = new NamespacedKey(this, "demonic_blade");
      NamespacedKey var3 = new NamespacedKey(this, "rebirth");
      Bukkit.removeRecipe(var1);
      Bukkit.removeRecipe(var2);
      Bukkit.removeRecipe(var3);
      NamespacedKey corruption = new NamespacedKey(this, "corruption");
      Bukkit.removeRecipe(corruption);
      ShapedRecipe dark = new ShapedRecipe(corruption, this.corruptionItem());
      dark.shape(new String[]{"DDD", "DBD", "DDD"});
      dark.setIngredient('D', Material.DIAMOND);
      dark.setIngredient('B', Material.BLAZE_ROD);
      Bukkit.addRecipe(dark);
      ShapedRecipe var4 = new ShapedRecipe(var1, this.blade(true));
      var4.shape(new String[]{"PHP", "HWH", "PHP"});
      var4.setIngredient('W', Material.NETHERITE_SWORD);
      var4.setIngredient('P', Material.POWDER_SNOW_BUCKET);
      var4.setIngredient('H', Material.HEAVY_CORE);
      Bukkit.addRecipe(var4);
      ShapedRecipe var5 = new ShapedRecipe(var2, this.blade(false));
      var5.shape(new String[]{"NTN", "SWS", "NTN"});
      var5.setIngredient('W', Material.NETHERITE_SWORD);
      var5.setIngredient('T', Material.ENCHANTED_GOLDEN_APPLE);
      var5.setIngredient('S', Material.NETHER_STAR);
      var5.setIngredient('N', Material.NETHERITE_INGOT);
      Bukkit.addRecipe(var5);
      ShapedRecipe var6 = new ShapedRecipe(var3, this.rebirthItem());
      var6.shape(new String[]{"DDD", "DGD", "DDD"});
      var6.setIngredient('D', Material.DIAMOND);
      var6.setIngredient('G', Material.GHAST_TEAR);
      Bukkit.addRecipe(var6);
   }

   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      if (var1 instanceof Player watching && this.cinematic.active(watching)) {
         return true;
      }

      String var5 = var2.getName().toLowerCase(Locale.ROOT);
      Player var6 = var1 instanceof Player var7 ? var7 : null;
      switch (var5) {
         case "ability1":
            if (var6 != null) {
               this.ability1(var6);
            }
            break;
         case "ability2":
            if (var6 != null) {
               this.ability2(var6);
            }
            break;
         case "controls":
            if (var6 == null) {
               return true;
            }

            if (this.controls.remove(var6.getUniqueId())) {
               var6.sendMessage(c("&cOffhand controls &7disabled"));
            } else {
               this.controls.add(var6.getUniqueId());
               var6.sendMessage(c("&aOffhand controls &7enabled: &fF &7= ability 1, &fShift+F &7= ability 2"));
            }
            break;
         case "levelinfo":
            if (var6 == null) {
               return true;
            }

            int var18 = this.getLevel(var6);
            if (this.isAngel(var6)) {
               for (String var11 : List.of(
                  "&fʏᴏᴜ ᴀʀᴇ ᴀɴ ᴀɴɢᴇʟ",
                  "&6Your current level: " + var18,
                  "&7------------------------------",
                  "&aLevel " + this.i("level_passive1") + ": &dNo Fall Damage",
                  "&aLevel " + this.i("level_ability1") + ": &fDivine Light",
                  "&aLevel " + this.i("level_ability2") + ": &fAngel Fury",
                  "&aLevel " + this.i("level_passive2") + ": &dHealth Boost " + this.i("healthboost")
               )) {
                  var6.sendMessage(c(var11));
               }
            } else {
               for (String var23 : List.of(
                  "&cʏᴏᴜ ᴀʀᴇ ᴀ ᴅᴇᴍᴏɴ",
                  "&6Your current level: " + var18,
                  "&7------------------------------",
                  "&aLevel " + this.i("level_passive1") + ": &cNo Fire Damage",
                  "&aLevel " + this.i("level_ability1") + ": &cHell Chains",
                  "&aLevel " + this.i("level_ability2") + ": &cHellfire",
                  "&aLevel " + this.i("level_passive2") + ": &cStrength " + this.i("strength")
               )) {
                  var6.sendMessage(c(var23));
               }
            }
            break;
         case "level":
            if (var4.length < 1) {
               var1.sendMessage(c("&cUsage: /level <player> [number]"));
               return true;
            }

            Player var17 = Bukkit.getPlayer(var4[0]);
            if (var17 == null) {
               var1.sendMessage(c("&cPlayer not found"));
               return true;
            }

            if (var4.length >= 2) {
               if (!var1.hasPermission("avd.admin")) {
                  var1.sendMessage(c("&cYou don't have permission to set levels"));
                  return true;
               }

               try {
                  this.setLevel(var17, Integer.parseInt(var4[1]));
               } catch (NumberFormatException var12) {
                  var1.sendMessage(c("&cThat is not a number"));
                  return true;
               }

               var1.sendMessage(c("&a" + var17.getName() + "'s level is now " + this.getLevel(var17)));
               var17.sendMessage(c("&fYour level is now &a" + this.getLevel(var17)));
            } else {
               var1.sendMessage(c("&f" + var17.getName() + " is level &b" + this.getLevel(var17)));
            }
            break;
         case "settype":
            if (var4.length < 2) {
               var1.sendMessage(c("&cUsage: /settype <player> <angel|demon>"));
               return true;
            }

            Player var16 = Bukkit.getPlayer(var4[0]);
            String var20 = var4[1].toLowerCase(Locale.ROOT);
            if (var16 == null) {
               var1.sendMessage(c("&cPlayer not found"));
               return true;
            }

            if (!var20.equals("angel") && !var20.equals("demon")) {
               var1.sendMessage(c("&cUse angel or demon"));
               return true;
            }

            this.setRole(var16, var20);
            var1.sendMessage(c("&aRole set"));
            var16.sendMessage(c("&fYou are now &e" + var20));
            break;
         case "select":
            if (var6 == null || var4.length < 1) {
               return true;
            }

            String var15 = var4[0].toLowerCase(Locale.ROOT);
            if (!var15.equals("angel") && !var15.equals("demon")) {
               var6.sendMessage(c("&cUse angel or demon"));
               return true;
            }

            this.setRole(var6, var15);
            var6.sendMessage(c("&aYou chose &e" + var15));
            break;
         case "cooldown":
            Player var14 = var4.length >= 1 ? Bukkit.getPlayer(var4[0]) : var6;
            if (var14 == null) {
               var1.sendMessage(c("&cPlayer not found"));
               return true;
            }

            this.cds.remove(var14.getUniqueId());
            var1.sendMessage(c("&aCooldowns reset for " + var14.getName()));
            break;
         case "trust":
         case "untrust":
            if (var6 == null || var4.length < 1) {
               return true;
            }

            Player var13 = Bukkit.getPlayer(var4[0]);
            if (var13 == null) {
               var6.sendMessage(c("&cPlayer not found"));
               return true;
            }

            Set<UUID> var19 = this.trust.computeIfAbsent(var6.getUniqueId(), var0 -> new HashSet<>());
            if (var5.equals("trust")) {
               if (var13 == var6) {
                  var6.sendMessage(c("&cYou can't trust yourself"));
                  return true;
               }

               var19.add(var13.getUniqueId());
               var6.sendMessage(c("&aYou now trust &f" + var13.getName() + "&a - your abilities won't hurt them"));
               var13.sendMessage(c("&f" + var6.getName() + " &atrusts you now"));
            } else {
               var19.remove(var13.getUniqueId());
               var6.sendMessage(c("&cYou no longer trust &f" + var13.getName()));
            }
            break;
         case "weapons":
            if (var6 == null) {
               return true;
            }

            var6.getInventory().addItem(new ItemStack[]{this.blade(true), this.blade(false), this.rebirthItem(), this.corruptionItem()});
            var6.sendMessage(c("&aGave the Angelic Blade, Demonic Blade Rebirth and Corruption items"));
            break;
         case "levelitem":
            if (var6 != null) {
               var6.getInventory().addItem(new ItemStack[]{this.levelItem()});
            }
            break;
         case "pvp":
            if (var4.length < 1) {
               return true;
            }

            if (var4[0].equalsIgnoreCase("on")) {
               this.pvp = true;
               Bukkit.broadcastMessage(c("&cPvP &fis now &aON"));
            } else if (var4[0].equalsIgnoreCase("off")) {
               this.pvp = false;
               Bukkit.broadcastMessage(c("&cPvP &fis now &cOFF"));
            }
            break;
         case "demonspawn":
            if (var6 == null) {
               return true;
            }

            this.demonSpawn = var6.getLocation();
            this.saveData();
            var6.sendMessage(c("&aDemon respawn point set here"));
            break;
         case "avdreload":
            this.reloadConfig();
            this.cfg = this.getConfig();
            this.registerRecipes();

            for (Player var10 : Bukkit.getOnlinePlayers()) {
               this.refreshName(var10);
               this.cosmetics.rebuild(var10);
            }

            var1.sendMessage(c("&aAngels vs Demons config reloaded &7(wing_scale=" + this.d("wing_scale") + ", halo_scale=" + this.d("halo_scale") + ", horns_scale=" + this.d("horns_scale") + ")"));
            break;
         default:
            return false;
      }

      return true;
   }

   public List<String> onTabComplete(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase(Locale.ROOT);
      ArrayList<String> var6 = new ArrayList<>();
      if ((!var5.equals("settype") || var4.length != 2) && (!var5.equals("select") || var4.length != 1)) {
         if (var5.equals("pvp") && var4.length == 1) {
            var6.addAll(List.of("on", "off"));
         } else if (var4.length == 1
            && (var5.equals("level") || var5.equals("settype") || var5.equals("cooldown") || var5.equals("trust") || var5.equals("untrust"))) {
            for (Player var8 : Bukkit.getOnlinePlayers()) {
               var6.add(var8.getName());
            }
         }
      } else {
         var6.addAll(List.of("angel", "demon"));
      }

      String var9 = var4.length == 0 ? "" : var4[var4.length - 1].toLowerCase(Locale.ROOT);
      var6.removeIf(var1x -> !var1x.toLowerCase(Locale.ROOT).startsWith(var9));
      return var6;
   }
}
