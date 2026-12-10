package ru.events;

import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.Config;
import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public class TempBlocks {
   private final EventsPlugin pl;
   private final File file;
   private final Map<String, String> entries = new LinkedHashMap<>();

   public TempBlocks(EventsPlugin pl) {
      this.pl = pl;
      this.file = new File(pl.getDataFolder(), "temp-blocks.yml");
      this.load();
   }

   private static String key(String world, int x, int y, int z) {
      return world + ";" + x + ";" + y + ";" + z;
   }

   private void load() {
      if (this.file.exists()) {
         Config c = new Config(this.file, 2);

         for (String s : c.getStringList("blocks")) {
            int i = s.lastIndexOf(124);
            if (i > 0) {
               this.entries.put(s.substring(0, i), s.substring(i + 1));
            }
         }
      }
   }

   private void save() {
      this.file.delete();
      Config c = new Config(this.file, 2);
      List<String> l = new ArrayList<>();

      for (Entry<String, String> e : this.entries.entrySet()) {
         l.add(e.getKey() + "|" + e.getValue());
      }

      c.set("blocks", l);
      c.save();
   }

   public void add(String world, int x, int y, int z, int oldId, int oldMeta) {
      this.entries.put(key(world, x, y, z), oldId + ";" + oldMeta);
      this.save();
   }

   public void remove(String world, int x, int y, int z) {
      if (this.entries.remove(key(world, x, y, z)) != null) {
         this.save();
      }
   }

   public int restoreAll() {
      int n = 0;
      Iterator<Entry<String, String>> it = this.entries.entrySet().iterator();

      while (it.hasNext()) {
         Entry<String, String> en = it.next();

         try {
            String k = en.getKey();
            int i3 = k.lastIndexOf(59);
            int i2 = k.lastIndexOf(59, i3 - 1);
            int i1 = k.lastIndexOf(59, i2 - 1);
            String world = k.substring(0, i1);
            int x = Integer.parseInt(k.substring(i1 + 1, i2));
            int y = Integer.parseInt(k.substring(i2 + 1, i3));
            int z = Integer.parseInt(k.substring(i3 + 1));
            Level lv = this.pl.getLevel(world);
            if (lv != null && !this.pl.isTempInUse(lv, x, y, z)) {
               BlockEntity be = lv.getBlockEntity(new Vector3((double)x, (double)y, (double)z));
               if (be != null) {
                  be.close();
               }

               String[] v = en.getValue().split(";");
               lv.setBlock(new Vector3((double)x, (double)y, (double)z), Block.get(Integer.parseInt(v[0]), Integer.parseInt(v[1])), true, false);
               it.remove();
               n++;
            }
         } catch (Exception var15) {
            it.remove();
         }
      }

      if (n > 0) {
         this.save();
      }

      return n;
   }
}
