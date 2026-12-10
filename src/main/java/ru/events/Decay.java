package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntitySpawnable;
import cn.nukkit.blockentity.impl.BlockEntityChest;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityLiving;
import cn.nukkit.entity.custom.*;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.utils.Config;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.inventory.InventoryCloseEvent;
import cn.nukkit.event.inventory.InventoryMoveItemEvent;
import cn.nukkit.event.inventory.InventoryOpenEvent;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerInteractEvent.Action;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerRespawnEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.form.element.Element;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementDropdown;
import cn.nukkit.form.element.ElementInput;
import cn.nukkit.form.element.ElementToggle;
import cn.nukkit.form.response.FormResponse;
import cn.nukkit.form.response.FormResponseCustom;
import cn.nukkit.form.response.FormResponseSimple;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowCustom;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.InventoryHolder;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.Position;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.level.particle.FloatingTextParticle;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.network.protocol.AnimateEntityPacket;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.registry.Registries;
import cn.nukkit.scheduler.Task;
import java.io.File;
import java.util.*;

/** Ивент «Распад»: портал, арена (верх без PvP, низ с PvP и боссом). */
public final class Decay implements Listener {
   private final EventsPlugin pl;
   private final Config c;
   private final boolean customOk;
   boolean running = false;
   private long endAt, nextAt, nextMobs;
   private Entity boss;
   private boolean bossDead;
   private float bossHp;
   private final Set<Long> mobs = new HashSet<>();
   private final List<Entity> mobList = new ArrayList<>();
   private final Map<UUID, Double> dmg = new HashMap<>();
   private final Map<UUID, String> names = new HashMap<>();
   private int ticks;

   Decay(EventsPlugin pl) {
      this.pl = pl;
      this.c = new Config(new File(pl.getDataFolder(), "decay.yml"), Config.YAML);
      def("interval-min", 0); def("duration-sec", 900); def("split-y", 64);
      def("mob-type", "Blaze"); def("mob-count", 10); def("mob-hp", 20); def("mob-respawn-sec", 20);
      def("mob-coins", 50); def("mob-item-chance", 40);
      def("boss-type", "custom"); def("boss-hp", 600); def("boss-damage", 8);
      def("kill-reward", 2000); def("damage-pool", 5000); def("don-currency", false); def("protect-arena", true);
      c.save();
      customOk = NetherBoss.register(pl);
      schedule();
      film(false); // на случай, если сервер упал во время ивента
   }

   private void def(String k, Object v) { if (!c.exists(k)) c.set(k, v); }

   private void schedule() {
      int m = c.getInt("interval-min", 0);
      nextAt = m > 0 ? System.currentTimeMillis() + m * 60000L : 0;
   }

   private String pos(Player p) {
      return p.getLevel().getName() + ";" + p.x + ";" + p.y + ";" + p.z + ";" + p.yaw + ";" + p.pitch;
   }

