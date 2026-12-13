package ru.events;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/**
 * Зона регенерации. Меняется только то, что игроки реально поменяли: первое изменение блока запоминается
 * (прежний BlockData), откат идёт порциями по загруженным чанкам. Раз в несколько циклов - полная сверка со снимком.
 */
final class RegenZone {
   final EventsPlugin pl;
   String name;
   String title;
   String world;
   int x1;
   int y1;
   int z1;
   int x2;
   int y2;
   int z2;
   int every = 300;
   int warn = 10;
   boolean clearItems = true;
   Structure snap;
   /** чанк -> (блок -> прежнее состояние) */
   private final Map<Long, Map<Long, BlockData>> changed = new HashMap<>();
   private int timer;
   private int cycles;
   private boolean busy;
   private boolean warned;

   RegenZone(EventsPlugin pl, String name) {
      this.pl = pl;
      this.name = name;
      this.title = "§a" + name;
      this.timer = this.every;
   }

   World w() {
      return this.pl.getServer().getWorld(this.world);
   }

   boolean contains(Location l) {
      return l.getWorld() != null && l.getWorld().getName().equals(this.world)
         && l.getBlockX() >= this.x1 && l.getBlockX() <= this.x2
         && l.getBlockY() >= this.y1 && l.getBlockY() <= this.y2
         && l.getBlockZ() >= this.z1 && l.getBlockZ() <= this.z2;
   }

   int pending() {
      int n = 0;
      for (Map<Long, BlockData> m : this.changed.values()) {
         n += m.size();
      }
      return n;
   }

   /** Запомнить прежнее состояние блока до первого изменения. */
   void record(Block b, BlockData original) {
      if (this.busy || !this.contains(b.getLocation())) {
         return;
      }
      long ck = T.chunkKey(b.getX() >> 4, b.getZ() >> 4);
      this.changed.computeIfAbsent(ck, k -> new HashMap<>()).putIfAbsent(T.pack(b.getX(), b.getY(), b.getZ()), original);
   }

   void record(Block b) {
      this.record(b, b.getBlockData());
   }

   // ───────────────────────── цикл ─────────────────────────

   void tick() {
      if (this.busy || this.snap == null) {
         return;
      }
      this.timer--;
      if (!this.warned && this.timer <= this.warn && this.timer > 0 && this.pending() > 0) {
         this.warned = true;
         this.notifyNear("warn", this.timer);
      }
      if (this.timer <= 0) {
         this.restore(false);
      }
   }

   void restore(boolean manual) {
      World w = this.w();
      if (w == null || this.busy) {
         return;
      }
      this.busy = true;
      this.cycles++;
      int fullEvery = Math.max(1, this.pl.getConfig().getInt("regen.full-check-every", 6));
      boolean full = manual || this.cycles % fullEvery == 0;
      List<Sliced.Step> steps = new ArrayList<>();
      steps.add(this.changedStep(w));
      if (full) {
         steps.add(this.fullStep(w));
      }
      ArrayDeque<Sliced.Step> q = new ArrayDeque<>(steps);
      Sliced.run(this.pl, dl -> {
         while (!q.isEmpty()) {
            if (!q.peek().run(dl)) {
               return false;
            }
            q.poll();
         }
         return true;
      }, () -> {
         this.afterRestore(w);
         this.finishCycle();
      }, this::finishCycle);
   }

   private void finishCycle() {
      this.busy = false;
      this.warned = false;
      this.timer = Math.max(5, this.every);
   }

   private void afterRestore(World w) {
      if (this.clearItems) {
         BoundingBox bb = new BoundingBox(this.x1, this.y1, this.z1, this.x2 + 1, this.y2 + 1, this.z2 + 1);
         for (Entity e : w.getNearbyEntities(bb, en -> en instanceof Item)) {
            e.remove();
         }
      }
      for (Player p : w.getPlayers()) {
         Location l = p.getLocation();
         if (this.contains(l) && (l.getBlock().getType().isSolid() || l.clone().add(0, 1, 0).getBlock().getType().isSolid())) {
            int y = l.getBlockY();
            while (y < this.y2 + 64 && (w.getBlockAt(l.getBlockX(), y, l.getBlockZ()).getType().isSolid()
               || w.getBlockAt(l.getBlockX(), y + 1, l.getBlockZ()).getType().isSolid())) {
               y++;
            }
            p.teleport(new Location(w, l.getX(), y, l.getZ(), l.getYaw(), l.getPitch()));
         }
      }
      this.notifyNear("done", 0);
   }

   private void notifyNear(String key, int sec) {
      World w = this.w();
      if (w == null) {
         return;
      }
      double r = this.pl.getConfig().getDouble("regen.notify-radius", 32.0);
      String msg = this.pl.getConfig().getString("regen.messages." + key, "");
      if (msg.isEmpty()) {
         return;
      }
      msg = msg.replace("{title}", this.title).replace("{sec}", String.valueOf(sec));
      BoundingBox bb = new BoundingBox(this.x1 - r, this.y1 - r, this.z1 - r, this.x2 + 1 + r, this.y2 + 1 + r, this.z2 + 1 + r);
      for (Player p : w.getPlayers()) {
         if (bb.contains(p.getLocation().toVector())) {
            p.sendMessage(T.c(msg));
         }
      }
   }

