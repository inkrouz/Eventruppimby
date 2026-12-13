package ru.events;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Один запущенный ивент: постройка, общие сундуки с лутом, голограмма, отсчёт и откат местности. */
final class ActiveEvent {
   enum State { PLACING, COUNTDOWN, OPEN, ENDING }

   /** Холдер общего инвентаря сундука: по нему слушатель понимает, что это лут ивента. */
   static final class LootHolder implements InventoryHolder {
      final ActiveEvent ev;
      Inventory inv;

      LootHolder(ActiveEvent ev) {
         this.ev = ev;
      }

      @Override
      public Inventory getInventory() {
         return this.inv;
      }
   }

   static final class Cont {
      final int x;
      final int y;
      final int z;
      final Inventory inv;
      final LootHolder holder;

      Cont(int x, int y, int z, Inventory inv, LootHolder holder) {
         this.x = x;
         this.y = y;
         this.z = z;
         this.inv = inv;
         this.holder = holder;
      }
   }

   final EventsPlugin pl;
   final EventDef d;
   final World w;
   final int ox;
   final int oy;
   final int oz;
   final int sx;
   final int sy;
   final int sz;
   final int cx;
   final int cy;
   final int cz;
   final String id;
   State state = State.PLACING;
   int left;
   private Structure backup;
   private final List<Cont> conts = new ArrayList<>();
   private final Map<Long, Cont> byPos = new HashMap<>();
   private final List<ArmorStand> holo = new ArrayList<>();
   private final List<long[]> tickets = new ArrayList<>();
   private String lastHolo = "";
   private boolean stopAfterPlace;
   private Structure.Builder pendingBackup;
   private BlockJobs.Place pendingPlace;

   ActiveEvent(EventsPlugin pl, EventDef d, World w, int ox, int oy, int oz, int sx, int sy, int sz) {
      this.pl = pl;
      this.d = d;
      this.w = w;
      this.ox = ox;
      this.oy = oy;
      this.oz = oz;
      this.sx = sx;
      this.sy = sy;
      this.sz = sz;
      this.cx = ox + sx / 2;
      this.cy = oy + sy;
      this.cz = oz + sz / 2;
      this.id = T.safeFile(d.name) + "-" + System.currentTimeMillis();
   }

   Map<String, String> vars() {
      Map<String, String> m = new HashMap<>();
      m.put("title", this.d.title);
      m.put("name", this.d.name);
      m.put("place", this.d.place.isEmpty() ? this.w.getName() : this.d.place);
      m.put("world", this.w.getName());
      m.put("x", String.valueOf(this.cx));
      m.put("y", String.valueOf(this.cy));
      m.put("z", String.valueOf(this.cz));
      m.put("time", T.time(this.left));
      return m;
   }

   boolean covers(Location l, int pad) {
      if (l.getWorld() != this.w) {
         return false;
      }
      int x = l.getBlockX();
      int y = l.getBlockY();
      int z = l.getBlockZ();
      return x >= this.ox - pad && x < this.ox + this.sx + pad
         && y >= this.oy - pad && y < this.oy + this.sy + pad
         && z >= this.oz - pad && z < this.oz + this.sz + pad;
   }

   boolean protects(Location l) {
      return this.d.protectRadius > 0 && this.covers(l, this.d.protectRadius);
   }

   Cont contAt(int x, int y, int z) {
      return this.byPos.get(T.pack(x, y, z));
   }

   // ───────────────────────── запуск ─────────────────────────

