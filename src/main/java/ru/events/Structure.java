package ru.events;

import cn.nukkit.block.Block;
import cn.nukkit.level.Level;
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
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class Structure {
   public int sx;
   public int sy;
   public int sz;
   public int[] blocks = new int[0];
   public String world = "";
   public int ox;
   public int oy;
   public int oz;

   public int count() {
      return this.blocks.length / 5;
   }

   public static Structure capture(Level lv, int x1, int y1, int z1, int x2, int y2, int z2) {
      Structure s = new Structure();
      s.sx = x2 - x1 + 1;
      s.sy = y2 - y1 + 1;
      s.sz = z2 - z1 + 1;
      int[] arr = new int[s.sx * s.sy * s.sz * 5];
      int i = 0;

      for (int y = y1; y <= y2; y++) {
         for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
               arr[i++] = x - x1;
               arr[i++] = y - y1;
               arr[i++] = z - z1;
               arr[i++] = lv.getBlockIdAt(x, y, z);
               arr[i++] = lv.getBlockDataAt(x, y, z);
            }
         }
      }

      s.blocks = arr;
      return s;
   }

   private void put(Level lv, int ox, int oy, int oz, int i) {
      int k = i * 5;
      int x = ox + this.blocks[k];
      int y = oy + this.blocks[k + 1];
      int z = oz + this.blocks[k + 2];
      int id = this.blocks[k + 3];
      int meta = this.blocks[k + 4];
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
      try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream(f))))) {
         o.writeUTF(this.world == null ? "" : this.world);
         o.writeInt(this.ox);
         o.writeInt(this.oy);
         o.writeInt(this.oz);
         o.writeInt(this.sx);
         o.writeInt(this.sy);
         o.writeInt(this.sz);
         o.writeInt(this.blocks.length);

         for (int v : this.blocks) {
            o.writeInt(v);
         }
      }
   }

   public static Structure load(File f) {
      if (!f.exists()) {
         return null;
      } else {
         try {
            Structure var8;
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(new BufferedInputStream(new FileInputStream(f))))) {
               Structure s = new Structure();
               s.world = in.readUTF();
               s.ox = in.readInt();
               s.oy = in.readInt();
               s.oz = in.readInt();
               s.sx = in.readInt();
               s.sy = in.readInt();
               s.sz = in.readInt();
               int n = in.readInt();
               s.blocks = new int[n];

               for (int i = 0; i < n; i++) {
                  s.blocks[i] = in.readInt();
               }

               var8 = s;
            }

            return var8;
         } catch (Exception var7) {
            return null;
         }
      }
   }
}
