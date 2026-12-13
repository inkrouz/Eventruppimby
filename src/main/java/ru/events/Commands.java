package ru.events;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

final class Commands implements CommandExecutor, TabCompleter {
   private static final List<String> SUB = List.of("start", "stop", "stopall", "list", "wand", "save", "regen", "auto", "tp", "reload", "i", "help");
   private final EventsPlugin pl;

   Commands(EventsPlugin pl) {
      this.pl = pl;
   }

   private void msg(CommandSender s, String m) {
      s.sendMessage(T.c(m));
   }

   @Override
   public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
      if (a.length == 0) {
         if (s instanceof Player p) {
            if (FormsGate.usable(p)) {
               Forms.main(this.pl, p);
            } else {
               new Gui.Main(this.pl, 0).open(p);
            }
         } else {
            this.help(s);
         }
         return true;
      }
      String sub = a[0].toLowerCase();
      String rest = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
      switch (sub) {
         case "start" -> {
            // /event start <имя> [секунды до открытия]
            EventDef d = this.pl.event(rest);
            int delay = -1;
            if (d == null && a.length > 2) {
               try {
                  delay = Integer.parseInt(a[a.length - 1]);
                  d = this.pl.event(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length - 1)));
               } catch (NumberFormatException ignored) {
               }
            }
            if (d == null) {
               this.msg(s, "§cТакого ивента нет. /event list");
               return true;
            }
            String err = this.pl.startEvent(d, delay, s);
            this.msg(s, err == null ? "§aЗапускаю ивент §f" + d.name + "§a, ищу место..." : "§c" + err);
         }
         case "stop" -> {
            EventDef d = this.pl.event(rest);
            ActiveEvent e = d == null ? null : this.pl.activeOf(d);
            if (e == null) {
               this.msg(s, "§cТакой ивент сейчас не идёт");
            } else {
               this.pl.stopEvent(e);
               this.msg(s, "§aОстанавливаю §f" + d.name);
            }
         }
         case "stopall" -> {
            for (ActiveEvent e : new ArrayList<>(this.pl.activeEvents())) {
               this.pl.stopEvent(e);
            }
            this.msg(s, "§aВсе ивенты останавливаются");
         }
         case "list" -> {
            this.msg(s, "§6Ивенты:");
            for (EventDef d : this.pl.events()) {
               ActiveEvent e = this.pl.activeOf(d);
               this.msg(s, " §f" + d.name + " §7- " + (e == null ? "не идёт" : "§a" + e.state + " §7" + e.cx + " " + e.cy + " " + e.cz));
            }
            this.msg(s, "§6Зоны:");
            for (RegenZone z : this.pl.zones()) {
               this.msg(s, " §f" + z.name + " §7(" + z.world + ", изменено блоков: " + z.pending() + ")");
            }
         }
         case "wand" -> {
            if (s instanceof Player p) {
               p.getInventory().addItem(this.pl.wand());
               this.msg(s, "§aТопор выдан: ЛКМ - точка 1, ПКМ - точка 2");
            }
         }
         case "save" -> {
            if (!(s instanceof Player p) || rest.isBlank()) {
               this.msg(s, "§c/event save <имя структуры> (с выделением топором)");
            } else {
               String err = this.pl.saveStructure(p, rest);
               if (err != null) {
                  this.msg(s, "§c" + err);
               }
            }
         }
         case "regen" -> {
            RegenZone z = this.pl.zone(rest);
            if (z == null) {
               this.msg(s, "§cТакой зоны нет");
            } else {
               z.restore(true);
               this.msg(s, "§aЗона восстанавливается");
            }
         }
         case "auto" -> {
            String m = a.length > 1 ? a[1].toLowerCase() : "";
            switch (m) {
               case "start" -> {
                  this.pl.auto.setEnabled(true);
                  this.msg(s, "§aНакат включён");
               }
               case "stop" -> {
                  this.pl.auto.setEnabled(false);
                  this.msg(s, "§aНакат выключен");
               }
               case "now" -> {
                  this.pl.auto.fire();
                  this.msg(s, "§aПробую запустить ивент из пула");
               }
               default -> this.msg(s, "§c/event auto start|stop|now");
            }
         }
         case "tp" -> {
            EventDef d = this.pl.event(rest);
            ActiveEvent e = d == null ? null : this.pl.activeOf(d);
            if (e == null || !(s instanceof Player p)) {
               this.msg(s, "§cИвент не идёт");
            } else {
               p.teleport(new Location(e.w, e.cx + 0.5, e.cy + 1, e.cz + 0.5));
            }
         }
         case "i", "input" -> {
            if (!(s instanceof Player p) || !this.pl.prompt.answer(p, rest)) {
               this.msg(s, "§cСейчас ничего не ждёт ввода");
            }
         }
         case "reload" -> {
            this.pl.reloadAll();
            this.msg(s, "§aПерезагружено");
         }
         default -> this.help(s);
      }
      return true;
   }

   private void help(CommandSender s) {
      this.msg(s, "§6/event §7- меню настроек");
      this.msg(s, "§6/event start <имя> [сек] §7- запустить, §6stop <имя>§7, §6stopall");
      this.msg(s, "§6/event list§7, §6tp <имя>§7, §6wand§7, §6save <структура>§7, §6regen <зона>");
      this.msg(s, "§6/event auto start|stop|now§7, §6reload§7, §6i <текст> §7- ответ на вопрос меню (если чат выключен)");
   }

   @Override
   public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
      List<String> out = new ArrayList<>();
      if (a.length == 1) {
         for (String x : SUB) {
            if (x.startsWith(a[0].toLowerCase())) {
               out.add(x);
            }
         }
      } else if (a.length == 2) {
         String sub = a[0].toLowerCase();
         String pre = a[1].toLowerCase();
         if (sub.equals("start") || sub.equals("stop") || sub.equals("tp")) {
            for (EventDef d : this.pl.events()) {
               if (d.name.toLowerCase().startsWith(pre) && !d.name.contains(" ")) {
                  out.add(d.name);
               }
            }
         } else if (sub.equals("regen")) {
            for (RegenZone z : this.pl.zones()) {
               if (z.name.toLowerCase().startsWith(pre) && !z.name.contains(" ")) {
                  out.add(z.name);
               }
            }
         } else if (sub.equals("auto")) {
            for (String x : List.of("start", "stop", "now")) {
               if (x.startsWith(pre)) {
                  out.add(x);
               }
            }
         }
      }
      return out;
   }
}