   void begin(Structure st, int delaySec) {
      this.left = delaySec;
      int tcx0 = this.ox >> 4;
      int tcx1 = (this.ox + this.sx - 1) >> 4;
      int tcz0 = this.oz >> 4;
      int tcz1 = (this.oz + this.sz - 1) >> 4;
      for (int cxx = tcx0; cxx <= tcx1; cxx++) {
         for (int czz = tcz0; czz <= tcz1; czz++) {
            this.w.addPluginChunkTicket(cxx, czz, this.pl);
            this.tickets.add(new long[]{cxx, czz});
         }
      }
      List<java.util.concurrent.CompletableFuture<?>> fs = new ArrayList<>();
      for (int cxx = tcx0; cxx <= tcx1; cxx++) {
         for (int czz = tcz0; czz <= tcz1; czz++) {
            fs.add(this.w.getChunkAtAsync(cxx, czz, true));
         }
      }
      // чанки под постройкой грузятся асинхронно, и только потом начинается порционная вставка
      java.util.concurrent.CompletableFuture.allOf(fs.toArray(new java.util.concurrent.CompletableFuture[0]))
         .whenComplete((v, ex) -> Bukkit.getScheduler().runTask(this.pl, () -> this.startPlace(st)));
   }

   private void startPlace(Structure st) {
      if (!this.pl.isEnabled()) {
         return;
      }
      if (this.stopAfterPlace) {
         this.state = State.ENDING;
         this.releaseTickets();
         this.pl.eventEnded(this);
         return;
      }
      List<int[]> cs = new ArrayList<>();
      Structure.Builder bk = new Structure.Builder(this.sx, this.sy, this.sz);
      BlockJobs.Place place = new BlockJobs.Place(this.w, this.ox, this.oy, this.oz, st, bk, cs);
      this.pendingBackup = bk;
      this.pendingPlace = place;
      Sliced.run(this.pl, place, () -> {
         this.pendingPlace = null;
         this.backup = bk.build();
         this.persist();
         this.liftPlayers();
         this.makeContainers(cs);
         this.state = State.COUNTDOWN;
         if (this.stopAfterPlace) {
            this.end(true);
            return;
         }
         this.pl.notifyEvent(this, "start");
         if (this.left <= 0) {
            this.open();
         } else {
            this.updateHolo(true);
         }
      }, () -> this.abort("ошибка при постройке"));
   }

   private void abort(String why) {
      this.pl.getLogger().warning("[" + this.d.name + "] ивент отменён: " + why);
      if (this.backup != null) {
         this.end(true);
      } else {
         this.releaseTickets();
         this.pl.eventEnded(this);
      }
   }

   private void makeContainers(List<int[]> cs) {
      for (int[] p : cs) {
         LootHolder h = new LootHolder(this);
         Inventory inv = Bukkit.createInventory(h, 27, T.c(this.d.title));
         h.inv = inv;
         Cont c = new Cont(p[0], p[1], p[2], inv, h);
         this.conts.add(c);
         this.byPos.put(T.pack(p[0], p[1], p[2]), c);
      }
   }

   private void liftPlayers() {
      for (Player p : this.w.getPlayers()) {
         Location l = p.getLocation();
         if (this.covers(l, 0) && (l.getBlock().getType().isSolid() || l.clone().add(0, 1, 0).getBlock().getType().isSolid())) {
            p.teleport(new Location(this.w, l.getX(), this.oy + this.sy + 1, l.getZ(), l.getYaw(), l.getPitch()));
         }
      }
   }

   // ───────────────────────── состояния ─────────────────────────

   void tick() {
      if (this.state == State.COUNTDOWN) {
         this.left--;
         if (this.left <= 0) {
            this.open();
         } else {
            this.updateHolo(false);
         }
      } else if (this.state == State.OPEN) {
         this.left--;
         if (this.left <= 0) {
            this.end(false);
            return;
         }
         if (this.d.finishWhenEmpty && this.allEmpty()) {
            this.end(false);
            return;
         }
         this.updateHolo(false);
      }
   }

   private boolean allEmpty() {
      for (Cont c : this.conts) {
         if (!c.inv.isEmpty()) {
            return false;
         }
      }
      return true;
   }

