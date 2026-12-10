package ru.events;

public class EventPoint {
   public int x;
   public int y;
   public int z;
   public int id;
   public int meta;
   public int kind;
   public int extra = -1;

   public EventPoint(int x, int y, int z, int id, int meta, int kind) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.id = id;
      this.meta = meta;
      this.kind = kind;
   }

   public static int kindOf(int id) {
      if (id == 54 || id == 146) {
         return 1;
      } else if (id == 458 || id == 205 || id == 218) {
         return 2;
      } else {
         return id == 130 ? 3 : 0;
      }
   }

   public static boolean isShulker(int id) {
      return id == 205 || id == 218;
   }

   public boolean isChest() {
      return this.kind == 1;
   }

   public boolean isContainer() {
      return this.kind == 1 || this.kind == 2;
   }

   public boolean isEnder() {
      return this.kind == 3;
   }

   public boolean hasBE() {
      return this.kind != 0;
   }

   @Override
   public String toString() {
      return this.x + "," + this.y + "," + this.z + "," + this.id + "," + this.meta + "," + this.kind + "," + this.extra;
   }

   public static EventPoint parse(String s) {
      try {
         String[] a = s.split(",");
         int id = Integer.parseInt(a[3]);
         int kind = a.length > 5 ? Integer.parseInt(a[5]) : 0;
         int k = kindOf(id);
         if (kind == 0 && k != 0) {
            kind = k;
         }

         EventPoint p = new EventPoint(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]), id, Integer.parseInt(a[4]), kind);
         if (a.length > 6) {
            p.extra = Integer.parseInt(a[6]);
         }

         return p;
      } catch (Exception var6) {
         return null;
      }
   }
}
