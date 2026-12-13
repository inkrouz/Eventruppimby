package ru.events;

import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Табло в правом верхнем углу: две строки (название и координаты) уходят в actionbar,
 * ресурспак RuppimHud (Geyser отдаёт его Bedrock-клиентам) рисует из них полупрозрачную плашку.
 * Без пака текст будет над хотбаром. Раз в секунду, одно сообщение на ивент (не на игрока).
 */
final class Hud {
   private final EventsPlugin pl;

   Hud(EventsPlugin pl) {
      this.pl = pl;
   }

   void tick() {
      ConfigurationSection c = this.pl.getConfig().getConfigurationSection("hud");
      if (c == null || !c.getBoolean("enabled", true)) {
         return;
      }
      boolean all = !"world".equalsIgnoreCase(c.getString("audience", "all"));
      Map<ActiveEvent, Component> cache = new HashMap<>();
      for (Player p : this.pl.getServer().getOnlinePlayers()) {
         ActiveEvent best = null;
         double bd = Double.MAX_VALUE;
         for (ActiveEvent e : this.pl.activeEvents()) {
            if (!e.d.hud || (e.state != ActiveEvent.State.COUNTDOWN && e.state != ActiveEvent.State.OPEN)) {
               continue;
            }
            double dist;
            if (e.w == p.getWorld()) {
               double dx = e.cx - p.getLocation().getX();
               double dz = e.cz - p.getLocation().getZ();
               dist = dx * dx + dz * dz;
            } else if (all) {
               dist = 1.0e18;
            } else {
               continue;
            }
            if (dist < bd) {
               bd = dist;
               best = e;
            }
         }
         if (best == null) {
            continue;
         }
         ActiveEvent ev = best;
         p.sendActionBar(cache.computeIfAbsent(ev, e -> this.build(e, c)));
      }
   }

   private Component build(ActiveEvent e, ConfigurationSection c) {
      String st = e.state == ActiveEvent.State.COUNTDOWN ? "countdown" : "open";
      String l1 = c.getString("states." + st + ".line1", "{title}");
      String l2 = c.getString("states." + st + ".line2", "§fX: {x}  Y: {y}  Z: {z}");
      Map<String, String> v = e.vars();
      String text = fit(T.fill(l1, v)) + "\n" + fit(T.fill(l2, v));
      return T.c(text);
   }

   /**
    * Жирные символы клиент рисует на 1px шире, чем считает при подгонке плашки, из-за этого длинное жирное название
    * вылезало за плашку. Добавляем с обеих сторон пробелы (по 4px), чтобы плашка стала шире и текст остался по центру.
    */
   static String fit(String s) {
      boolean bold = false;
      int n = 0;
      for (int i = 0; i < s.length(); i++) {
         char ch = s.charAt(i);
         if (ch == '§' && i + 1 < s.length()) {
            char c = Character.toLowerCase(s.charAt(i + 1));
            if (c == 'l') {
               bold = true;
            } else if (c == 'r' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) {
               bold = false;
            }
            i++;
         } else if (bold && ch != ' ' && ch != '\n') {
            n++;
         }
      }
      if (n == 0) {
         return s;
      }
      String pad = " ".repeat((n + 7) / 8);
      return pad + s + pad;
   }
}