   private void open() {
      ThreadLocalRandom r = ThreadLocalRandom.current();
      for (Cont c : this.conts) {
         List<ItemStack> out = new ArrayList<>();
         for (LootSet s : this.d.sets) {
            s.roll(out);
         }
         Collections.shuffle(out, r);
         List<Integer> free = new ArrayList<>();
         for (int i = 0; i < c.inv.getSize(); i++) {
            free.add(i);
         }
         Collections.shuffle(free, r);
         for (int i = 0; i < out.size() && i < free.size(); i++) {
            c.inv.setItem(free.get(i), out.get(i));
         }
      }
      this.state = State.OPEN;
      this.left = this.d.duration;
      this.pl.notifyEvent(this, "open");
      this.updateHolo(true);
   }

   /** Конец: закрыть меню, убрать голограмму, вернуть местность. silent - без объявления. */
   void end(boolean silent) {
      if (this.state == State.ENDING) {
         return;
      }
      if (this.state == State.PLACING) {
         // постройка ещё идёт: остановим сразу после неё, чтобы не оставить недострой без бэкапа
         this.stopAfterPlace = true;
         return;
      }
      this.state = State.ENDING;
      this.closeAll();
      this.removeHolo();
      if (!silent) {
         this.pl.notifyEvent(this, "end");
      }
      if (this.backup == null) {
         this.releaseTickets();
         this.pl.eventEnded(this);
         return;
      }
      Sliced.run(this.pl, new BlockJobs.Place(this.w, this.ox, this.oy, this.oz, this.backup, null, null), () -> {
         this.liftPlayers();
         this.finish();
      }, () -> this.pl.getLogger().severe("[" + this.d.name + "] не удалось откатить местность, бэкап остался в backups/" + this.id + ".bin"));
   }

   private void finish() {
      this.deleteFiles();
      this.releaseTickets();
      this.pl.eventEnded(this);
   }

   /** Остановка сервера/плагина: откат сразу, без порций. */
   void shutdown() {
      if (this.state == State.ENDING && this.backup == null) {
         return;
      }
      this.state = State.ENDING;
      this.closeAll();
      this.removeHolo();
      if (this.backup == null && this.pendingPlace != null) {
         // выключение посреди постройки: откатываем только то, что успели поставить
         try {
            int n = this.pendingPlace.progress();
            new BlockJobs.Place(this.w, this.ox, this.oy, this.oz, this.pendingBackup.build(), null, null).limit(n).run(Long.MAX_VALUE);
         } catch (Throwable t) {
            this.pl.getLogger().severe("[" + this.d.name + "] не удалось откатить недостроенный ивент: " + t);
         }
      }
      if (this.backup != null) {
         try {
            new BlockJobs.Place(this.w, this.ox, this.oy, this.oz, this.backup, null, null).run(Long.MAX_VALUE);
            this.deleteFiles();
         } catch (Throwable t) {
            this.pl.getLogger().severe("[" + this.d.name + "] откат при выключении не удался, будет доделан при запуске: " + t);
         }
      }
      this.releaseTickets();
   }

   private void closeAll() {
      for (Cont c : this.conts) {
         for (HumanEntity h : new ArrayList<>(c.inv.getViewers())) {
            h.closeInventory();
         }
         c.inv.clear();
      }
   }

   private void releaseTickets() {
      for (long[] t : this.tickets) {
         this.w.removePluginChunkTicket((int)t[0], (int)t[1], this.pl);
      }
      this.tickets.clear();
   }

   // ───────────────────────── взаимодействие ─────────────────────────

   void interact(Player p, Cont c) {
      if (this.state == State.OPEN) {
         p.openInventory(c.inv);
      } else if (this.state == State.COUNTDOWN) {
         p.sendMessage(T.c(T.fill(this.pl.getConfig().getString("messages.locked", "§cЕщё закрыто, откроется через §e{time}"), this.vars())));
      }
   }

   // ───────────────────────── голограмма ─────────────────────────

