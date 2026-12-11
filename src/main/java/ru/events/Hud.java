package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу: название (actionbar) и координаты (tip) с меткой TAG,
 * ресурспак RuppimHud рисует их двумя отдельными полупрозрачными плашками; сообщения без метки - как обычно.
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
      String text = s.replaceFirst("(?:\\s|§.)+$", "");
      int i = 0;
      StringBuilder style = new StringBuilder();
      while (i < text.length()) {
         if (Character.isWhitespace(text.charAt(i))) {
            i++;
         } else if (text.charAt(i) == '§' && i + 1 < text.length()) {
            style.append(text, i, i + 2);
            i += 2;
         } else {
            break;
         }
      }
      return i == text.length() ? "" : style.toString() + text.substring(i);
   }

   /**
    * показать/обновить табло; text - «название\nкоординаты».
    * Название - actionbar'ом, координаты - tip'ом, обе с меткой TAG: пак RuppimHud рисует их
    * двумя отдельными плашками в правом верхнем углу (название сверху, координаты под ним).
    */
   public void show(Player p, String text) {
      String[] part = text.split("\n", 2);
      String title = trim(part[0]);
      if (!title.isEmpty()) {
         p.sendActionBar(TAG + title);
      }
      if (part.length > 1) {
         String coords = trim(part[1].replace('\n', ' '));
         if (!coords.isEmpty()) {
            p.sendTip(TAG + coords);
         }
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
