package ru.events;

import cn.nukkit.block.Block;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.scheduler.Task;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Снимок области. Хранится компактно: один long на блок (id << 32 | meta), координаты считаются
 * из индекса (порядок обхода y -> x -> z). 8 байт на блок вместо 20 у старого формата,
 * поэтому можно сохранять большие области. Старые файлы .evs читаются как раньше.
 */
public class Structure {
   public int sx;
   public int sy;
   public int sz;
   /** id << 32 | meta, индекс = (y * sx + x) * sz + z */
   private long[] data = new long[0];
   /** null = весь параллелепипед; false = вне выделения, это не воздух. */
   private BitSet mask;
   private int solidCount;
   public String world = "";
   public int ox;
   public int oy;
   public int oz;

   public int count() {
      return this.data.length;
   }

   public int solidCount() {
      return this.solidCount;
   }

   public int selectedCount() {
      return this.mask == null ? this.count() : this.mask.cardinality();
   }

   public boolean includes(int i) {
      return this.mask == null || this.mask.get(i);
   }

   public boolean contains(int x, int y, int z) {
      return x >= 0 && x < this.sx && y >= 0 && y < this.sy && z >= 0 && z < this.sz
         && this.includes((y * this.sx + x) * this.sz + z);
   }

   public int rx(int i) {
      return i / this.sz % this.sx;
   }

   public int ry(int i) {
      return i / (this.sz * this.sx);
   }

   public int rz(int i) {
      return i % this.sz;
   }

   public int id(int i) {
      return (int)(this.data[i] >>> 32);
   }

   public int meta(int i) {
      return (int)this.data[i];
   }

   public static long pack(int id, int meta) {
      return (long)id << 32 | (long)meta & 0xFFFFFFFFL;
   }

