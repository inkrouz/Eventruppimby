package ru.events;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.inventory.ItemStack;

final class LootItem {
   ItemStack item;
   double chance = 100.0;

   LootItem(ItemStack item, double chance) {
      this.item = item;
      this.chance = chance;
   }

   Map<String, Object> ser() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("chance", this.chance);
      m.put("data", Base64.getEncoder().encodeToString(this.item.serializeAsBytes()));
      return m;
   }

   /** Проверяет, что предмет переживает запись/чтение (кастом-NBT, модели, компоненты). null - не пройдёт. */
   static LootItem make(ItemStack it, double chance) {
      try {
         ItemStack c = it.clone();
         ItemStack back = ItemStack.deserializeBytes(c.serializeAsBytes());
         if (back == null || back.getType().isAir() || !back.isSimilar(c)) {
            return null;
         }
         return new LootItem(c, chance);
      } catch (Exception ex) {
         return null;
      }
   }

   static LootItem de(Map<?, ?> m) {
      try {
         Object ch = m.get("chance");
         double c = ch instanceof Number n ? n.doubleValue() : 100.0;
         ItemStack it = ItemStack.deserializeBytes(Base64.getDecoder().decode(String.valueOf(m.get("data"))));
         return new LootItem(it, c);
      } catch (Exception ex) {
         org.bukkit.Bukkit.getLogger().warning("[EventRuppimby] Не удалось прочитать предмет лута: " + ex.getMessage());
         return null;
      }
   }
}
