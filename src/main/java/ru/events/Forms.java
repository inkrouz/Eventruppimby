package ru.events;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.Form;
import org.geysermc.cumulus.form.ModalForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.response.CustomFormResponse;

/**
 * Настоящие формы Bedrock (Floodgate/Cumulus) вместо сундук-меню: список кнопок, поля ввода, ползунки, переключатели.
 * Для Java-игроков и без Floodgate остаётся обычное меню (Gui). Ответы форм приходят не из основного потока - всё через runTask.
 */
final class Forms {
   private static final String[] BIOMES = {"ocean", "river", "beach", "swamp", "desert", "jungle", "mountain", "snow", "frozen", "forest", "dark_forest", "badlands", "savanna", "taiga", "cave", "plains"};

   private Forms() {
   }

   // ───────────────────────── помощники ─────────────────────────

   private static void send(Player p, Form f) {
      org.geysermc.floodgate.api.FloodgateApi.getInstance().sendForm(p.getUniqueId(), f);
   }

   private static String edit(String s) {
      return s == null ? "" : s.replace('§', '&');
   }

   private static int num(String s, int def) {
      try {
         return Integer.parseInt(s.trim());
      } catch (Exception e) {
         return def;
      }
   }

   private static double dbl(String s, double def) {
      try {
         return Double.parseDouble(s.trim().replace(',', '.'));
      } catch (Exception e) {
         return def;
      }
   }

   private static int clamp(int v, int lo, int hi) {
      return Math.max(lo, Math.min(hi, v));
   }

   private static String itemName(ItemStack it) {
      ItemMeta im = it.getItemMeta();
      String n = it.getType().name();
      if (im != null && im.hasDisplayName() && im.displayName() != null) {
         n = PlainTextComponentSerializer.plainText().serialize(im.displayName());
      }
      return n + " x" + it.getAmount();
   }

   /** читает ответ по порядку полей */
   private static final class Rd {
      private final CustomFormResponse r;
      private int i;

      Rd(CustomFormResponse r) {
         this.r = r;
      }

      String in() {
         String s = this.r.asInput(this.i++);
         return s == null ? "" : s;
      }

      boolean tg() {
         Boolean b = this.r.asToggle(this.i++);
         return b != null && b;
      }

      int sl() {
         Float f = this.r.asSlider(this.i++);
         return f == null ? 0 : Math.round(f);
      }

      int dd() {
         Integer d = this.r.asDropdown(this.i++);
         return d == null ? 0 : d;
      }
   }

   /** форма-список кнопок */
   private static final class Sf {
      private final EventsPlugin pl;
      private final SimpleForm.Builder b;
      private final List<Runnable> acts = new ArrayList<>();

      Sf(EventsPlugin pl, String title, String content) {
         this.pl = pl;
         this.b = SimpleForm.builder().title(title).content(content);
      }

      Sf btn(String text, Runnable r) {
         this.b.button(text);
         this.acts.add(r);
         return this;
      }

      void show(Player p) {
         this.b.validResultHandler(res -> {
            int id = res.clickedButtonId();
            if (id >= 0 && id < this.acts.size()) {
               Bukkit.getScheduler().runTask(this.pl, this.acts.get(id));
            }
         });
         send(p, this.b.build());
      }
   }

   private static void say(Player p, String m) {
      p.sendMessage(T.c(m));
   }

