package ru.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Мелкие утилиты: цвета, время, предметы меню, упаковка координат. */
final class T {
   private static final LegacyComponentSerializer LS = LegacyComponentSerializer.legacySection();

   private T() {
   }

   static String color(String s) {
      return s == null ? "" : s.replace('&', '§');
   }

   static Component c(String s) {
      return LS.deserialize(color(s)).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
   }

   static String strip(String s) {
      return s == null ? "" : s.replaceAll("§.", "");
   }

   static String time(int sec) {
      if (sec < 0) {
         sec = 0;
      }
      int h = sec / 3600;
      int m = sec % 3600 / 60;
      int x = sec % 60;
      return h > 0 ? String.format("%d:%02d:%02d", h, m, x) : String.format("%d:%02d", m, x);
   }

   static String onOff(boolean v) {
      return v ? "§aвключено" : "§cвыключено";
   }

   static String fill(String s, Map<String, String> vars) {
      if (s == null) {
         return "";
      }
      for (Map.Entry<String, String> e : vars.entrySet()) {
         s = s.replace("{" + e.getKey() + "}", e.getValue());
      }
      return s;
   }

   static ItemStack item(Material m, String name, String... lore) {
      ItemStack it = new ItemStack(m);
      ItemMeta im = it.getItemMeta();
      if (im != null) {
         im.displayName(c(name));
         if (lore.length > 0) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) {
               l.add(c(s));
            }
            im.lore(l);
         }
         it.setItemMeta(im);
      }
      return it;
   }

   static long pack(int x, int y, int z) {
      return ((long)(x & 0x3FFFFFF) << 38) | ((long)(z & 0x3FFFFFF) << 12) | (long)((y + 2048) & 0xFFF);
   }

   static int ux(long k) {
      return (int)(k >> 38);
   }

   static int uz(long k) {
      return (int)((k << 26) >> 38);
   }

   static int uy(long k) {
      return (int)(k & 0xFFF) - 2048;
   }

   static long chunkKey(int cx, int cz) {
      return ((long)cx << 32) | ((long)cz & 0xFFFFFFFFL);
   }

   static String safeFile(String name) {
      String s = name.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
      return s.isEmpty() ? "event" : s;
   }
}
