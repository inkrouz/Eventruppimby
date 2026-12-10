package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу. Текст уходит игроку как actionbar с меткой TAG в начале;
 * ресурспак RuppimHud видит метку и рисует текст в углу (а не над хотбаром).
 * Без этого пака метка не скрывается: игрок увидит текст над хотбаром вместе с меткой,
 * поэтому пак нужен всем игрокам.
 */
public final class Hud {
   /** Должна совпадать с меткой в resourcepack/RuppimHud/ui/hud_screen.json */
   public static final String TAG = "EVHUD1";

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

   /** показать/обновить табло; text - строки через \n */
   public void show(Player p, String text) {
      p.sendActionBar(TAG + text);
      this.shown.add(p.getUniqueId());
   }

   /** убрать табло у игрока, если оно ему показывалось */
   public void hide(Player p) {
      if (this.shown.remove(p.getUniqueId()) && p.isOnline()) {
         p.sendActionBar(TAG);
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
               p.sendActionBar(TAG);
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
