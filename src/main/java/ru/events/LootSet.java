package ru.events;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.inventory.ItemStack;

final class LootSet {
   String name = "Набор";
   /** true - из набора выпадает один предмет за бросок (по весу), false - каждый предмет бросается отдельно */
   boolean one = false;
   int rolls = 1;
   /** шанс, что набор вообще сработает, % */
   double chance = 100.0;
   final List<LootItem> items = new ArrayList<>();

   void roll(List<ItemStack> out) {
      ThreadLocalRandom r = ThreadLocalRandom.current();
      if (this.items.isEmpty() || r.nextDouble() * 100.0 >= this.chance) {
         return;
      }
      for (int i = 0; i < Math.max(1, this.rolls); i++) {
         if (this.one) {
            double sum = 0.0;
            for (LootItem li : this.items) {
               sum += Math.max(0.0, li.chance);
            }
            if (sum <= 0.0) {
               continue;
            }
            double t = r.nextDouble() * sum;
            for (LootItem li : this.items) {
               t -= Math.max(0.0, li.chance);
               if (t <= 0.0) {
                  out.add(li.item.clone());
                  break;
               }
            }
         } else {
            for (LootItem li : this.items) {
               if (r.nextDouble() * 100.0 < li.chance) {
                  out.add(li.item.clone());
               }
            }
         }
      }
   }
}