   private Location loc(String key) {
      String[] a = c.getString(key, "").split(";");
      if (a.length < 6) return null;
      pl.getServer().loadLevel(a[0]);
      Level l = pl.getServer().getLevelByName(a[0]);
      if (l == null) return null;
      return new Location(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5]), l);
   }

   private Level arena() {
      Location l = loc("top");
      return l == null ? null : l.getLevel();
   }

   private int[] box() {
      List<Integer> b = c.getIntegerList("frame.box");
      return b.size() == 6 ? b.stream().mapToInt(Integer::intValue).toArray() : null;
   }

   private boolean inFrame(Level l, double x, double y, double z) {
      int[] b = box();
      return b != null && l.getName().equals(c.getString("frame.world")) && x >= b[0] && x < b[3] + 1 && y >= b[1] && y < b[4] + 1 && z >= b[2] && z < b[5] + 1;
   }

   // ---------- рамка ----------
   private String buildFrame(Player p) {
      EventsPlugin.Sel s = pl.sels.get(p.getName());
      if (s == null || s.a == null || s.b == null) return "§cСначала выдели область: /event pos1 и /event pos2";
      Item hand = p.getInventory().getItemInHand();
      Block mat = hand.getBlock();
      if (hand.isNull() || mat == null || mat.getId() == 0) return "§cВозьми в руку блок для рамки";
      int[] b = new int[6];
      for (int i = 0; i < 3; i++) { b[i] = Math.min(s.a[i], s.b[i]); b[i + 3] = Math.max(s.a[i], s.b[i]); }
      boolean flatX = b[0] == b[3], flatZ = b[2] == b[5];
      if (flatX == flatZ) return "§cОбласть должна быть плоской стеной (толщина 1 блок)";
      if (b[4] - b[1] < 3 || (flatX ? b[5] - b[2] : b[3] - b[0]) < 2 || (long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1) > 900) return "§cРазмер: минимум 3x4, максимум 900 блоков";
      if (box() != null) return "§cСначала убери старую рамку: /event decay unframe";
      Level l = p.getLevel();
      List<String> old = new ArrayList<>();
      for (int x = b[0]; x <= b[3]; x++)
         for (int y = b[1]; y <= b[4]; y++)
            for (int z = b[2]; z <= b[5]; z++) {
               old.add(x + "," + y + "," + z + "," + l.getBlockIdAt(x, y, z) + "," + l.getBlockDataAt(x, y, z));
               boolean edge = y == b[1] || y == b[4] || (flatX ? z == b[2] || z == b[5] : x == b[0] || x == b[3]);
               l.setBlock(new Vector3(x, y, z), edge ? Block.get(mat.getId(), mat.getDamage()) : Block.get(0), true, false);
            }
      c.set("frame.world", l.getName());
      c.set("frame.box", Arrays.asList(b[0], b[1], b[2], b[3], b[4], b[5]));
      c.set("frame.old", old);
      c.save();
      return "§aРамка построена. Портал заработает во время ивента";
   }

   private String removeFrame() {
      if (box() == null) return "§cРамки нет";
      pl.getServer().loadLevel(c.getString("frame.world"));
      Level l = pl.getServer().getLevelByName(c.getString("frame.world"));
      if (l == null) return "§cМир рамки не загружен";
      for (String s : c.getStringList("frame.old")) {
         String[] a = s.split(",");
         l.setBlock(new Vector3(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])), Block.get(Integer.parseInt(a[3]), Integer.parseInt(a[4])), true, false);
      }
      c.set("frame.box", new ArrayList<Integer>());
      c.set("frame.old", new ArrayList<String>());
      c.save();
      return "§aРамка убрана";
   }

   /** адская плёнка внутри рамки: on = поставить, иначе убрать */
   private void film(boolean on) {
      int[] b = box();
      if (b == null) return;
      pl.getServer().loadLevel(c.getString("frame.world"));
      Level l = pl.getServer().getLevelByName(c.getString("frame.world"));
      if (l == null) return;
      boolean flatX = b[0] == b[3];
      for (int x = flatX ? b[0] : b[0] + 1; x <= (flatX ? b[3] : b[3] - 1); x++)
         for (int y = b[1] + 1; y < b[4]; y++)
            for (int z = flatX ? b[2] + 1 : b[2]; z <= (flatX ? b[5] - 1 : b[5]); z++) {
               int id = l.getBlockIdAt(x, y, z);
               if (on ? id != 90 : id == 90) l.setBlock(new Vector3(x, y, z), on ? Block.get(90, flatX ? 2 : 1) : Block.get(0), true, false);
            }
   }

   @EventHandler
   public void onPortalEnter(cn.nukkit.event.entity.EntityPortalEnterEvent e) {
      cn.nukkit.entity.Entity en = e.getEntity();
      for (int dx = -1; dx <= 1; dx++)
         for (int dz = -1; dz <= 1; dz++)
            if (inFrame(en.getLevel(), en.x + dx, en.y, en.z + dz)) {
               e.setCancelled();
               return;
            }
   }

   /** обычный телепорт в ад из нашей рамки запрещён */
   @EventHandler
   public void onNetherTravel(PlayerTeleportEvent e) {
      Location f = e.getFrom();
      if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) return;
      for (int dx = -1; dx <= 1; dx++)
         for (int dz = -1; dz <= 1; dz++)
            if (inFrame(f.getLevel(), f.x + dx, f.y, f.z + dz)) {
               e.setCancelled();
               return;
            }
   }

   // ---------- запуск / стоп ----------
   String start() {
      if (running) return "§cУже идёт";
      if (box() == null) return "§cНет рамки портала";
      if (loc("top") == null || loc("exit") == null || loc("boss") == null) return "§cЗадай точки top, boss и exit";
      if (loc("exit").getLevel() == arena()) return "§cТочка exit должна быть в другом мире";
      running = true;
      film(true);
      bossDead = false;
      bossHp = c.getInt("boss-hp");
      dmg.clear();
      names.clear();
      endAt = System.currentTimeMillis() + c.getInt("duration-sec") * 1000L;
      nextMobs = 0;
      int[] b = box();
      Notify.all(pl, "§5§lРАСПАД", "§7Портал открыт: §f" + b[0] + " " + b[1] + " " + b[2]);
      return null;
   }

   void stop() {
      if (!running) return;
      running = false;
      film(false);
      Location exit = loc("exit");
      Level a = arena();
      if (a != null && exit != null) for (Player p : new ArrayList<>(a.getPlayers().values())) p.teleport(exit);
      for (Entity e : mobList) if (!e.closed) e.close();
      mobList.clear();
      mobs.clear();
      if (boss != null && !boss.closed && !bossDead) boss.close();
      boss = null;
      schedule();
      Notify.all(pl, "§5§lРАСПАД", "§cИвент окончен");
   }

   /** вызывается каждые 10 тиков */
   void tick() {
      long now = System.currentTimeMillis();
      ticks++;
      if (!running) {
         if (nextAt > 0) {
            long left = (nextAt - now) / 1000;
            if (ticks % 2 == 0 && (left == 300 || left == 60 || left == 10)) pl.getServer().broadcastMessage("§5[Распад] §7начнётся через §e" + ActiveEvent.fmt(left));
            if (now >= nextAt) {
               String err = start();
               if (err != null) { pl.getLogger().warning("Распад: " + err); schedule(); }
            }
         }
         return;
      }
      if (now >= endAt) { stop(); return; }
      int[] b = box();
      Level fl = pl.getServer().getLevelByName(c.getString("frame.world"));
      Location top = loc("top");
      if (fl != null && b != null) {
         film(true);
         if (top != null) for (Player p : new ArrayList<>(fl.getPlayers().values()))
            if (inFrame(fl, p.x, p.y, p.z)) {
               p.teleport(top);
               p.sendTitle("§5Распад", "§7Сверху мир, снизу PvP и босс");
            }
      }
      Level a = arena();
      if (a == null || a.getPlayers().isEmpty()) return;
      mobList.removeIf(e -> {
         if (e.closed || !e.isAlive()) return true;
         return false;
      });
      if (now >= nextMobs) {
         nextMobs = now + c.getInt("mob-respawn-sec") * 1000L;
         List<String> spots = c.getStringList("mob-points");
         for (int i = mobList.size(); i < c.getInt("mob-count") && !spots.isEmpty(); i++) {
            c.set("tmp", spots.get(new Random().nextInt(spots.size())));
            Location s = loc("tmp");
            c.remove("tmp");
            Entity e = s == null ? null : Entity.createEntity(c.getString("mob-type"), s);
            if (e == null) break;
            prepare(e, c.getInt("mob-hp"));
            mobs.add(e.getId());
            mobList.add(e);
         }
      }
      if (!bossDead) {
         if (boss != null && !boss.isAlive()) {
            // босс уже мёртв, а событие смерти почему-то не дошло: засчитываем смерть сами
            bossDown(boss, killerOf(boss));
         } else {
            if (boss == null || boss.closed) spawnBoss();
            if (boss != null && !boss.closed) bossHp = boss.getHealth();
         }
      }
      // таймер над хотбаром и босс-бар убраны
   }

   private void prepare(Entity e, int hp) {
      e.setMaxHealth(Math.max(1, hp));
      e.setHealth(Math.max(1, hp));
      e.setCanBeSavedWithChunk(false);
      e.spawnToAll();
   }

   private void spawnBoss() {
      Location s = loc("boss");
      if (s == null || !s.getLevel().isChunkLoaded(s.getFloorX() >> 4, s.getFloorZ() >> 4)) return;
      String type = c.getString("boss-type");
      if (type.equalsIgnoreCase("custom") && customOk) {
         NetherBoss nb = new NetherBoss(s.getChunk(), Entity.getDefaultNBT(s));
         nb.damage = c.getInt("boss-damage");
         boss = nb;
      } else {
         boss = Entity.createEntity(type.equalsIgnoreCase("custom") ? "WitherSkeleton" : type, s);
      }
      if (boss == null) return;
      // никогда не возрождаем босса с хп меньше 1: иначе он тут же «умирал» (фейк-смерть)
      float hp = Math.max(1f, bossHp);
      prepare(boss, c.getInt("boss-hp"));
      boss.setHealth(hp);
      boss.setNameTag("§4§lСтраж Распада");
      boss.setNameTagVisible(true);
      boss.setNameTagAlwaysVisible(true);
   }

   // ---------- награды ----------
   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBossDamage(EntityDamageByEntityEvent e) {
      if (!running || e.getEntity() != boss || !(e.getDamager() instanceof Player p)) return;
      double real = Math.min(e.getFinalDamage(), e.getEntity().getHealth());
      if (real <= 0) return;
      dmg.merge(p.getUniqueId(), real, Double::sum);
      names.put(p.getUniqueId(), p.getName());
   }

   private static Player killerOf(Entity en) {
      return en.getLastDamageCause() instanceof EntityDamageByEntityEvent d && d.getDamager() instanceof Player p ? p : null;
   }

   @EventHandler
   public void onDeath(EntityDeathEvent e) {
      Entity en = e.getEntity();
      boolean don = c.getBoolean("don-currency");
      Player killer = killerOf(en);
      if (mobs.remove(en.getId())) {
         e.setDrops(new Item[0]);
         if (killer == null) return;
         long coins = c.getInt("mob-coins");
         if (Eco.add(pl, killer.getUniqueId(), killer.getName(), don, coins, "decay mob")) killer.sendTip("§6+" + coins + " монет");
         drop(en, "mob-loot", c.getInt("mob-item-chance"));
      } else if (running && en == boss && !bossDead) {
         e.setDrops(new Item[0]);
         bossDown(en, killer);
      }
   }

   /** босс повержен: лут, награды, сообщение. Вызывается ровно один раз */
   private void bossDown(Entity en, Player killer) {
      if (bossDead) return;
      bossDead = true;
      boolean don = c.getBoolean("don-currency");
      drop(en, "boss-loot", 100);
      double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
      List<Map.Entry<UUID, Double>> top = new ArrayList<>(dmg.entrySet());
      top.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
      StringBuilder msg = new StringBuilder("§4§lСтраж Распада повержен!");
      int place = 1;
      if (total > 0) {
         for (Map.Entry<UUID, Double> en2 : top) {
            String nm = names.getOrDefault(en2.getKey(), "?");
            long reward = (long) (c.getInt("damage-pool") * en2.getValue() / total);
            Eco.add(pl, en2.getKey(), nm, don, reward, "decay boss damage");
            if (place <= 3) msg.append("\n§e").append(place++).append(". §f").append(nm).append(" §7урон ").append(en2.getValue().intValue()).append(" §6+").append(reward);
         }
      }
      if (killer != null && Eco.add(pl, killer.getUniqueId(), killer.getName(), don, c.getInt("kill-reward"), "decay boss kill"))
         msg.append("\n§7Добил: §f").append(killer.getName()).append(" §6+").append(c.getInt("kill-reward"));
      pl.getServer().broadcastMessage(msg.toString());
   }

   private void drop(Entity at, String key, int chance) {
      for (String s : c.getStringList(key)) {
         if (new Random().nextInt(100) >= chance) continue;
         String[] a = s.split(":", 4);
         Item it = Item.get(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
         if (a.length > 3 && !a[3].isEmpty()) it.setCompoundTag(Base64.getDecoder().decode(a[3]));
         at.getLevel().dropItem(at, it);
      }
   }

   // ---------- защита ----------
   @EventHandler(priority = EventPriority.LOW)
   public void onPvp(EntityDamageByEntityEvent e) {
      if (!(e.getEntity() instanceof Player v) || !(e.getDamager() instanceof Player d)) return;
      Level a = arena();
      int split = c.getInt("split-y");
      if (a != null && v.getLevel() == a && (v.y >= split || d.y >= split)) {
         e.setCancelled();
         d.sendTip("§aНаверху PvP выключено");
      }
   }

   private boolean locked(Player p, Block b) {
      if (p.hasPermission("events.admin")) return false;
      return inFrame(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()) || c.getBoolean("protect-arena") && b.getLevel() == arena();
   }

   @EventHandler public void onBreak(BlockBreakEvent e) { if (locked(e.getPlayer(), e.getBlock())) e.setCancelled(); }
   @EventHandler public void onPlace(BlockPlaceEvent e) { if (locked(e.getPlayer(), e.getBlock())) e.setCancelled(); }
   @EventHandler public void onExplode(EntityExplodeEvent e) {
      Level a = arena();
      e.getBlockList().removeIf(b -> b.getLevel() == a || inFrame(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()));
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      pl.getServer().getScheduler().scheduleDelayedTask(pl, new Task() {
         public void onRun(int t) {
            Location exit = loc("exit");
            if (!running && p.isOnline() && exit != null && p.getLevel() == arena() && !p.hasPermission("events.admin")) p.teleport(exit);
         }
      }, 40);
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent e) {
      Location exit = loc("exit");
      if (exit != null && e.getRespawnPosition().getLevel() == arena()) e.setRespawnPosition(exit);
   }

   // ---------- команды и меню ----------
   void command(Player p, String[] a) {
      String sub = a.length > 1 ? a[1].toLowerCase() : "menu";
      String arg = a.length > 2 ? a[2].toLowerCase() : "";
      String msg = null;
      switch (sub) {
         case "frame" -> msg = buildFrame(p);
         case "unframe" -> msg = running ? "§cСначала останови ивент" : removeFrame();
         case "start" -> { msg = start(); if (msg == null) msg = "§aЗапущен"; }
         case "stop" -> { stop(); msg = "§eОстановлен"; }
         case "set" -> {
            if (arg.equals("top") || arg.equals("boss") || arg.equals("exit")) c.set(arg, pos(p));
            else if (arg.equals("split")) c.set("split-y", p.getFloorY());
            else if (arg.equals("mob")) { List<String> l = c.getStringList("mob-points"); l.add(pos(p)); c.set("mob-points", l); }
            else { msg = "§c/event decay set top|boss|exit|split|mob"; break; }
            c.save();
            msg = "§aСохранено: " + arg;
         }
         case "clearmobs" -> { c.set("mob-points", new ArrayList<String>()); c.save(); msg = "§aТочки мобов очищены"; }
         case "loot" -> loot(p, arg.equals("boss") ? "boss-loot" : "mob-loot");
         default -> menu(p);
      }
      if (msg != null) p.sendMessage("§5[Распад] " + msg);
   }

   private void loot(Player p, String key) {
      List<Item> pre = new ArrayList<>();
      for (String s : c.getStringList(key)) {
         String[] a = s.split(":", 4);
         Item it = Item.get(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
         if (a.length > 3 && !a[3].isEmpty()) it.setCompoundTag(Base64.getDecoder().decode(a[3]));
         pre.add(it);
      }
      LootEditor.open(pl, p, "§5Лут: клади предметы", pre, (pp, items) -> {
         List<String> out = new ArrayList<>();
         for (Object o : (List<?>) items) {
            Item it = (Item) o;
            byte[] tag = it.getCompoundTag();
            out.add(it.getId() + ":" + it.getDamage() + ":" + it.getCount() + ":" + (tag == null ? "" : Base64.getEncoder().encodeToString(tag)));
         }
         c.set(key, out);
         c.save();
         ((Player) pp).sendMessage("§aСохранено предметов: " + out.size());
      });
   }

   void menu(Player p) {
      String[][] items = {
         {running ? "§cОстановить" : "§aЗапустить", running ? "stop" : "start", ""},
         {"Построить рамку (блок в руке)", "frame", ""}, {"Убрать рамку", "unframe", ""},
         {"Точка входа (верх) здесь", "set", "top"}, {"Точка босса здесь", "set", "boss"}, {"Точка выхода здесь", "set", "exit"},
         {"Граница PvP = моя высота", "set", "split"}, {"Добавить точку мобов", "set", "mob"}, {"Очистить точки мобов", "clearmobs", ""},
         {"Лут мобов", "loot", "mob"}, {"Лут босса", "loot", "boss"}, {"Настройки", "settings", ""}};
      List<String> b = new ArrayList<>();
      for (String[] i : items) b.add(i[0]);
      pl.gui.menu(p, "§5Распад", "Выделение рамки: /event pos1, /event pos2", b, i -> {
         if (items[i][1].equals("settings")) settings(p);
         else command(p, new String[]{"decay", items[i][1], items[i][2]});
      });
   }

   private void settings(Player p) {
      String[][] f = {{"interval-min", "Автозапуск каждые N минут (0 = выкл)"}, {"duration-sec", "Длительность, сек"},
         {"mob-type", "Моб сверху (Blaze, Zombie...)"}, {"mob-count", "Сколько мобов"}, {"mob-hp", "HP моба"}, {"mob-respawn-sec", "Доспавн мобов, сек"},
         {"mob-coins", "Монеты за моба"}, {"mob-item-chance", "Шанс предмета с моба, %"},
         {"boss-type", "Босс: custom или имя моба"}, {"boss-hp", "HP босса"}, {"boss-damage", "Урон своего босса"},
         {"kill-reward", "Награда за добивание"}, {"damage-pool", "Фонд за урон (делится по урону)"}};
      List<Element> els = new ArrayList<>();
      for (String[] x : f) els.add(new ElementInput(x[1], "", c.getString(x[0])));
      pl.gui.custom(p, "Настройки Распада", els, r -> {
         for (int i = 0; i < f.length; i++) {
            String v = r.getInputResponse(i).trim();
            if (f[i][0].endsWith("type")) { if (!v.isEmpty()) c.set(f[i][0], v); continue; }
            try { c.set(f[i][0], Math.max(0, Integer.parseInt(v))); } catch (Exception ex) { p.sendMessage("§cНе число: " + f[i][1]); }
         }
         c.save();
         if (!running) schedule();
         p.sendMessage("§aНастройки сохранены");
      });
   }
}
