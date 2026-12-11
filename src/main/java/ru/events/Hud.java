package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу. Название и координаты уходят игроку одним tip'ом с меткой TAG:
 * ресурспак RuppimHud рисует его полупрозрачной плашкой в углу, остальные tip'ы - как обычно.
 * Чтобы убрать табло, достаточно перестать его слать.
 */
public final class Hud {
   /** Должна совпадать с меткой в resourcepack/RuppimHud/ui/hud_screen.json */
   public static final String TAG = "§0§1§2§r";

   private final Set<UUID> shown = new HashSet<>();

   /**
    * Таймера на табло нет: {time} подставляется пустым, а остаток вида "§8| §e" в конце строки
    * (из старых config.yml / decay.yml) вырезается, чтобы остались только координаты.
    */
   public static String clean(String s) {
      if (s == null) {
         return "";
      }
      return s.replaceAll("\\s*(?:§.)*\\|(?:\\s*§.)*\\s*$", "");
   }

   /** убирает пробелы и пустые цветовые коды по краям, иначе текст съезжает от центра плашки */
   private static String trim(String s) {
      return s.replaceAll("^\\s+|(?:\\s|§.)+$", "");
   }

   /**
    * показать/обновить табло; text - «название\nкоординаты».
    * Всё уходит одним tip'ом: пак RuppimHud рисует его одной плашкой в правом верхнем углу,
    * строки по центру. Actionbar не трогаем - обычные сообщения плагинов остаются внизу.
    */
   public void show(Player p, String text) {
      StringBuilder sb = new StringBuilder();
      for (String line : text.split("\n")) {
         String t = trim(line);
         if (t.isEmpty()) {
            continue;
         }
         if (sb.length() > 0) {
            sb.append('\n');
         }
         sb.append("§r").append(t);
      }
      if (sb.length() > 0) {
         p.sendTip(TAG + sb);
      }
      this.shown.add(p.getUniqueId());
   }

   /** перестать показывать табло игроку: пак сам гасит последнее сообщение */
   public void hide(Player p) {
      this.shown.remove(p.getUniqueId());
   }

   /** то же для всех, кроме перечисленных */
   public void hideAllExcept(Collection<Player> keep) {
      Set<UUID> k = new HashSet<>();
      for (Player p : keep) {
         k.add(p.getUniqueId());
      }
      this.shown.retainAll(k);
   }

   public void forget(Player p) {
      this.shown.remove(p.getUniqueId());
   }
}
