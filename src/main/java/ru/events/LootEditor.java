package ru.events;

import cn.nukkit.Player;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

public final class LootEditor {
   private LootEditor() {
   }

   public static void open(EventsPlugin var0, Player var1, String var2, List<Item> var3, BiConsumer<Player, List<Item>> var4) {
      FakeChest var5 = FakeChest.createEditor(var0, var2, (var2x, var3x) -> {
         Map<Integer, Item> var4x = var3x.getContents();
         ArrayList<Integer> var5x = new ArrayList<>(var4x.keySet());
         Collections.sort(var5x);
         ArrayList<Item> var6x = new ArrayList<>();

         for (int var8 : var5x) {
            Item var9 = var3x.getItem(var8);
            if (var9 != null && !var9.isNull()) {
               var6x.add(var9.clone());
            }
         }

         var4.accept(var1, var6x);
      });

      for (int var6 = 0; var6 < var3.size() && var6 < var5.getSize(); var6++) {
         var5.setItem(var6, (Item)var3.get(var6));
      }

      var5.show(var1);
   }

   public static boolean inUse(Level var0, int var1, int var2, int var3) {
      return false;
   }

   public static void handleClose(EventsPlugin var0, Inventory var1, Player var2) {
   }

   public static void sweep(EventsPlugin var0) {
   }

   public static void cleanupAll() {
   }
}
