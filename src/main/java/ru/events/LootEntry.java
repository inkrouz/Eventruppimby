package ru.events;

import cn.nukkit.item.Item;
import cn.nukkit.nbt.NBTIO;
import cn.nukkit.nbt.tag.CompoundTag;
import java.nio.ByteOrder;
import java.util.Base64;

public class LootEntry {
   public String data;
   public double chance;

   public LootEntry(String data, double chance) {
      this.data = data;
      this.chance = chance;
   }

   public static LootEntry of(Item item, double chance) {
      try {
         byte[] b = NBTIO.write(NBTIO.putItemHelper(item), ByteOrder.LITTLE_ENDIAN);
         return new LootEntry(Base64.getEncoder().encodeToString(b), chance);
      } catch (Exception var4) {
         throw new RuntimeException(var4);
      }
   }

   public Item toItem() {
      try {
         CompoundTag t = NBTIO.read(Base64.getDecoder().decode(this.data), ByteOrder.LITTLE_ENDIAN);
         return NBTIO.getItemHelper(t);
      } catch (Exception var2) {
         return Item.get(0);
      }
   }

   public static LootEntry parse(String s) {
      int i = s.indexOf(124);
      if (i < 0) {
         return null;
      } else {
         try {
            return new LootEntry(s.substring(i + 1), Double.parseDouble(s.substring(0, i)));
         } catch (Exception var3) {
            return null;
         }
      }
   }

   @Override
   public String toString() {
      return this.chance + "|" + this.data;
   }
}
