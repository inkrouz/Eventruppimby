package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу: две плашки, как на NeverTime (название и под ним координаты).
 * Обе части уходят игроку одним actionbar: название дополняется табами ровно до TITLE_BYTES байт,
 * следом идут координаты. Ресурспак RuppimHud режет строку по этой длине и рисует две плашки.
 */
public final class Hud {
   /** Должно совпадать с '%.200s' в resourcepack/RuppimHud/ui/hud_screen.json */
   private static final int TITLE_BYTES = 200;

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

   /** склеивает название и координаты в одну строку для пака */
   static String pack(String title, String coords) {
      StringBuilder sb = new StringBuilder();
      int bytes = 0;
      for (int cp : title.replace("\t", " ").codePoints().toArray()) {
         int len = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
         if (bytes + len > TITLE_BYTES) {
            break;
         }
         sb.appendCodePoint(cp);
         bytes += len;
      }
      for (; bytes < TITLE_BYTES; bytes++) {
         sb.append('\t');
      }
      return sb.append(coords).toString();
   }

   /** показать/обновить табло */
   public void show(Player p, String title, String coords) {
      p.sendActionBar(pack(title, coords));
      this.shown.add(p.getUniqueId());
   }

   /** убрать табло у игрока, если оно ему показывалось */
   public void hide(Player p) {
      if (this.shown.remove(p.getUniqueId()) && p.isOnline()) {
         p.sendActionBar("");
      }
   }

   /** убрать табло у всех, кому оно показано (ивентов нет или HUD выключен) */
   public void hideAllExcept(Collection<Player> keep) {
      Set<UUID> k = new HashSet<>();
      for (Player p : keep) {
         k.add(p.getUniqueId());
      }
      for (Iterator<UUID> it = this.shown.iterator(); it.hasNext(); ) {
         UUID id = it.next();
         if (k.contains(id)) {
            continue;
         }
         it.remove();
         for (Player p : this.online()) {
            if (p.getUniqueId().equals(id) && p.isOnline()) {
               p.sendActionBar("");
            }
         }
      }
   }

   private Collection<Player> online() {
      return cn.nukkit.Server.getInstance().getOnlinePlayers().values();
   }

   public void forget(Player p) {
      this.shown.remove(p.getUniqueId());
   }
}
