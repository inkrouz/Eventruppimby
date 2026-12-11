package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу, как на NeverTime: плашка названия и под ней плашка координат.
 * Уходит игроку actionbar'ом из двух строк, плашки рисует ресурспак RuppimHud (без вычислений на клиенте).
 * Чтобы убрать табло, достаточно перестать его слать: оно само гаснет за пару секунд.
 */
public final class Hud {
   /** ширина текста, помещающегося в плашку координат (ширина coords_bg в hud_screen.json минус поля) */
   private static final int COORDS_INNER = 60;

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

   /** пробелы справа ставят координаты по центру плашки (пробел - 4 пикселя, цифра - 6) */
   static String center(String coords) {
      int width = 0;
      for (char c : coords.replaceAll("§.", "").toCharArray()) {
         width += c == ' ' ? 4 : c == ',' ? 2 : 6;
      }
      return coords + "    ".substring(0, Math.max(0, Math.min(4, (COORDS_INNER - width) / 8)));
   }

   /** показать/обновить табло */
   public void show(Player p, String title, String coords) {
      p.sendActionBar(title + "\n" + center(coords));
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