   /** возврат записанных изменений по загруженным чанкам */
   private Sliced.Step changedStep(World w) {
      ArrayDeque<Long> chunks = new ArrayDeque<>();
      for (long ck : this.changed.keySet()) {
         if (w.isChunkLoaded((int)(ck >> 32), (int)ck)) {
            chunks.add(ck);
         }
      }
      return dl -> {
         int n = 0;
         while (!chunks.isEmpty()) {
            long ck = chunks.peek();
            Map<Long, BlockData> m = this.changed.get(ck);
            if (m != null) {
               var it = m.entrySet().iterator();
               while (it.hasNext()) {
                  var e = it.next();
                  long k = e.getKey();
                  Block b = w.getBlockAt(T.ux(k), T.uy(k), T.uz(k));
                  if (!b.getBlockData().equals(e.getValue())) {
                     b.setBlockData(e.getValue(), false);
                  }
                  it.remove();
                  if ((++n & 63) == 0 && System.nanoTime() > dl) {
                     return false;
                  }
               }
               this.changed.remove(ck);
            }
            chunks.poll();
         }
         return true;
      };
   }

   /** полная сверка со снимком по загруженным чанкам (ловит то, что не отследили события: рост, огонь, распад листвы) */
   private Sliced.Step fullStep(World w) {
      Structure s = this.snap;
      int[] pos = {0, 0};
      return dl -> {
         int cols = s.sx * s.sz;
         int n = 0;
         while (pos[0] < cols) {
            int x = pos[0] % s.sx;
            int z = pos[0] / s.sx;
            int wx = this.x1 + x;
            int wz = this.z1 + z;
            if (pos[1] == 0 && !w.isChunkLoaded(wx >> 4, wz >> 4)) {
               pos[0]++;
               continue;
            }
            while (pos[1] < s.sy) {
               int y = pos[1];
               BlockData want = s.bd(s.data[(y * s.sz + z) * s.sx + x]);
               Block b = w.getBlockAt(wx, this.y1 + y, wz);
               if (!b.getBlockData().equals(want)) {
                  b.setBlockData(want, false);
               }
               pos[1]++;
               if ((++n & 127) == 0 && System.nanoTime() > dl) {
                  return false;
               }
            }
            pos[1] = 0;
            pos[0]++;
         }
         return true;
      };
   }

   // ───────────────────────── снимок и файлы ─────────────────────────

   void takeSnapshot(Runnable done) {
      World w = this.w();
      if (w == null) {
         return;
      }
      this.busy = true;
      BlockJobs.Capture cap = new BlockJobs.Capture(w, this.x1, this.y1, this.z1, this.x2 - this.x1 + 1, this.y2 - this.y1 + 1, this.z2 - this.z1 + 1);
      Sliced.run(this.pl, cap, () -> {
         this.snap = cap.out.build();
         this.changed.clear();
         this.busy = false;
         this.timer = this.every;
         this.save();
         if (done != null) {
            done.run();
         }
      }, () -> this.busy = false);
   }

   File yml() {
      return new File(this.pl.zonesDir(), T.safeFile(this.name) + ".yml");
   }

   File bin() {
      return new File(this.pl.zonesDir(), T.safeFile(this.name) + ".bin");
   }

   void save() {
      YamlConfiguration c = new YamlConfiguration();
      c.set("name", this.name);
      c.set("title", this.title);
      c.set("world", this.world);
      c.set("x1", this.x1);
      c.set("y1", this.y1);
      c.set("z1", this.z1);
      c.set("x2", this.x2);
      c.set("y2", this.y2);
      c.set("z2", this.z2);
      c.set("every", this.every);
      c.set("warn", this.warn);
      c.set("clearItems", this.clearItems);
      Structure s = this.snap;
      File y = this.yml();
      File b = this.bin();
      try {
         c.save(y);
         if (s != null) {
            s.write(b);
         }
      } catch (IOException e) {
         this.pl.getLogger().warning("Не удалось сохранить зону " + this.name + ": " + e.getMessage());
      }
   }

   void delete() {
      this.yml().delete();
      this.bin().delete();
   }

   static RegenZone load(EventsPlugin pl, File f) {
      YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
      String n = c.getString("name");
      if (n == null) {
         return null;
      }
      RegenZone z = new RegenZone(pl, n);
      z.title = c.getString("title", z.title);
      z.world = c.getString("world", "");
      z.x1 = c.getInt("x1");
      z.y1 = c.getInt("y1");
      z.z1 = c.getInt("z1");
      z.x2 = c.getInt("x2");
      z.y2 = c.getInt("y2");
      z.z2 = c.getInt("z2");
      z.every = Math.max(5, c.getInt("every", 300));
      z.warn = Math.max(0, c.getInt("warn", 10));
      z.clearItems = c.getBoolean("clearItems", true);
      z.timer = z.every;
      File b = z.bin();
      if (b.exists()) {
         try {
            z.snap = Structure.read(b);
         } catch (IOException e) {
            pl.getLogger().warning("Снимок зоны " + n + " не читается: " + e.getMessage());
         }
      }
      return z;
   }
}