   private static void confirm(EventsPlugin pl, Player p, String title, String text, Runnable yes, Runnable no) {
      ModalForm.Builder b = ModalForm.builder().title(title).content(text).button1("§cДа").button2("Нет");
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, res.clickedButtonId() == 0 ? yes : no));
      send(p, b.build());
   }

   // ───────────────────────── главное меню ─────────────────────────

   static void main(EventsPlugin pl, Player p) {
      Sf s = new Sf(pl, "§lИвенты", "Выбери ивент или раздел");
      for (EventDef d : pl.events()) {
         ActiveEvent a = pl.activeOf(d);
         s.btn(T.strip(d.title) + "\n" + (a != null ? "§aидёт: " + a.state : "§8не идёт"), () -> event(pl, p, d));
      }
      s.btn("§2Создать ивент", () -> create(pl, p));
      s.btn("§2Зоны регенерации", () -> zones(pl, p));
      s.btn("§6Накат ивентов", () -> auto(pl, p));
      s.btn("§bОбщие настройки", () -> settings(pl, p));
      s.btn("Топор выделения", () -> {
         p.getInventory().addItem(pl.wand());
         say(p, "§aТопор выдан: ЛКМ - точка 1, ПКМ - точка 2");
         main(pl, p);
      });
      s.btn("§cОстановить все идущие", () -> {
         for (ActiveEvent a : new ArrayList<>(pl.activeEvents())) {
            pl.stopEvent(a);
         }
         main(pl, p);
      });
      s.btn("Перезагрузить настройки", () -> {
         pl.reloadAll();
         main(pl, p);
      });
      s.show(p);
   }

   private static void create(EventsPlugin pl, Player p) {
      CustomForm.Builder b = CustomForm.builder().title("Новый ивент");
      b.input("Название", "например: Мистический сундук", "");
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         String n = new Rd(res).in().trim();
         if (n.isEmpty()) {
            main(pl, p);
         } else if (pl.event(n) != null) {
            say(p, "§cИвент с таким именем уже есть");
            main(pl, p);
         } else {
            event(pl, p, pl.createEvent(n));
         }
      }));
      send(p, b.build());
   }

   // ───────────────────────── один ивент ─────────────────────────

   private static void event(EventsPlugin pl, Player p, EventDef d) {
      ActiveEvent a = pl.activeOf(d);
      int items = 0;
      for (LootSet ls : d.sets) {
         items += ls.items.size();
      }
      Sf s = new Sf(pl, T.strip(d.title), "§7Мир: §f" + d.world + "\n§7Ценность: §f" + d.rarity + "\n§7Лут: §f" + d.sets.size() + " наборов, " + items + " предметов\n"
         + (a != null ? "§aИдёт: " + a.state + " (" + a.cx + " " + a.cy + " " + a.cz + ")" : "§8Не идёт"));
      s.btn("§lНастройки", () -> eventSettings(pl, p, d));
      s.btn("§lЛут", () -> lootSets(pl, p, d));
      s.btn("§aЗапустить сейчас", () -> {
         String err = pl.startEvent(d, -1, p);
         say(p, err == null ? "§aЗапускаю, ищу место..." : "§c" + err);
      });
      if (a != null) {
         s.btn("§cОстановить", () -> {
            pl.stopEvent(a);
            event(pl, p, d);
         });
         s.btn("§bТелепорт к ивенту", () -> p.teleport(new Location(a.w, a.cx + 0.5, a.cy + 1, a.cz + 0.5)));
      }
      s.btn("§4Удалить ивент", () -> confirm(pl, p, "Удалить ивент?", "Ивент «" + T.strip(d.title) + "» удалится навсегда.", () -> {
         pl.deleteEvent(d);
         main(pl, p);
      }, () -> event(pl, p, d)));
      s.btn("Назад", () -> main(pl, p));
      s.show(p);
   }

   private static void eventSettings(EventsPlugin pl, Player p, EventDef d) {
      List<String> worlds = new ArrayList<>();
      for (World w : Bukkit.getWorlds()) {
         worlds.add(w.getName());
      }
      int wi = Math.max(0, worlds.indexOf(d.world));
      List<String> structs = new ArrayList<>();
      structs.add("Один сундук");
      structs.addAll(pl.structures());
      int si = d.structure.isEmpty() ? 0 : Math.max(0, structs.indexOf(d.structure));

      CustomForm.Builder b = CustomForm.builder().title("Настройки: " + T.strip(d.title));
      b.input("Название (цвета через &)", "", edit(d.title));
      b.input("Место в объявлении", "Пустошь", edit(d.place));
      b.dropdown("Мир", wi, worlds.toArray(new String[0]));
      b.slider("Ценность мистика (1-100, выше = реже)", 1, 100, 1, clamp(d.rarity, 1, 100));
      b.input("Открыт для лута (сек)", "300", String.valueOf(d.duration));
      b.input("До открытия (сек)", "60", String.valueOf(d.delay));
      b.slider("Приват вокруг (блоков)", 0, 64, 1, clamp(d.protectRadius, 0, 64));
      b.toggle("Случайные координаты", d.randomSpawn);
      b.input("Радиус поиска: от", "0", String.valueOf(d.randMin));
      b.input("Радиус поиска: до", "1000", String.valueOf(d.randMax));
      b.slider("Смещение по высоте", -64, 64, 1, clamp(d.yOffset, -64, 64));
      b.toggle("Центр поиска = где я сейчас стою" + (d.hasCenter ? " (сейчас " + d.randCx + " " + d.randCz + ")" : ""), false);
      b.toggle("Сбросить центр поиска (центр границы мира)", false);
      b.toggle("Фиксированное место = где я стою" + (d.hasOrigin ? " (сейчас " + d.ox + " " + d.oy + " " + d.oz + ")" : ""), false);
      b.toggle("Объявления в чат", d.announce);
      b.toggle("Табло в углу экрана", d.hud);
      b.toggle("Входит в накат", d.auto);
      b.toggle("Кончить, когда всё забрали", d.finishWhenEmpty);
      b.input("Запуск по времени (18:00 21:30, пусто - нет)", "18:00 21:30", String.join(" ", d.times));
      b.dropdown("Структура", si, structs.toArray(new String[0]));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         String t = r.in().trim();
         if (!t.isEmpty()) {
            d.title = T.color(t);
         }
         d.place = T.color(r.in().trim());
         int w = r.dd();
         if (w >= 0 && w < worlds.size()) {
            d.world = worlds.get(w);
         }
         d.rarity = clamp(r.sl(), 1, 100);
         d.duration = Math.max(10, num(r.in(), d.duration));
         d.delay = Math.max(0, num(r.in(), d.delay));
         d.protectRadius = clamp(r.sl(), 0, 64);
         d.randomSpawn = r.tg();
         int from = Math.max(0, num(r.in(), d.randMin));
         int to = Math.max(from + 1, num(r.in(), d.randMax));
         d.randMin = from;
         d.randMax = to;
         d.yOffset = r.sl();
         boolean center = r.tg();
         boolean resetCenter = r.tg();
         boolean origin = r.tg();
         if (resetCenter) {
            d.hasCenter = false;
         } else if (center) {
            d.hasCenter = true;
            d.randCx = p.getLocation().getBlockX();
            d.randCz = p.getLocation().getBlockZ();
            d.world = p.getWorld().getName();
         }
         if (origin) {
            Location l = p.getLocation();
            d.hasOrigin = true;
            d.ox = l.getBlockX();
            d.oy = l.getBlockY();
            d.oz = l.getBlockZ();
            d.world = p.getWorld().getName();
         }
         d.announce = r.tg();
         d.hud = r.tg();
         d.auto = r.tg();
         d.finishWhenEmpty = r.tg();
         d.times.clear();
         for (String x : r.in().trim().split("\\s+")) {
            if (x.matches("\\d{1,2}:\\d{2}")) {
               String[] hm = x.split(":");
               int h = Integer.parseInt(hm[0]);
               int m = Integer.parseInt(hm[1]);
               if (h < 24 && m < 60) {
                  d.times.add(String.format("%02d:%02d", h, m));
               }
            }
         }
         int st = r.dd();
         d.structure = st <= 0 || st >= structs.size() ? "" : structs.get(st);
         pl.saveEvent(d);
         say(p, "§aНастройки сохранены");
         event(pl, p, d);
      }));
      send(p, b.build());
   }

   // ───────────────────────── лут ─────────────────────────

   private static void lootSets(EventsPlugin pl, Player p, EventDef d) {
      Sf s = new Sf(pl, "Лут: " + T.strip(d.title), "Наборы лута. Предметы добавляются через инвентарь (кнопка в наборе).");
      for (LootSet ls : d.sets) {
         s.btn("§l" + ls.name + "\n§8" + ls.items.size() + " предм., шанс " + Gui.fmt(ls.chance) + "%", () -> lootSet(pl, p, d, ls));
      }
      s.btn("§2Новый набор", () -> {
         LootSet ls = new LootSet();
         ls.name = "Набор " + (d.sets.size() + 1);
         d.sets.add(ls);
         pl.saveEvent(d);
         lootSet(pl, p, d, ls);
      });
      s.btn("Назад", () -> event(pl, p, d));
      s.show(p);
   }

   static void lootSet(EventsPlugin pl, Player p, EventDef d, LootSet ls) {
      Sf s = new Sf(pl, "Набор: " + ls.name, "§7Предметов: §f" + ls.items.size() + "\n§7Шанс набора: §f" + Gui.fmt(ls.chance) + "%\n§7Бросков: §f" + ls.rolls
         + "\n§7Режим: §f" + (ls.one ? "один предмет за бросок" : "каждый предмет отдельно"));
      s.btn("§lПараметры набора", () -> setParams(pl, p, d, ls));
      s.btn("§lПредметы и шансы\n§8" + ls.items.size() + " шт.", () -> items(pl, p, d, ls));
      s.btn("§2Добавить предметы (инвентарь)", () -> {
         say(p, "§7Нажми на предмет в своём инвентаре или положи предмет на пустой слот. Кастом-предметы сохраняются целиком.");
         new Gui.SetMenu(pl, d, ls).open(p);
      });
      s.btn("§4Удалить набор", () -> confirm(pl, p, "Удалить набор?", "Набор «" + ls.name + "» удалится.", () -> {
         d.sets.remove(ls);
         pl.saveEvent(d);
         lootSets(pl, p, d);
      }, () -> lootSet(pl, p, d, ls)));
      s.btn("Назад", () -> lootSets(pl, p, d));
      s.show(p);
   }

   private static void setParams(EventsPlugin pl, Player p, EventDef d, LootSet ls) {
      CustomForm.Builder b = CustomForm.builder().title("Параметры набора");
      b.input("Название набора", "", ls.name);
      b.input("Шанс, что набор сработает (%)", "100", Gui.fmt(ls.chance));
      b.slider("Бросков", 1, 64, 1, clamp(ls.rolls, 1, 64));
      b.toggle("Один предмет за бросок (по весу шансов)", ls.one);
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         String n = r.in().trim();
         if (!n.isEmpty()) {
            ls.name = n;
         }
         ls.chance = Math.max(0.0, Math.min(100.0, dbl(r.in(), ls.chance)));
         ls.rolls = clamp(r.sl(), 1, 64);
         ls.one = r.tg();
         pl.saveEvent(d);
         lootSet(pl, p, d, ls);
      }));
      send(p, b.build());
   }

   private static void items(EventsPlugin pl, Player p, EventDef d, LootSet ls) {
      Sf s = new Sf(pl, "Предметы: " + ls.name, ls.items.isEmpty() ? "Пусто. Добавь предметы через инвентарь." : "Нажми предмет, чтобы изменить шанс или убрать.");
      for (LootItem li : ls.items) {
         s.btn(itemName(li.item) + "\n§8шанс " + Gui.fmt(li.chance) + "%", () -> item(pl, p, d, ls, li));
      }
      s.btn("Назад", () -> lootSet(pl, p, d, ls));
      s.show(p);
   }

   private static void item(EventsPlugin pl, Player p, EventDef d, LootSet ls, LootItem li) {
      CustomForm.Builder b = CustomForm.builder().title(itemName(li.item));
      b.input("Шанс (%)", "100", Gui.fmt(li.chance));
      b.toggle("Убрать из набора", false);
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         li.chance = Math.max(0.0, Math.min(100.0, dbl(r.in(), li.chance)));
         if (r.tg()) {
            ls.items.remove(li);
         }
         pl.saveEvent(d);
         items(pl, p, d, ls);
      }));
      send(p, b.build());
   }

   // ───────────────────────── накат ─────────────────────────

   private static void auto(EventsPlugin pl, Player p) {
      AutoSpawn a = pl.auto;
      CustomForm.Builder b = CustomForm.builder().title("Накат ивентов");
      b.toggle("Накат включён" + (a.enabled ? " (до следующего: " + T.time(a.secondsLeft()) + ")" : ""), a.enabled);
      b.input("Как часто запускать (сек)", "3600", String.valueOf(a.interval));
      b.slider("Обычных одновременно", 1, 10, 1, clamp(a.maxNormal, 1, 10));
      b.slider("Редкий с ценности", 1, 100, 1, clamp(a.rareFrom, 1, 100));
      b.slider("Редких одновременно", 0, 10, 1, clamp(a.rareMax, 0, 10));
      b.toggle("Запустить один ивент прямо сейчас", false);
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         boolean on = r.tg();
         a.interval = Math.max(30, num(r.in(), a.interval));
         a.maxNormal = clamp(r.sl(), 1, 10);
         a.rareFrom = clamp(r.sl(), 1, 100);
         a.rareMax = clamp(r.sl(), 0, 10);
         boolean now = r.tg();
         a.save();
         a.setEnabled(on);
         if (now) {
            a.fire();
            say(p, "§aПробую запустить ивент из пула");
         }
         main(pl, p);
      }));
      send(p, b.build());
   }

   // ───────────────────────── зоны регенерации ─────────────────────────

   private static void zones(EventsPlugin pl, Player p) {
      Sf s = new Sf(pl, "Зоны регенерации", "Области, которые сами восстанавливаются.");
      for (RegenZone z : pl.zones()) {
         s.btn(T.strip(z.title) + "\n§8" + z.world + ", изменено блоков: " + z.pending(), () -> zone(pl, p, z));
      }
      s.btn("§2Создать зону из выделения", () -> {
         Location[] r = pl.region(p);
         if (r == null) {
            say(p, "§cСначала выдели область топором (две точки в одном мире)");
            zones(pl, p);
            return;
         }
         long vol = (long)(r[1].getBlockX() - r[0].getBlockX() + 1) * (r[1].getBlockY() - r[0].getBlockY() + 1) * (r[1].getBlockZ() - r[0].getBlockZ() + 1);
         if (vol > pl.getConfig().getLong("structure.max-blocks", 2000000L)) {
            say(p, "§cСлишком большая область: " + vol + " блоков");
            zones(pl, p);
            return;
         }
         CustomForm.Builder b = CustomForm.builder().title("Новая зона");
         b.input("Название зоны", "", "");
         b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
            String n = new Rd(res).in().trim();
            if (!n.isEmpty() && pl.zone(n) == null) {
               RegenZone z = pl.createZone(n, r[0], r[1]);
               say(p, "§7Снимаю снимок зоны...");
               z.takeSnapshot(() -> say(p, "§aЗона §f" + z.name + " §aготова и работает"));
            } else {
               say(p, "§cПустое имя или зона уже есть");
            }
            zones(pl, p);
         }));
         send(p, b.build());
      });
      s.btn("Назад", () -> main(pl, p));
      s.show(p);
   }

   private static void zone(EventsPlugin pl, Player p, RegenZone z) {
      Sf s = new Sf(pl, "Зона: " + T.strip(z.title), "§7Мир: §f" + z.world + "\n§7Размер: §f" + (z.x2 - z.x1 + 1) + "x" + (z.y2 - z.y1 + 1) + "x" + (z.z2 - z.z1 + 1)
         + "\n§7Каждые: §f" + T.time(z.every) + "\n§7Изменено блоков: §f" + z.pending());
      s.btn("§lПараметры", () -> {
         CustomForm.Builder b = CustomForm.builder().title("Параметры зоны");
         b.input("Восстанавливать каждые (сек)", "300", String.valueOf(z.every));
         b.input("Предупредить за (сек)", "10", String.valueOf(z.warn));
         b.toggle("Убирать выпавшие предметы", z.clearItems);
         b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
            Rd r = new Rd(res);
            z.every = clamp(num(r.in(), z.every), 5, 86400);
            z.warn = clamp(num(r.in(), z.warn), 0, 600);
            z.clearItems = r.tg();
            z.save();
            zone(pl, p, z);
         }));
         send(p, b.build());
      });
      s.btn("§aВосстановить сейчас", () -> {
         z.restore(true);
         say(p, "§aЗона восстанавливается");
         zone(pl, p, z);
      });
      s.btn("§6Обновить снимок (по выделению топором)", () -> {
         Location[] r = pl.region(p);
         if (r == null || !r[0].getWorld().getName().equals(z.world)) {
            say(p, "§cВыдели топором область в мире зоны");
         } else {
            z.x1 = r[0].getBlockX();
            z.y1 = r[0].getBlockY();
            z.z1 = r[0].getBlockZ();
            z.x2 = r[1].getBlockX();
            z.y2 = r[1].getBlockY();
            z.z2 = r[1].getBlockZ();
            say(p, "§7Снимаю новый снимок...");
            z.takeSnapshot(() -> say(p, "§aСнимок обновлён"));
         }
         zone(pl, p, z);
      });
      s.btn("§4Удалить зону", () -> confirm(pl, p, "Удалить зону?", "Зона «" + T.strip(z.title) + "» удалится.", () -> {
         pl.deleteZone(z);
         zones(pl, p);
      }, () -> zone(pl, p, z)));
      s.btn("Назад", () -> zones(pl, p));
      s.show(p);
   }

   // ───────────────────────── общие настройки (config.yml) ─────────────────────────

   private static void settings(EventsPlugin pl, Player p) {
      Sf s = new Sf(pl, "Общие настройки", "Все параметры config.yml.");
      s.btn("Производительность и лимиты", () -> general(pl, p));
      s.btn("Поиск места", () -> locate(pl, p));
      s.btn("Регенерация зон", () -> regen(pl, p));
      s.btn("Голограммы", () -> holo(pl, p));
      s.btn("Табло в углу", () -> hud(pl, p));
      s.btn("Тексты объявлений", () -> texts(pl, p));
      s.btn("Назад", () -> main(pl, p));
      s.show(p);
   }

   private static void cset(EventsPlugin pl, String path, Object v) {
      pl.getConfig().set(path, v);
   }

   private static void general(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      CustomForm.Builder b = CustomForm.builder().title("Производительность и лимиты");
      b.slider("Бюджет на тик (мс): меньше - плавнее сервер, но дольше", 1, 50, 1, clamp(c.getInt("tick-budget-ms", 6), 1, 50));
      b.input("Макс. блоков в структуре / зоне", "2000000", String.valueOf(c.getLong("structure.max-blocks", 2000000L)));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "tick-budget-ms", clamp(r.sl(), 1, 50));
         cset(pl, "structure.max-blocks", Math.max(1000, num(r.in(), 2000000)));
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }

   private static void locate(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      List<String> bad = c.getStringList("locate.avoid-biomes");
      List<String> known = List.of(BIOMES);
      List<String> custom = new ArrayList<>();
      for (String x : bad) {
         if (!known.contains(x)) {
            custom.add(x);
         }
      }
      CustomForm.Builder b = CustomForm.builder().title("Поиск места");
      b.slider("Попыток найти место", 1, 200, 1, clamp(c.getInt("locate.attempts", 40), 1, 200));
      b.slider("Макс. перепад высот под постройкой", 0, 64, 1, clamp(c.getInt("locate.max-slope", 4), 0, 64));
      b.input("Мин. расстояние между ивентами (блоков)", "150", String.valueOf(c.getInt("locate.min-distance-between-events", 150)));
      for (String bi : BIOMES) {
         b.toggle("Не ставить в биоме: " + bi, bad.contains(bi));
      }
      b.input("Свои биомы-исключения (части названий через пробел)", "", String.join(" ", custom));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "locate.attempts", clamp(r.sl(), 1, 200));
         cset(pl, "locate.max-slope", clamp(r.sl(), 0, 64));
         cset(pl, "locate.min-distance-between-events", Math.max(0, num(r.in(), 150)));
         List<String> out = new ArrayList<>();
         for (String bi : BIOMES) {
            if (r.tg()) {
               out.add(bi);
            }
         }
         for (String x : r.in().toLowerCase().trim().split("\\s+")) {
            if (!x.isBlank() && !out.contains(x)) {
               out.add(x);
            }
         }
         cset(pl, "locate.avoid-biomes", out);
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }

   private static void regen(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      CustomForm.Builder b = CustomForm.builder().title("Регенерация зон");
      b.slider("Полная сверка раз в N циклов", 1, 100, 1, clamp(c.getInt("regen.full-check-every", 6), 1, 100));
      b.input("Радиус оповещения (блоков)", "32", String.valueOf(c.getInt("regen.notify-radius", 32)));
      b.input("Текст предупреждения ({title} {sec})", "", edit(c.getString("regen.messages.warn", "")));
      b.input("Текст «готово» ({title})", "", edit(c.getString("regen.messages.done", "")));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "regen.full-check-every", clamp(r.sl(), 1, 100));
         cset(pl, "regen.notify-radius", clamp(num(r.in(), 32), 0, 512));
         cset(pl, "regen.messages.warn", T.color(r.in()));
         cset(pl, "regen.messages.done", T.color(r.in()));
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }

   private static void holo(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      String h = " ({title} {name} {place} {time})";
      CustomForm.Builder b = CustomForm.builder().title("Голограммы");
      b.input("Высота над сундуком (блоков)", "1.6", Gui.fmt(c.getDouble("hologram.height", 1.6)));
      b.input("Заголовок до открытия" + h, "", edit(c.getString("hologram.countdown-title", "{title}")));
      b.input("Текст до открытия" + h, "", edit(c.getString("hologram.countdown-text", "{time}")));
      b.input("Заголовок после открытия" + h, "", edit(c.getString("hologram.open-title", "{title}")));
      b.input("Текст после открытия" + h, "", edit(c.getString("hologram.open-text", "{time}")));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "hologram.height", Math.max(0.0, Math.min(10.0, dbl(r.in(), 1.6))));
         cset(pl, "hologram.countdown-title", T.color(r.in()));
         cset(pl, "hologram.countdown-text", T.color(r.in()));
         cset(pl, "hologram.open-title", T.color(r.in()));
         cset(pl, "hologram.open-text", T.color(r.in()));
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }

   private static void hud(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      String h = " ({title} {name} {place} {world} {x} {y} {z} {time})";
      boolean all = !"world".equalsIgnoreCase(c.getString("hud.audience", "all"));
      CustomForm.Builder b = CustomForm.builder().title("Табло в углу");
      b.toggle("Табло включено", c.getBoolean("hud.enabled", true));
      b.dropdown("Кому показывать", all ? 0 : 1, "Всем игрокам сервера", "Только в мире ивента");
      b.input("До открытия: строка 1" + h, "", edit(c.getString("hud.states.countdown.line1", "{title}")));
      b.input("До открытия: строка 2", "", edit(c.getString("hud.states.countdown.line2", "§fX: {x}  Y: {y}  Z: {z}")));
      b.input("Открыт: строка 1", "", edit(c.getString("hud.states.open.line1", "{title}")));
      b.input("Открыт: строка 2", "", edit(c.getString("hud.states.open.line2", "§fX: {x}  Y: {y}  Z: {z}")));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "hud.enabled", r.tg());
         cset(pl, "hud.audience", r.dd() == 0 ? "all" : "world");
         cset(pl, "hud.states.countdown.line1", T.color(r.in()));
         cset(pl, "hud.states.countdown.line2", T.color(r.in()));
         cset(pl, "hud.states.open.line1", T.color(r.in()));
         cset(pl, "hud.states.open.line2", T.color(r.in()));
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }

   private static String joinLines(List<String> l) {
      List<String> o = new ArrayList<>();
      for (String s : l) {
         o.add(s.isEmpty() ? "_" : edit(s));
      }
      return String.join(" | ", o);
   }

   private static List<String> splitLines(String s) {
      List<String> o = new ArrayList<>();
      for (String part : s.split(" \\| ", -1)) {
         o.add(part.trim().equals("_") ? "" : T.color(part));
      }
      return o;
   }

   private static void texts(EventsPlugin pl, Player p) {
      var c = pl.getConfig();
      String h = " (строки через « | », пустая строка - _ )";
      CustomForm.Builder b = CustomForm.builder().title("Тексты объявлений");
      b.input("Объявление: старт" + h, "", joinLines(c.getStringList("messages.start")));
      b.input("Объявление: открыт" + h, "", joinLines(c.getStringList("messages.open")));
      b.input("Объявление: конец" + h, "", joinLines(c.getStringList("messages.end")));
      b.input("Сундук ещё закрыт ({time})", "", edit(c.getString("messages.locked", "§cЕщё закрыто, откроется через §e{time}")));
      b.input("Область под защитой", "", edit(c.getString("messages.protected", "§cЭту область защищает ивент")));
      b.validResultHandler(res -> Bukkit.getScheduler().runTask(pl, () -> {
         Rd r = new Rd(res);
         cset(pl, "messages.start", splitLines(r.in()));
         cset(pl, "messages.open", splitLines(r.in()));
         cset(pl, "messages.end", splitLines(r.in()));
         cset(pl, "messages.locked", T.color(r.in()));
         cset(pl, "messages.protected", T.color(r.in()));
         pl.saveConfig();
         settings(pl, p);
      }));
      send(p, b.build());
   }
}
