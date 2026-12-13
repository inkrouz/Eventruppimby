package ru.events;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class EventsPlugin extends JavaPlugin {
   private final Map<String, EventDef> events = new LinkedHashMap<>();
   private final Map<String, ActiveEvent> active = new LinkedHashMap<>();
   private final Set<String> starting = new HashSet<>();
   private final Map<String, RegenZone> zones = new LinkedHashMap<>();
   private final Map<UUID, Location[]> selections = new HashMap<>();
   Locator locator;
   AutoSpawn auto;
   Hud hud;
   Prompt prompt;
   NamespacedKey wandKey;

   @Override
   public void onEnable() {
      this.saveDefaultConfig();
      for (File d : new File[]{this.eventsDir(), this.structDir(), this.zonesDir(), this.backupDir(), this.activeDir()}) {
         d.mkdirs();
      }
      this.wandKey = new NamespacedKey(this, "wand");
      this.locator = new Locator(this);
      this.hud = new Hud(this);
      this.auto = new AutoSpawn(this);
      this.prompt = new Prompt(this);
      this.loadAll();
      this.auto.load();
      Bukkit.getPluginManager().registerEvents(this.prompt, this);
      Bukkit.getPluginManager().registerEvents(new Guard(this), this);
      Bukkit.getPluginManager().registerEvents(new Gui.Listener(this), this);
      Commands cmd = new Commands(this);
      var pc = this.getCommand("event");
      if (pc != null) {
         pc.setExecutor(cmd);
         pc.setTabCompleter(cmd);
      }
      Bukkit.getScheduler().runTask(this, () -> ActiveEvent.recover(this));
      Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
   }

   @Override
   public void onDisable() {
      for (ActiveEvent e : new ArrayList<>(this.active.values())) {
         try {
            e.shutdown();
         } catch (Throwable t) {
            this.getLogger().log(Level.SEVERE, "shutdown " + e.d.name, t);
         }
      }
      this.active.clear();
   }

   private void tick() {
      try {
         this.auto.tick();
      } catch (Throwable t) {
         this.getLogger().log(Level.SEVERE, "auto", t);
      }
      for (ActiveEvent e : new ArrayList<>(this.active.values())) {
         try {
            e.tick();
         } catch (Throwable t) {
            this.getLogger().log(Level.SEVERE, "tick " + e.d.name, t);
         }
      }
      for (RegenZone z : new ArrayList<>(this.zones.values())) {
         try {
            z.tick();
         } catch (Throwable t) {
            this.getLogger().log(Level.SEVERE, "zone " + z.name, t);
         }
      }
      try {
         this.hud.tick();
      } catch (Throwable t) {
         this.getLogger().log(Level.SEVERE, "hud", t);
      }
   }

   // ───────────────────────── папки и загрузка ─────────────────────────

   File eventsDir() {
      return new File(this.getDataFolder(), "events");
   }

   File structDir() {
      return new File(this.getDataFolder(), "structures");
   }

   File zonesDir() {
      return new File(this.getDataFolder(), "zones");
   }

   File backupDir() {
      return new File(this.getDataFolder(), "backups");
   }

   File activeDir() {
      return new File(this.getDataFolder(), "active");
   }

   long budgetNs() {
      return Math.max(1, this.getConfig().getInt("tick-budget-ms", 6)) * 1_000_000L;
   }

   void loadAll() {
      this.events.clear();
      File[] fs = this.eventsDir().listFiles((d, n) -> n.endsWith(".yml"));
      if (fs != null) {
         for (File f : fs) {
            try {
               EventDef d = EventDef.load(f);
               if (d != null) {
                  this.events.put(d.key(), d);
               }
            } catch (Exception e) {
               this.getLogger().warning("Ивент " + f.getName() + " не читается: " + e.getMessage());
            }
         }
      }
      this.zones.clear();
      File[] zs = this.zonesDir().listFiles((d, n) -> n.endsWith(".yml"));
      if (zs != null) {
         for (File f : zs) {
            RegenZone z = RegenZone.load(this, f);
            if (z != null) {
               this.zones.put(z.name.toLowerCase(), z);
            }
         }
      }
   }

   void setCfg(String path, Object v) {
      this.getConfig().set(path, v);
      this.saveConfig();
   }

   void reloadAll() {
      this.reloadConfig();
      this.loadAll();
      this.auto.load();
   }

   // ───────────────────────── ивенты ─────────────────────────

   List<EventDef> events() {
      List<EventDef> l = new ArrayList<>(this.events.values());
      l.sort(Comparator.comparing(d -> d.name.toLowerCase()));
      return l;
   }

   EventDef event(String name) {
      return name == null ? null : this.events.get(name.toLowerCase());
   }

   EventDef createEvent(String name) {
      EventDef d = new EventDef(name);
      d.world = Bukkit.getWorlds().get(0).getName();
      this.events.put(d.key(), d);
      this.saveEvent(d);
      return d;
   }

   void saveEvent(EventDef d) {
      try {
         d.save(new File(this.eventsDir(), T.safeFile(d.name) + ".yml"));
      } catch (IOException e) {
         this.getLogger().warning("Не удалось сохранить ивент " + d.name + ": " + e.getMessage());
      }
   }

   void deleteEvent(EventDef d) {
      ActiveEvent a = this.active.get(d.key());
      if (a != null) {
         a.end(true);
      }
      this.events.remove(d.key());
      new File(this.eventsDir(), T.safeFile(d.name) + ".yml").delete();
   }

   Collection<ActiveEvent> activeEvents() {
      return this.active.values();
   }

   ActiveEvent activeOf(EventDef d) {
      return this.active.get(d.key());
   }

   boolean canStart(EventDef d) {
      return !this.active.containsKey(d.key()) && !this.starting.contains(d.key());
   }

   /** ивент настроен настолько, что его можно запускать (лут, мир, место) */
   boolean ready(EventDef d) {
      return this.canStart(d) && d.hasLoot() && Bukkit.getWorld(d.world) != null && (d.randomSpawn || d.hasOrigin);
   }

   int busyCount() {
      return this.active.size() + this.starting.size();
   }

   List<String> busyNames() {
      List<String> l = new ArrayList<>();
      for (ActiveEvent e : this.active.values()) {
         l.add(e.d.name);
      }
      for (String s : this.starting) {
         EventDef d = this.events.get(s);
         if (d != null) {
            l.add(d.name);
         }
      }
      return l;
   }

   void eventEnded(ActiveEvent e) {
      this.active.remove(e.d.key(), e);
   }

   /** @return текст ошибки или null, если запуск начался */
   String startEvent(EventDef d, int delay, CommandSender by) {
      if (!this.canStart(d)) {
         return "Ивент уже идёт или запускается";
      }
      if (!d.hasLoot()) {
         return "У ивента нет лута (добавь предметы в «Лут»)";
      }
      World w = Bukkit.getWorld(d.world);
      if (w == null) {
         return "Мир не найден: " + d.world;
      }
      if (!d.randomSpawn && !d.hasOrigin) {
         return "Не задано место ивента (включи случайные координаты или поставь точку)";
      }
      String key = d.key();
      this.starting.add(key);
      int dl = delay < 0 ? d.delay : delay;
      File sf = d.structure.isEmpty() ? null : new File(this.structDir(), T.safeFile(d.structure) + ".bin");
      Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
         Structure st;
         String err = null;
         try {
            st = sf == null ? Structure.single(Material.CHEST.createBlockData()) : Structure.read(sf);
         } catch (Exception e) {
            st = null;
            err = "Структура не читается: " + d.structure;
         }
         Structure fst = st;
         String ferr = err;
         Bukkit.getScheduler().runTask(this, () -> {
            if (fst == null) {
               this.failStart(key, ferr, by);
               return;
            }
            if (d.randomSpawn) {
               this.locator.find(d, w, fst.sx, fst.sz, fst.sy, o -> this.launch(d, w, fst, o[0], o[1], o[2], dl), e2 -> this.failStart(key, e2, by));
            } else {
               this.launch(d, w, fst, d.ox, d.oy, d.oz, dl);
            }
         });
      });
      return null;
   }

   private void failStart(String key, String msg, CommandSender by) {
      this.starting.remove(key);
      this.getLogger().warning("[" + key + "] " + msg);
      if (by != null) {
         by.sendMessage(T.c("§c" + msg));
      }
   }

   private void launch(EventDef d, World w, Structure st, int x, int y, int z, int delay) {
      this.starting.remove(d.key());
      ActiveEvent ev = new ActiveEvent(this, d, w, x, y, z, st.sx, st.sy, st.sz);
      this.active.put(d.key(), ev);
      ev.begin(st, delay);
   }

   void stopEvent(ActiveEvent e) {
      e.end(false);
   }

   void notifyEvent(ActiveEvent ev, String key) {
      if (!ev.d.announce) {
         return;
      }
      for (String line : this.getConfig().getStringList("messages." + key)) {
         var c = T.c(T.fill(line, ev.vars()));
         for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(c);
         }
      }
   }

   boolean isProtected(Location l) {
      for (ActiveEvent e : this.active.values()) {
         if (e.protects(l)) {
            return true;
         }
      }
      return false;
   }

   // ───────────────────────── зоны ─────────────────────────

   List<RegenZone> zones() {
      return new ArrayList<>(this.zones.values());
   }

   RegenZone zone(String name) {
      return name == null ? null : this.zones.get(name.toLowerCase());
   }

   RegenZone zoneAt(Location l) {
      for (RegenZone z : this.zones.values()) {
         if (z.contains(l)) {
            return z;
         }
      }
      return null;
   }

   boolean hasZones() {
      return !this.zones.isEmpty();
   }

   RegenZone createZone(String name, Location a, Location b) {
      RegenZone z = new RegenZone(this, name);
      z.world = a.getWorld().getName();
      z.x1 = Math.min(a.getBlockX(), b.getBlockX());
      z.y1 = Math.min(a.getBlockY(), b.getBlockY());
      z.z1 = Math.min(a.getBlockZ(), b.getBlockZ());
      z.x2 = Math.max(a.getBlockX(), b.getBlockX());
      z.y2 = Math.max(a.getBlockY(), b.getBlockY());
      z.z2 = Math.max(a.getBlockZ(), b.getBlockZ());
      this.zones.put(name.toLowerCase(), z);
      return z;
   }

   void deleteZone(RegenZone z) {
      this.zones.remove(z.name.toLowerCase());
      z.delete();
   }

   // ───────────────────────── выделение ─────────────────────────

   Location[] sel(Player p) {
      return this.selections.computeIfAbsent(p.getUniqueId(), k -> new Location[2]);
   }

   /** @return {min, max} или null, если выделение неполное или в разных мирах */
   Location[] region(Player p) {
      Location[] s = this.sel(p);
      if (s[0] == null || s[1] == null || s[0].getWorld() != s[1].getWorld()) {
         return null;
      }
      Location lo = new Location(s[0].getWorld(), Math.min(s[0].getBlockX(), s[1].getBlockX()), Math.min(s[0].getBlockY(), s[1].getBlockY()), Math.min(s[0].getBlockZ(), s[1].getBlockZ()));
      Location hi = new Location(s[0].getWorld(), Math.max(s[0].getBlockX(), s[1].getBlockX()), Math.max(s[0].getBlockY(), s[1].getBlockY()), Math.max(s[0].getBlockZ(), s[1].getBlockZ()));
      return new Location[]{lo, hi};
   }

   ItemStack wand() {
      ItemStack it = T.item(Material.GOLDEN_AXE, "§6Топор ивентов", "§7ЛКМ - точка 1", "§7ПКМ - точка 2");
      var im = it.getItemMeta();
      im.getPersistentDataContainer().set(this.wandKey, PersistentDataType.BYTE, (byte)1);
      it.setItemMeta(im);
      return it;
   }

   boolean isWand(ItemStack it) {
      return it != null && it.getType() == Material.GOLDEN_AXE && it.hasItemMeta()
         && it.getItemMeta().getPersistentDataContainer().has(this.wandKey, PersistentDataType.BYTE);
   }

   /** Сохранить выделение как структуру (сундуки сохраняются пустыми). */
   String saveStructure(Player p, String name) {
      Location[] r = this.region(p);
      if (r == null) {
         return "Сначала выдели область топором (/event wand)";
      }
      int sx = r[1].getBlockX() - r[0].getBlockX() + 1;
      int sy = r[1].getBlockY() - r[0].getBlockY() + 1;
      int sz = r[1].getBlockZ() - r[0].getBlockZ() + 1;
      long vol = (long)sx * sy * sz;
      if (vol > this.getConfig().getLong("structure.max-blocks", 2000000L)) {
         return "Слишком большая область: " + vol + " блоков";
      }
      File f = new File(this.structDir(), T.safeFile(name) + ".bin");
      BlockJobs.Capture cap = new BlockJobs.Capture(r[0].getWorld(), r[0].getBlockX(), r[0].getBlockY(), r[0].getBlockZ(), sx, sy, sz);
      p.sendMessage(T.c("§7Снимаю структуру §f" + name + " §7(" + vol + " блоков)..."));
      Sliced.run(this, cap, () -> {
         Structure s = cap.out.build();
         Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
               s.write(f);
               p.sendMessage(T.c("§aСтруктура §f" + name + " §aсохранена: " + sx + "x" + sy + "x" + sz));
            } catch (IOException e) {
               p.sendMessage(T.c("§cНе удалось сохранить: " + e.getMessage()));
            }
         });
      }, () -> p.sendMessage(T.c("§cОшибка при снятии структуры")));
      return null;
   }

   List<String> structures() {
      List<String> l = new ArrayList<>();
      File[] fs = this.structDir().listFiles((d, n) -> n.endsWith(".bin"));
      if (fs != null) {
         for (File f : fs) {
            l.add(f.getName().substring(0, f.getName().length() - 4));
         }
      }
      l.sort(String.CASE_INSENSITIVE_ORDER);
      return l;
   }
}
