package ru.events;

import java.util.List;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/** Порционные задачи над блоками: вставка структуры (с одновременным бэкапом старых блоков) и снимок области. */
final class BlockJobs {
   private BlockJobs() {
   }

   /** Ставит структуру с угла (ox,oy,oz). Если backup != null - запоминает, что стояло раньше. */
   static final class Place implements Sliced.Step {
      private final World w;
      private final int ox;
      private final int oy;
      private final int oz;
      private final Structure st;
      private final Structure.Builder backup;
      private final List<int[]> containers;
      private int i;
      private int limit = Integer.MAX_VALUE;

      Place(World w, int ox, int oy, int oz, Structure st, Structure.Builder backup, List<int[]> containers) {
         this.w = w;
         this.ox = ox;
         this.oy = oy;
         this.oz = oz;
         this.st = st;
         this.backup = backup;
         this.containers = containers;
      }

      int progress() {
         return this.i;
      }

      Place limit(int n) {
         this.limit = n;
         return this;
      }

      @Override
      public boolean run(long deadline) {
         int total = Math.min(this.limit, this.st.total());
         int sx = this.st.sx;
         int sz = this.st.sz;
         int layer = sx * sz;
         while (this.i < total) {
            int x = this.i % sx;
            int z = this.i / sx % sz;
            int y = this.i / layer;
            Block b = this.w.getBlockAt(this.ox + x, this.oy + y, this.oz + z);
            BlockData old = b.getBlockData();
            if (this.backup != null) {
               this.backup.set(this.i, old);
            }
            int pi = this.st.data[this.i];
            BlockData nd = this.st.bd(pi);
            if (!old.equals(nd)) {
               b.setBlockData(nd, false);
            }
            if (this.containers != null && this.st.isContainer(pi)) {
               this.containers.add(new int[]{this.ox + x, this.oy + y, this.oz + z});
            }
            this.i++;
            if ((this.i & 63) == 0 && System.nanoTime() > deadline) {
               return false;
            }
         }
         return true;
      }
   }

   /** Снимок области (включая воздух). */
   static final class Capture implements Sliced.Step {
      private final World w;
      private final int x0;
      private final int y0;
      private final int z0;
      final Structure.Builder out;
      private int i;

      Capture(World w, int x0, int y0, int z0, int sx, int sy, int sz) {
         this.w = w;
         this.x0 = x0;
         this.y0 = y0;
         this.z0 = z0;
         this.out = new Structure.Builder(sx, sy, sz);
      }

      @Override
      public boolean run(long deadline) {
         int total = this.out.data.length;
         int sx = this.out.sx;
         int sz = this.out.sz;
         int layer = sx * sz;
         while (this.i < total) {
            int x = this.i % sx;
            int z = this.i / sx % sz;
            int y = this.i / layer;
            this.out.set(this.i, this.w.getBlockAt(this.x0 + x, this.y0 + y, this.z0 + z).getBlockData());
            this.i++;
            if ((this.i & 63) == 0 && System.nanoTime() > deadline) {
               return false;
            }
         }
         return true;
      }
   }
}
