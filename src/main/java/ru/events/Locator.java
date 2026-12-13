package ru.events;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;

/**
 * Поиск места без лагов: за один шаг выбирается одна случайная точка, нужные чанки грузятся асинхронно
 * (getChunkAtAsync), проверка идёт только по уже загруженным чанкам. Главный поток никогда не ждёт генерацию мира.
 */
final class Locator {
   private final EventsPlugin pl;

   Locator(EventsPlugin pl) {
      this.pl = pl;
   }

   /** ok получает {x, y, z} - угол структуры (y уже с учётом смещения) */
   void find(EventDef d, World w, int sx, int sz, int sy, Consumer<int[]> ok, Consumer<String> fail) {
      if (w.getEnvironment() != World.Environment.NORMAL) {
         fail.accept("Случайные координаты работают только в обычном мире (не Незер и не Энд)");
         return;
      }
      this.attempt(0, d, w, sx, sz, sy, ok, fail);
   }

   private void attempt(int n, EventDef d, World w, int sx, int sz, int sy, Consumer<int[]> ok, Consumer<String> fail) {
      if (!this.pl.isEnabled()) {
         return;
      }
      int max = this.pl.getConfig().getInt("locate.attempts", 40);
      if (n >= max) {
         fail.accept("Не нашёл подходящее место за " + max + " попыток (вода, склоны или граница мира). Попробуй ещё раз или измени радиус");
         return;
      }
      ThreadLocalRandom r = ThreadLocalRandom.current();
      WorldBorder wb = w.getWorldBorder();
      double cx = d.hasCenter ? d.randCx : wb.getCenter().getX();
      double cz = d.hasCenter ? d.randCz : wb.getCenter().getZ();
      double maxR = d.randMax;
      double minR = Math.min(d.randMin, maxR - 1);
      double ang = r.nextDouble() * Math.PI * 2.0;
      double dist = Math.sqrt(minR * minR + r.nextDouble() * (maxR * maxR - minR * minR));
      int x0 = (int)Math.floor(cx + Math.cos(ang) * dist);
      int z0 = (int)Math.floor(cz + Math.sin(ang) * dist);
      int x1 = x0 + sx - 1;
      int z1 = z0 + sz - 1;
      int[][] pts = {{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}, {x0 + sx / 2, z0 + sz / 2}};
      int pad = 4;
      Location a = new Location(w, x0 - pad, 64, z0 - pad);
      Location b = new Location(w, x1 + pad, 64, z1 + pad);
      if (!wb.isInside(a) || !wb.isInside(b)) {
         this.later(n, d, w, sx, sz, sy, ok, fail);
         return;
      }
      List<CompletableFuture<?>> fs = new ArrayList<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (int[] p : pts) {
         if (seen.add(T.chunkKey(p[0] >> 4, p[1] >> 4))) {
            fs.add(w.getChunkAtAsync(p[0] >> 4, p[1] >> 4, true));
         }
      }
      CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).whenComplete((v, ex) -> Bukkit.getScheduler().runTask(this.pl, () -> {
         if (!this.pl.isEnabled()) {
            return;
         }
         if (ex != null) {
            this.later(n, d, w, sx, sz, sy, ok, fail);
            return;
         }
         int y = this.evaluate(d, w, pts);
         if (y == Integer.MIN_VALUE) {
            this.later(n, d, w, sx, sz, sy, ok, fail);
         } else {
            ok.accept(new int[]{x0, y + 1 + d.yOffset, z0});
         }
      }));
   }

   private void later(int n, EventDef d, World w, int sx, int sz, int sy, Consumer<int[]> ok, Consumer<String> fail) {
      Bukkit.getScheduler().runTaskLater(this.pl, () -> this.attempt(n + 1, d, w, sx, sz, sy, ok, fail), 1L);
   }

   /** @return высота земли под центром постройки или MIN_VALUE, если место не подходит */
   private int evaluate(EventDef d, World w, int[][] pts) {
      int min = Integer.MAX_VALUE;
      int max = Integer.MIN_VALUE;
      int maxSlope = this.pl.getConfig().getInt("locate.max-slope", 4);
      List<String> bad = this.pl.getConfig().getStringList("locate.avoid-biomes");
      for (int[] p : pts) {
         if (!w.isChunkLoaded(p[0] >> 4, p[1] >> 4)) {
            return Integer.MIN_VALUE;
         }
         int y = w.getHighestBlockYAt(p[0], p[1], HeightMap.MOTION_BLOCKING_NO_LEAVES);
         Block b = w.getBlockAt(p[0], y, p[1]);
         if (b.isLiquid() || b.isEmpty() || !b.getType().isSolid()) {
            return Integer.MIN_VALUE;
         }
         String biome = b.getBiome().getKey().getKey();
         for (String s : bad) {
            if (biome.contains(s)) {
               return Integer.MIN_VALUE;
            }
         }
         min = Math.min(min, y);
         max = Math.max(max, y);
      }
      if (max - min > maxSlope) {
         return Integer.MIN_VALUE;
      }
      int cx = pts[4][0];
      int cz = pts[4][1];
      double sep = this.pl.getConfig().getDouble("locate.min-distance-between-events", 150.0);
      for (ActiveEvent e : this.pl.activeEvents()) {
         if (e.w == w) {
            double dx = e.cx - cx;
            double dz = e.cz - cz;
            if (dx * dx + dz * dz < sep * sep) {
               return Integer.MIN_VALUE;
            }
         }
      }
      return max;
   }
}