   /** снимок области: читает блоки напрямую из чанков (в разы быстрее, чем Level.getBlockIdAt) */
   static Structure capture(Level lv, int x1, int y1, int z1, int x2, int y2, int z2, BitSet mask) {
      Structure s = new Structure();
      s.world = lv.getName();
      s.ox = x1;
      s.oy = y1;
      s.oz = z1;
      s.mask = mask;
      s.sx = x2 - x1 + 1;
      s.sy = y2 - y1 + 1;
      s.sz = z2 - z1 + 1;
      long[] arr = new long[s.sx * s.sy * s.sz];
      for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) {
         for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
            FullChunk ch = null;
            boolean lookedUp = false;
            int ax = Math.max(x1, cx << 4), bx = Math.min(x2, (cx << 4) + 15);
            int az = Math.max(z1, cz << 4), bz = Math.min(z2, (cz << 4) + 15);
            for (int x = ax; x <= bx; x++) {
               for (int z = az; z <= bz; z++) {
                  for (int y = y1; y <= y2; y++) {
                     int i = ((y - y1) * s.sx + (x - x1)) * s.sz + (z - z1);
                     if (!s.includes(i)) {
                        continue;
                     }
                     if (!lookedUp) {
                        ch = lv.getChunk(cx, cz, true);
                        lookedUp = true;
                     }
                     int id, meta;
                     if (ch != null) {
                        id = ch.getBlockId(x & 15, y, z & 15);
                        meta = ch.getBlockData(x & 15, y, z & 15);
                     } else {
                        id = lv.getBlockIdAt(x, y, z);
                        meta = lv.getBlockDataAt(x, y, z);
                     }
                     if (id != 0) {
                        s.solidCount++;
                     }
                     arr[i] = pack(id, meta);
                  }
               }
            }
         }
      }
      s.data = arr;
      return s;
   }

   static Structure captureBackup(Level lv, int x, int y, int z, Structure template) {
      return capture(lv, x, y, z, x + template.sx - 1, y + template.sy - 1, z + template.sz - 1, template.mask);
   }

   private int indexAt(int x, int y, int z) {
      return ((y - this.oy) * this.sx + (x - this.ox)) * this.sz + (z - this.oz);
   }

   /** Воздух, связанный с точкой входа, и один слой прилегающего рельефа. */
   boolean addCave(BitSet result, int[] b, int[] preferred) {
      int seed = -1;
      if (preferred[0] >= b[0] && preferred[0] <= b[3] && preferred[1] >= b[1] && preferred[1] <= b[4]
         && preferred[2] >= b[2] && preferred[2] <= b[5]) {
         int i = this.indexAt(preferred[0], preferred[1], preferred[2]);
         if (this.id(i) == 0) {
            seed = i;
         }
      }
      if (seed < 0) {
         // Если игрок снаружи — ищем ближайший воздух под потолком, не открытое небо.
         long best = Long.MAX_VALUE;
         for (int x = b[0]; x <= b[3]; x++) {
            for (int z = b[2]; z <= b[5]; z++) {
               boolean roof = false;
               for (int y = b[4]; y >= b[1]; y--) {
                  int i = this.indexAt(x, y, z);
                  if (this.id(i) != 0) {
                     roof = true;
                  } else if (roof) {
                     long distance = Math.abs((long)x - preferred[0]) + Math.abs((long)y - preferred[1])
                        + Math.abs((long)z - preferred[2]);
                     if (distance < best) {
                        seed = i;
                        best = distance;
                     }
                  }
               }
            }
         }
      }
      if (seed < 0) {
         return false;
      }

      BitSet visited = new BitSet(this.count());
      java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
      int[] dx = {-1, 1, 0, 0, 0, 0};
      int[] dy = {0, 0, -1, 1, 0, 0};
      int[] dz = {0, 0, 0, 0, -1, 1};
      queue.add(seed);
      visited.set(seed);
      result.set(seed);
      while (!queue.isEmpty()) {
         int i = queue.remove();
         int x = this.ox + this.rx(i), y = this.oy + this.ry(i), z = this.oz + this.rz(i);
         for (int k = 0; k < 6; k++) {
            int nx = x + dx[k], ny = y + dy[k], nz = z + dz[k];
            if (nx < b[0] || nx > b[3] || ny < b[1] || ny > b[4] || nz < b[2] || nz > b[5]) {
               continue;
            }
            int next = this.indexAt(nx, ny, nz);
            if (!visited.get(next)) {
               visited.set(next);
               result.set(next);
               if (this.id(next) == 0) {
                  queue.add(next);
               }
            }
         }
      }
      return true;
   }

   void applyMask(BitSet mask) {
      this.mask = mask;
      this.solidCount = 0;
      for (int i = 0; i < this.count(); i++) {
         if (!mask.get(i)) {
            this.data[i] = 0;
         } else if (this.id(i) != 0) {
            this.solidCount++;
         }
      }
   }

   private void put(Level lv, int ox, int oy, int oz, int i) {
      if (!this.includes(i)) {
         return;
      }
      int x = ox + this.rx(i);
      int y = oy + this.ry(i);
      int z = oz + this.rz(i);
      int id = this.id(i);
      int meta = this.meta(i);
      if (lv.getBlockIdAt(x, y, z) != id || lv.getBlockDataAt(x, y, z) != meta) {
         lv.setBlock(new Vector3((double)x, (double)y, (double)z), Block.get(id, meta), true, false);
      }
   }

   public void placeNow(Level lv, int ox, int oy, int oz) {
      for (int i = 0; i < this.count(); i++) {
         this.put(lv, ox, oy, oz, i);
      }
   }

   public void placeAsync(EventsPlugin pl, final Level lv, final int ox, final int oy, final int oz, int perTick, final Runnable done) {
      this.placeAsync(pl, lv, ox, oy, oz, perTick, () -> true, done);
   }

   public void placeAsync(EventsPlugin pl, final Level lv, final int ox, final int oy, final int oz,
                          int perTick, final BooleanSupplier keepPlacing, final Runnable done) {
      final int total = this.count();
      final int per = Math.max(100, perTick);
      if (total == 0) {
         if (done != null) {
            done.run();
         }
      } else {
         pl.getServer().getScheduler().scheduleRepeatingTask(pl, new Task() {
            int i = 0;

            public void onRun(int tick) {
               if (!keepPlacing.getAsBoolean()) {
                  this.cancel();
                  return;
               }
               for (int end = Math.min(this.i + per, total); this.i < end; this.i++) {
                  Structure.this.put(lv, ox, oy, oz, this.i);
               }

               if (this.i >= total) {
                  this.cancel();
                  if (done != null) {
                     done.run();
                  }
               }
            }
         }, 1);
      }
   }

   public void save(File f) throws IOException {
      try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream(f), 1 << 16), 1 << 16))) {
         o.writeUTF(this.world == null ? "" : this.world);
         o.writeInt(this.ox);
         o.writeInt(this.oy);
         o.writeInt(this.oz);
         o.writeInt(this.sx);
         o.writeInt(this.sy);
         o.writeInt(this.sz);
         o.writeInt(this.mask == null ? -2 : -3);
         o.writeInt(this.data.length);
         if (this.mask != null) {
            byte[] flags = this.mask.toByteArray();
            o.writeInt(flags.length);
            o.write(flags);
         }
         // id и meta отдельными потоками: так gzip сжимает заметно лучше
         for (long v : this.data) {
            o.writeShort((int)(v >>> 32));
         }
         for (long v : this.data) {
            o.writeInt((int)v);
         }
      }
   }

   public static Structure load(File f) {
      if (!f.exists()) {
         return null;
      }
      try (DataInputStream in = new DataInputStream(new GZIPInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16), 1 << 16))) {
         Structure s = new Structure();
         s.world = in.readUTF();
         s.ox = in.readInt();
         s.oy = in.readInt();
         s.oz = in.readInt();
         s.sx = in.readInt();
         s.sy = in.readInt();
         s.sz = in.readInt();
         int n = in.readInt();
         long[] d;
         if (n == -2 || n == -3) {
            int c = in.readInt();
            if (n == -3) {
               int size = in.readInt();
               if (size < 0 || size > (c + 7L) / 8) {
                  return null;
               }
               byte[] flags = new byte[size];
               in.readFully(flags);
               s.mask = BitSet.valueOf(flags);
               if (s.mask.length() > c) {
                  return null;
               }
            }
            d = new long[c];
            for (int i = 0; i < c; i++) {
               d[i] = (long)(in.readShort() & 0xFFFF) << 32;
            }
            for (int i = 0; i < c; i++) {
               d[i] |= (long)in.readInt() & 0xFFFFFFFFL;
            }
         } else {
            // старый формат: по 5 int на блок (x, y, z, id, meta)
            d = new long[s.sx * s.sy * s.sz];
            for (int k = 0; k + 4 < n; k += 5) {
               int x = in.readInt(), y = in.readInt(), z = in.readInt(), id = in.readInt(), meta = in.readInt();
               d[(y * s.sx + x) * s.sz + z] = pack(id, meta);
            }
         }
         s.data = d;
         for (int i = 0; i < d.length; i++) {
            if (s.includes(i) && s.id(i) != 0) {
               s.solidCount++;
            }
         }
         return s;
      } catch (Exception e) {
         return null;
      }
   }
}