   private void updateHolo(boolean force) {
      if (this.conts.isEmpty() || this.state == State.ENDING || this.state == State.PLACING) {
         return;
      }
      boolean cd = this.state == State.COUNTDOWN;
      String key = cd ? "countdown" : "open";
      List<String> lines = new ArrayList<>();
      lines.add(T.fill(this.pl.getConfig().getString("hologram." + key + "-title", "{title}"), this.vars()));
      lines.add(T.fill(this.pl.getConfig().getString("hologram." + key + "-text", "{time}"), this.vars()));
      String sig = String.join("\n", lines);
      if (!force && sig.equals(this.lastHolo) && !this.holo.isEmpty()) {
         return;
      }
      this.lastHolo = sig;
      Cont c = this.conts.get(0);
      double h = this.pl.getConfig().getDouble("hologram.height", 1.6);
      if (this.holo.size() != lines.size() || this.holo.stream().anyMatch(a -> !a.isValid())) {
         this.removeHolo();
         for (int i = 0; i < lines.size(); i++) {
            double y = c.y + h + (lines.size() - 1 - i) * 0.28;
            ArmorStand a = this.w.spawn(new Location(this.w, c.x + 0.5, y, c.z + 0.5), ArmorStand.class, s -> {
               s.setVisible(false);
               s.setMarker(true);
               s.setGravity(false);
               s.setInvulnerable(true);
               s.setSmall(true);
               s.setPersistent(false);
               s.setCustomNameVisible(true);
            });
            this.holo.add(a);
         }
      }
      for (int i = 0; i < lines.size(); i++) {
         this.holo.get(i).customName(T.c(lines.get(i)));
      }
   }

   private void removeHolo() {
      for (ArmorStand a : this.holo) {
         a.remove();
      }
      this.holo.clear();
   }

   // ───────────────────────── файлы (на случай падения сервера) ─────────────────────────

   private File backupFile() {
      return new File(this.pl.backupDir(), this.id + ".bin");
   }

   private File stateFile() {
      return new File(this.pl.activeDir(), this.id + ".yml");
   }

   private void persist() {
      Structure bk = this.backup;
      File bf = this.backupFile();
      File sf = this.stateFile();
      YamlConfiguration y = new YamlConfiguration();
      y.set("event", this.d.name);
      y.set("world", this.w.getName());
      y.set("ox", this.ox);
      y.set("oy", this.oy);
      y.set("oz", this.oz);
      Bukkit.getScheduler().runTaskAsynchronously(this.pl, () -> {
         try {
            bk.write(bf);
            y.save(sf);
         } catch (Exception e) {
            this.pl.getLogger().warning("Не удалось сохранить бэкап ивента: " + e.getMessage());
         }
      });
   }

   private void deleteFiles() {
      File bf = this.backupFile();
      File sf = this.stateFile();
      if (!this.pl.isEnabled()) {
         bf.delete();
         sf.delete();
         return;
      }
      Bukkit.getScheduler().runTaskAsynchronously(this.pl, () -> {
         bf.delete();
         sf.delete();
      });
   }

   /** Откат ивентов, оставшихся после падения сервера. */
   static void recover(EventsPlugin pl) {
      File[] fs = pl.activeDir().listFiles((dir, n) -> n.endsWith(".yml"));
      if (fs == null) {
         return;
      }
      for (File f : fs) {
         YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
         World w = Bukkit.getWorld(y.getString("world", ""));
         File bf = new File(pl.backupDir(), f.getName().replace(".yml", ".bin"));
         if (w == null || !bf.exists()) {
            continue;
         }
         try {
            Structure bk = Structure.read(bf);
            int ox = y.getInt("ox");
            int oy = y.getInt("oy");
            int oz = y.getInt("oz");
            pl.getLogger().info("Откатываю ивент, оставшийся после выключения: " + y.getString("event"));
            Sliced.run(pl, new BlockJobs.Place(w, ox, oy, oz, bk, null, null), () -> {
               f.delete();
               bf.delete();
            }, null);
         } catch (Exception e) {
            pl.getLogger().warning("Не удалось прочитать бэкап " + bf.getName() + ": " + e.getMessage());
         }
      }
   }

   static boolean isContainerBlock(Material m) {
      return Structure.containerType(m);
   }
}
