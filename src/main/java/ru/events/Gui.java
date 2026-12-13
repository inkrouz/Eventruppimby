package ru.events;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Все настройки - в меню (/event). Обычные Bukkit-инвентари: Geyser показывает их Bedrock-игрокам сам.
 * ЛКМ/тап = больше, ПКМ/долгое нажатие = меньше; кнопка «Шаг» меняет размер шага (шифт не нужен).
 */
final class Gui {
   private Gui() {
   }

   abstract static class Menu implements InventoryHolder {
      final EventsPlugin pl;
      final Inventory inv;
      final Map<Integer, BiConsumer<Player, ClickType>> acts = new HashMap<>();
      int step = 1;

      Menu(EventsPlugin pl, int rows, String title) {
         this.pl = pl;
         this.inv = Bukkit.createInventory(this, rows * 9, T.c(title));
      }

      abstract void build();

      @Override
      public Inventory getInventory() {
         return this.inv;
      }

      void open(Player p) {
         this.refresh();
         p.openInventory(this.inv);
      }

      void refresh() {
         this.inv.clear();
         this.acts.clear();
         this.build();
      }

      void put(int slot, ItemStack it, BiConsumer<Player, ClickType> a) {
         this.inv.setItem(slot, it);
         if (a != null) {
            this.acts.put(slot, a);
         }
      }

      void info(int slot, ItemStack it) {
         this.inv.setItem(slot, it);
      }

      void back(int slot, Consumer<Player> to) {
         this.put(slot, T.item(Material.ARROW, "§7Назад"), (p, c) -> to.accept(p));
      }

      void bottom(Player p, int slot, ItemStack it) {
      }

      /** кнопка-число: ЛКМ + шаг, ПКМ - шаг */
      void num(int slot, Material m, String name, String shown, IntSupplier get, IntConsumer set, int min, int max, Runnable save) {
         this.put(slot, T.item(m, name, "§7Сейчас: §f" + shown, "§8ЛКМ: +" + this.step + "   ПКМ: -" + this.step), (p, c) -> {
            int v = get.getAsInt() + (c.isRightClick() ? -this.step : this.step);
            set.accept(Math.max(min, Math.min(max, v)));
            if (save != null) {
               save.run();
            }
            this.refresh();
         });
      }

      void toggle(int slot, Material m, String name, boolean val, Consumer<Boolean> set, Runnable save, String... extra) {
         List<String> lore = new ArrayList<>();
         lore.add("§7Сейчас: " + T.onOff(val));
         for (String s : extra) {
            lore.add(s);
         }
         lore.add("§8Нажми, чтобы переключить");
         this.put(slot, T.item(m, name, lore.toArray(new String[0])), (p, c) -> {
            set.accept(!val);
            if (save != null) {
               save.run();
            }
            this.refresh();
         });
      }

      /** предмет с курсора, положенный на кнопку меню; true - обработано */
      boolean cursor(Player p, ItemStack it) {
         return false;
      }

      void cfgInt(int slot, Material m, String name, String path, int def, int min, int max) {
         this.num(slot, m, name, String.valueOf(this.pl.getConfig().getInt(path, def)), () -> this.pl.getConfig().getInt(path, def), v -> this.pl.setCfg(path, v), min, max, null);
      }

      /** число с дробью: хранится v/scale, кнопка двигает целое v */
      void cfgDec(int slot, Material m, String name, String path, double def, int scale, int min, int max) {
         double cur = this.pl.getConfig().getDouble(path, def);
         this.num(slot, m, name, fmt(cur), () -> (int)Math.round(this.pl.getConfig().getDouble(path, def) * scale), v -> this.pl.setCfg(path, v / (double)scale), min, max, null);
      }

      void cfgToggle(int slot, Material m, String name, String path, boolean def, String... extra) {
         this.toggle(slot, m, name, this.pl.getConfig().getBoolean(path, def), v -> this.pl.setCfg(path, v), null, extra);
      }

      void cfgText(int slot, Material m, String name, String path, String def, String hint) {
         String cur = this.pl.getConfig().getString(path, def);
         this.put(slot, T.item(m, name, "§7Сейчас: §r" + cur, "§8" + hint, "§8Нажми, чтобы изменить"), (p, c) -> this.pl.prompt.ask(p, "Введи новый текст (цвета через &)", s -> {
            if (s != null) {
               this.pl.setCfg(path, T.color(s));
            }
            this.open(p);
         }));
      }

      void cfgLines(int slot, Material m, String name, String path) {
         List<String> cur = this.pl.getConfig().getStringList(path);
         List<String> lore = new ArrayList<>();
         lore.add("§7Строк: §f" + cur.size());
         for (int i = 0; i < cur.size() && i < 8; i++) {
            lore.add("§8" + (i + 1) + ". §r" + (cur.get(i).isEmpty() ? "§8(пусто)" : cur.get(i)));
         }
         lore.add("§8Нажми, чтобы изменить");
         this.put(slot, T.item(m, name, lore.toArray(new String[0])), (p, c) -> this.pl.prompt.ask(p, "Введи строки через | (пустая строка - _ ; цвета через &)", s -> {
            if (s != null) {
               List<String> out = new ArrayList<>();
               for (String part : s.split("\\|", -1)) {
                  out.add(part.equals("_") ? "" : T.color(part));
               }
               this.pl.setCfg(path, out);
            }
            this.open(p);
         }));
      }

      void stepBtn(int slot, int... opts) {
         this.put(slot, T.item(Material.HOPPER, "§eШаг: §f" + this.step, "§7Меняет шаг у кнопок с числами", "§8Нажми, чтобы сменить"), (p, c) -> {
            int next = opts[0];
            for (int i = 0; i < opts.length; i++) {
               if (opts[i] == this.step) {
                  next = opts[(i + 1) % opts.length];
                  break;
               }
            }
            this.step = next;
            this.refresh();
         });
      }
   }

   static final class Listener implements org.bukkit.event.Listener {
      private final EventsPlugin pl;

      Listener(EventsPlugin pl) {
         this.pl = pl;
      }

      @EventHandler(priority = EventPriority.HIGH)
      public void onClick(InventoryClickEvent e) {
         Inventory top = e.getView().getTopInventory();
         if (!(top.getHolder() instanceof Menu m)) {
            return;
         }
         e.setCancelled(true);
         if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() == null) {
            return;
         }
         if (!p.hasPermission("events.admin")) {
            p.closeInventory();
            return;
         }
         if (e.getClickedInventory() == top) {
            ItemStack cur = e.getCursor();
            if (cur != null && !cur.getType().isAir() && m.cursor(p, cur.clone())) {
               return;
            }
            var a = m.acts.get(e.getSlot());
            if (a != null) {
               a.accept(p, e.getClick());
            }
         } else {
            ItemStack it = e.getCurrentItem();
            if (it != null && !it.getType().isAir()) {
               m.bottom(p, e.getSlot(), it.clone());
            }
         }
      }

      @EventHandler(priority = EventPriority.HIGH)
      public void onDrag(InventoryDragEvent e) {
         if (e.getView().getTopInventory().getHolder() instanceof Menu) {
            e.setCancelled(true);
         }
      }
   }

   // ───────────────────────── главное меню ─────────────────────────

   static final class Main extends Menu {
      private final int page;

      Main(EventsPlugin pl, int page) {
         super(pl, 6, "§8Ивенты");
         this.page = page;
      }

      @Override
      void build() {
         List<EventDef> all = this.pl.events();
         int from = this.page * 45;
         for (int i = 0; i < 45 && from + i < all.size(); i++) {
            EventDef d = all.get(from + i);
            ActiveEvent a = this.pl.activeOf(d);
            ItemStack it = T.item(a != null ? Material.ENDER_CHEST : Material.CHEST, d.title,
               "§7Мир: §f" + d.world, "§7Ценность: §f" + d.rarity, "§7Открыт: §f" + T.time(d.duration),
               a != null ? "§aИдёт: " + a.state + " §7(" + a.cx + " " + a.cy + " " + a.cz + ")" : "§8Не идёт",
               "§8Нажми для настроек");
            this.put(i, it, (p, c) -> new EventMenu(this.pl, d).open(p));
         }
         if (this.page > 0) {
            this.put(45, T.item(Material.ARROW, "§7Назад"), (p, c) -> new Main(this.pl, this.page - 1).open(p));
         }
         if (from + 45 < all.size()) {
            this.put(53, T.item(Material.ARROW, "§7Дальше"), (p, c) -> new Main(this.pl, this.page + 1).open(p));
         }
         this.put(46, T.item(Material.COMPARATOR, "§bОбщие настройки", "§7Поиск места, регенерация, голограммы,", "§7табло, тексты - всё из меню"), (p, c) -> settings(this.pl).open(p));
         this.put(47, T.item(Material.EMERALD, "§aСоздать ивент"), (p, c) -> this.pl.prompt.ask(p, "Введи название нового ивента", s -> {
            if (s != null && !s.isBlank()) {
               if (this.pl.event(s) != null) {
                  p.sendMessage(T.c("§cИвент с таким именем уже есть"));
               } else {
                  new EventMenu(this.pl, this.pl.createEvent(s)).open(p);
                  return;
               }
            }
            new Main(this.pl, 0).open(p);
         }));
         this.put(48, T.item(Material.GRASS_BLOCK, "§aЗоны регенерации", "§7Зоны, которые сами восстанавливаются"), (p, c) -> new ZonesMenu(this.pl).open(p));
         this.put(49, T.item(Material.CLOCK, "§eНакат ивентов", "§7Автозапуск из пула по редкости", "§7Сейчас: " + T.onOff(this.pl.auto.enabled)), (p, c) -> new AutoMenu(this.pl).open(p));
         this.put(50, T.item(Material.GOLDEN_AXE, "§6Топор выделения", "§7Для структур и зон"), (p, c) -> {
            p.getInventory().addItem(this.pl.wand());
            p.sendMessage(T.c("§aТопор выдан: ЛКМ - точка 1, ПКМ - точка 2"));
         });
         this.put(51, T.item(Material.COMMAND_BLOCK, "§7Перезагрузить настройки"), (p, c) -> {
            this.pl.reloadAll();
            new Main(this.pl, 0).open(p);
         });
         this.put(52, T.item(Material.BARRIER, "§cОстановить все идущие"), (p, c) -> {
            for (ActiveEvent a : new ArrayList<>(this.pl.activeEvents())) {
               this.pl.stopEvent(a);
            }
            this.refresh();
         });
      }
   }

   // ───────────────────────── настройки ивента ─────────────────────────

   static final class EventMenu extends Menu {
      private final EventDef d;
      private boolean confirm;

      EventMenu(EventsPlugin pl, EventDef d) {
         super(pl, 6, "§8" + T.strip(d.title));
         this.d = d;
      }

      private void save() {
         this.pl.saveEvent(this.d);
      }

      @Override
      void build() {
         EventDef d = this.d;
         this.put(0, T.item(Material.NAME_TAG, "§eНазвание", "§7Сейчас: §r" + d.title, "§8Цвета через &"), (p, c) -> this.pl.prompt.ask(p, "Введи новое название (цвета через &)", s -> {
            if (s != null && !s.isBlank()) {
               d.title = T.color(s);
               this.save();
            }
            new EventMenu(this.pl, d).open(p);
         }));
         this.put(1, T.item(Material.COMPASS, "§eМесто (текст в объявлении)", "§7Сейчас: §f" + (d.place.isEmpty() ? "мир ивента" : d.place)), (p, c) -> this.pl.prompt.ask(p, "Введи название места (например: Пустошь)", s -> {
            if (s != null) {
               d.place = T.color(s);
               this.save();
            }
            new EventMenu(this.pl, d).open(p);
         }));
         this.put(2, T.item(Material.GRASS_BLOCK, "§eМир", "§7Сейчас: §f" + d.world, "§8Нажми, чтобы выбрать"), (p, c) -> new WorldPick(this.pl, w -> {
            d.world = w;
            this.save();
         }, pl2 -> new EventMenu(this.pl, d).open(pl2)).open(p));
         this.num(3, Material.NETHER_STAR, "§eЦенность мистика (1-100)", String.valueOf(d.rarity), () -> d.rarity, v -> d.rarity = v, 1, 100, this::save);
         this.num(4, Material.CLOCK, "§eОткрыт для лута (сек)", T.time(d.duration), () -> d.duration, v -> d.duration = v, 10, 86400, this::save);
         this.num(5, Material.REPEATER, "§eДо открытия (сек)", T.time(d.delay), () -> d.delay, v -> d.delay = v, 0, 86400, this::save);
         this.num(6, Material.SHIELD, "§eПриват вокруг (блоков)", String.valueOf(d.protectRadius), () -> d.protectRadius, v -> d.protectRadius = v, 0, 64, this::save);
         this.stepBtn(7, 1, 5, 10, 60, 300, 1000);

         this.toggle(9, Material.ENDER_PEARL, "§eСлучайные координаты", d.randomSpawn, v -> d.randomSpawn = v, this::save);
         this.put(10, T.item(Material.LODESTONE, "§eЦентр поиска", "§7Сейчас: §f" + (d.hasCenter ? d.randCx + " " + d.randCz : "центр границы мира"),
            "§8ЛКМ: центр = где стою", "§8ПКМ: сбросить"), (p, c) -> {
            if (c.isRightClick()) {
               d.hasCenter = false;
            } else {
               d.hasCenter = true;
               d.randCx = p.getLocation().getBlockX();
               d.randCz = p.getLocation().getBlockZ();
               d.world = p.getWorld().getName();
            }
            this.save();
            this.refresh();
         });
         this.num(11, Material.IRON_NUGGET, "§eРадиус поиска: от", String.valueOf(d.randMin), () -> d.randMin, v -> d.randMin = Math.min(v, d.randMax - 1), 0, 30000000, this::save);
         this.num(12, Material.GOLD_NUGGET, "§eРадиус поиска: до", String.valueOf(d.randMax), () -> d.randMax, v -> d.randMax = Math.max(v, d.randMin + 1), 1, 30000000, this::save);
         this.num(13, Material.LADDER, "§eСмещение по высоте", String.valueOf(d.yOffset), () -> d.yOffset, v -> d.yOffset = v, -64, 64, this::save);
         this.put(14, T.item(Material.RED_BED, "§eФиксированное место", "§7Сейчас: §f" + (d.hasOrigin ? d.ox + " " + d.oy + " " + d.oz : "не задано"),
            "§7Работает, если случайные координаты выключены", "§8Нажми: угол структуры = где стою"), (p, c) -> {
            Location l = p.getLocation();
            d.hasOrigin = true;
            d.ox = l.getBlockX();
            d.oy = l.getBlockY();
            d.oz = l.getBlockZ();
            d.world = p.getWorld().getName();
            this.save();
            this.refresh();
         });

         this.toggle(18, Material.BELL, "§eОбъявления в чат", d.announce, v -> d.announce = v, this::save);
         this.toggle(19, Material.OAK_SIGN, "§eТабло в углу экрана", d.hud, v -> d.hud = v, this::save);
         this.toggle(20, Material.DAYLIGHT_DETECTOR, "§eВходит в накат", d.auto, v -> d.auto = v, this::save);
         this.toggle(21, Material.BARREL, "§eКончить, когда всё забрали", d.finishWhenEmpty, v -> d.finishWhenEmpty = v, this::save);
         this.put(22, T.item(Material.WRITABLE_BOOK, "§eЗапуск по времени", "§7Сейчас: §f" + (d.times.isEmpty() ? "нет" : String.join(" ", d.times)), "§8Формат: 18:00 21:30 (по времени сервера)"), (p, c) -> this.pl.prompt.ask(p, "Введи время запуска через пробел (18:00 21:30) или «-» чтобы убрать", s -> {
            if (s != null) {
               d.times.clear();
               for (String t : s.split("\\s+")) {
                  if (t.matches("\\d{1,2}:\\d{2}")) {
                     String[] hm = t.split(":");
                     int h = Integer.parseInt(hm[0]);
                     int m = Integer.parseInt(hm[1]);
                     if (h < 24 && m < 60) {
                        d.times.add(String.format("%02d:%02d", h, m));
                     }
                  }
               }
               this.save();
            }
            new EventMenu(this.pl, d).open(p);
         }));

         int items = 0;
         for (LootSet s : d.sets) {
            items += s.items.size();
         }
         this.put(27, T.item(Material.CHEST, "§aЛут", "§7Наборов: §f" + d.sets.size(), "§7Предметов: §f" + items), (p, c) -> new LootMenu(this.pl, d).open(p));
         this.put(28, T.item(Material.STRUCTURE_BLOCK, "§aСтруктура", "§7Сейчас: §f" + (d.structure.isEmpty() ? "один сундук" : d.structure), "§8Нажми, чтобы выбрать или сохранить"), (p, c) -> new StructPick(this.pl, d).open(p));
         this.put(29, T.item(Material.GRAY_DYE, "§7Убрать структуру (один сундук)"), (p, c) -> {
            d.structure = "";
            this.save();
            this.refresh();
         });

         ActiveEvent a = this.pl.activeOf(d);
         this.put(36, T.item(Material.LIME_CONCRETE, "§aЗапустить сейчас", a != null ? "§cУже идёт" : "§7Место ищется без лагов"), (p, c) -> {
            String err = this.pl.startEvent(d, -1, p);
            p.sendMessage(T.c(err == null ? "§aЗапускаю, ищу место..." : "§c" + err));
            p.closeInventory();
         });
         this.put(37, T.item(Material.RED_CONCRETE, "§cОстановить"), (p, c) -> {
            ActiveEvent x = this.pl.activeOf(d);
            if (x != null) {
               this.pl.stopEvent(x);
            }
            this.refresh();
         });
         if (a != null) {
            this.put(38, T.item(Material.ENDER_EYE, "§bТелепорт к ивенту", "§7" + a.cx + " " + a.cy + " " + a.cz), (p, c) -> {
               p.teleport(new Location(a.w, a.cx + 0.5, a.cy + 1, a.cz + 0.5));
               p.closeInventory();
            });
         }
         this.put(40, T.item(Material.TNT, this.confirm ? "§4Нажми ещё раз - удалить навсегда" : "§cУдалить ивент"), (p, c) -> {
            if (!this.confirm) {
               this.confirm = true;
               this.refresh();
            } else {
               this.pl.deleteEvent(d);
               new Main(this.pl, 0).open(p);
            }
         });
         this.back(45, p -> new Main(this.pl, 0).open(p));
      }
   }

   // ───────────────────────── выбор мира / структуры ─────────────────────────

   static final class WorldPick extends Menu {
      private final Consumer<String> pick;
      private final Consumer<Player> back;

      WorldPick(EventsPlugin pl, Consumer<String> pick, Consumer<Player> back) {
         super(pl, 6, "§8Выбери мир");
         this.pick = pick;
         this.back = back;
      }

      @Override
      void build() {
         int i = 0;
         for (World w : Bukkit.getWorlds()) {
            if (i >= 45) {
               break;
            }
            Material m = switch (w.getEnvironment()) {
               case NETHER -> Material.NETHERRACK;
               case THE_END -> Material.END_STONE;
               default -> Material.GRASS_BLOCK;
            };
            String n = w.getName();
            this.put(i++, T.item(m, "§f" + n, "§7Игроков: " + w.getPlayers().size()), (p, c) -> {
               this.pick.accept(n);
               this.back.accept(p);
            });
         }
         this.back(49, this.back);
      }
   }

   static final class StructPick extends Menu {
      private final EventDef d;

      StructPick(EventsPlugin pl, EventDef d) {
         super(pl, 6, "§8Структура ивента");
         this.d = d;
      }

      @Override
      void build() {
         List<String> list = this.pl.structures();
         for (int i = 0; i < 45 && i < list.size(); i++) {
            String n = list.get(i);
            boolean cur = n.equals(this.d.structure);
            this.put(i, T.item(cur ? Material.LIME_CONCRETE : Material.STRUCTURE_BLOCK, "§f" + n, cur ? "§aВыбрана" : "§8Нажми, чтобы выбрать"), (p, c) -> {
               this.d.structure = n;
               this.pl.saveEvent(this.d);
               new EventMenu(this.pl, this.d).open(p);
            });
         }
         this.put(48, T.item(Material.GOLDEN_AXE, "§6Сохранить выделение как структуру", "§7Сначала выдели область топором", "§7Сундуки сохранятся пустыми, лут даёт плагин"), (p, c) -> this.pl.prompt.ask(p, "Введи имя новой структуры", s -> {
            if (s != null && !s.isBlank()) {
               String err = this.pl.saveStructure(p, s);
               if (err != null) {
                  p.sendMessage(T.c("§c" + err));
               }
            }
            new StructPick(this.pl, this.d).open(p);
         }));
         this.back(45, p -> new EventMenu(this.pl, this.d).open(p));
      }
   }

   // ───────────────────────── лут ─────────────────────────

   static final class LootMenu extends Menu {
      private final EventDef d;

      LootMenu(EventsPlugin pl, EventDef d) {
         super(pl, 6, "§8Лут: " + T.strip(d.title));
         this.d = d;
      }

      @Override
      void build() {
         for (int i = 0; i < 45 && i < this.d.sets.size(); i++) {
            LootSet s = this.d.sets.get(i);
            this.put(i, T.item(Material.CHEST, "§f" + s.name, "§7Предметов: §f" + s.items.size(), "§7Шанс набора: §f" + fmt(s.chance) + "%",
               "§7Бросков: §f" + s.rolls, "§7Режим: §f" + (s.one ? "один предмет за бросок" : "каждый предмет отдельно"), "§8Нажми, чтобы изменить"), (p, c) -> new SetMenu(this.pl, this.d, s).open(p));
         }
         this.put(49, T.item(Material.EMERALD, "§aНовый набор"), (p, c) -> {
            LootSet s = new LootSet();
            s.name = "Набор " + (this.d.sets.size() + 1);
            this.d.sets.add(s);
            this.pl.saveEvent(this.d);
            new SetMenu(this.pl, this.d, s).open(p);
         });
         this.back(45, p -> new EventMenu(this.pl, this.d).open(p));
      }
   }

   static String fmt(double v) {
      return v == Math.floor(v) ? String.valueOf((long)v) : String.format("%.1f", v);
   }

   static final class SetMenu extends Menu {
      private final EventDef d;
      private final LootSet s;
      private boolean deleteMode;
      private boolean confirm;

      SetMenu(EventsPlugin pl, EventDef d, LootSet s) {
         super(pl, 6, "§8Набор: " + T.strip(s.name));
         this.d = d;
         this.s = s;
         this.step = 5;
      }

      private void save() {
         this.pl.saveEvent(this.d);
      }

      @Override
      void build() {
         for (int i = 0; i < 45 && i < this.s.items.size(); i++) {
            LootItem li = this.s.items.get(i);
            ItemStack show = li.item.clone();
            ItemMeta im = show.getItemMeta();
            if (im != null) {
               List<net.kyori.adventure.text.Component> lore = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
               lore.add(T.c("§7Шанс: §e" + fmt(li.chance) + "%"));
               lore.add(T.c(this.deleteMode ? "§cНажми - убрать из набора" : "§8ЛКМ: +" + this.step + "%   ПКМ: -" + this.step + "%"));
               im.lore(lore);
               show.setItemMeta(im);
            }
            this.put(i, show, (p, c) -> {
               if (this.deleteMode) {
                  this.s.items.remove(li);
               } else {
                  li.chance = Math.max(0.0, Math.min(100.0, li.chance + (c.isRightClick() ? -this.step : this.step)));
               }
               this.save();
               this.refresh();
            });
         }
         this.back(45, p -> {
            if (FormsGate.usable(p)) {
               Forms.lootSet(this.pl, p, this.d, this.s);
            } else {
               new LootMenu(this.pl, this.d).open(p);
            }
         });
         this.put(46, T.item(this.deleteMode ? Material.TNT : Material.COMPARATOR, this.deleteMode ? "§cРежим: удаление" : "§aРежим: шанс", "§8Нажми, чтобы переключить"), (p, c) -> {
            this.deleteMode = !this.deleteMode;
            this.refresh();
         });
         this.stepBtn(47, 1, 5, 10, 25);
         this.toggle(48, Material.HOPPER, "§eОдин предмет за бросок", this.s.one, v -> this.s.one = v, this::save, "§7Выкл: каждый предмет бросается отдельно");
         this.num(49, Material.REPEATER, "§eБросков", String.valueOf(this.s.rolls), () -> this.s.rolls, v -> this.s.rolls = v, 1, 64, this::save);
         this.put(50, T.item(Material.NETHER_STAR, "§eШанс набора", "§7Сейчас: §f" + fmt(this.s.chance) + "%", "§8ЛКМ: +" + this.step + "   ПКМ: -" + this.step), (p, c) -> {
            this.s.chance = Math.max(0.0, Math.min(100.0, this.s.chance + (c.isRightClick() ? -this.step : this.step)));
            this.save();
            this.refresh();
         });
         this.put(51, T.item(Material.NAME_TAG, "§eПереименовать", "§7" + this.s.name), (p, c) -> this.pl.prompt.ask(p, "Введи название набора", t -> {
            if (t != null && !t.isBlank()) {
               this.s.name = t;
               this.save();
            }
            new SetMenu(this.pl, this.d, this.s).open(p);
         }));
         this.put(52, T.item(Material.TNT, this.confirm ? "§4Нажми ещё раз - удалить набор" : "§cУдалить набор"), (p, c) -> {
            if (!this.confirm) {
               this.confirm = true;
               this.refresh();
            } else {
               this.d.sets.remove(this.s);
               this.save();
               new LootMenu(this.pl, this.d).open(p);
            }
         });
         this.put(53, T.item(Material.BOOK, "§bКак добавить предмет", "§7Нажми на предмет в СВОЁМ инвентаре", "§7(нижняя часть) - он добавится в набор", "§7Или возьми предмет и положи на пустой слот", "§7Или нажми сюда - добавится предмет из руки", "§7Кастом-предметы сохраняются целиком (NBT, модель)", "§7Максимум 45 предметов"), (p, c) -> {
            ItemStack h = p.getInventory().getItemInMainHand();
            if (h.getType().isAir()) {
               p.sendMessage(T.c("§cВ руке пусто"));
            } else {
               this.add(p, h.clone());
            }
         });
      }

      private void add(Player p, ItemStack it) {
         if (this.s.items.size() >= 45) {
            p.sendMessage(T.c("§cВ наборе уже 45 предметов"));
            return;
         }
         LootItem li = LootItem.make(it, 100.0);
         if (li == null) {
            p.sendMessage(T.c("§cЭтот предмет не проходит запись/чтение (данные потеряются), не добавлен"));
            return;
         }
         this.s.items.add(li);
         this.save();
         this.refresh();
      }

      @Override
      void bottom(Player p, int slot, ItemStack it) {
         this.add(p, it);
      }

      @Override
      boolean cursor(Player p, ItemStack it) {
         this.add(p, it);
         return true;
      }
   }

   // ───────────────────────── накат ─────────────────────────

   static final class AutoMenu extends Menu {
      AutoMenu(EventsPlugin pl) {
         super(pl, 3, "§8Накат ивентов");
         this.step = 60;
      }

      @Override
      void build() {
         AutoSpawn a = this.pl.auto;
         this.put(10, T.item(a.enabled ? Material.LIME_CONCRETE : Material.RED_CONCRETE, "§eНакат: " + T.onOff(a.enabled),
            a.enabled ? "§7До следующего запуска: §f" + T.time(a.secondsLeft()) : "§8Выключен", "§8Нажми, чтобы переключить"), (p, c) -> {
            a.setEnabled(!a.enabled);
            this.refresh();
         });
         this.num(11, Material.CLOCK, "§eКак часто запускать", T.time(a.interval), () -> a.interval, v -> a.interval = v, 30, 604800, a::save);
         this.num(12, Material.CHEST, "§eОбычных одновременно", String.valueOf(a.maxNormal), () -> a.maxNormal, v -> a.maxNormal = v, 1, 10, a::save);
         this.num(13, Material.NETHER_STAR, "§eРедкий с ценности", String.valueOf(a.rareFrom), () -> a.rareFrom, v -> a.rareFrom = v, 1, 100, a::save);
         this.num(14, Material.ENDER_CHEST, "§eРедких одновременно", String.valueOf(a.rareMax), () -> a.rareMax, v -> a.rareMax = v, 0, 10, a::save);
         this.put(15, T.item(Material.FIREWORK_ROCKET, "§aЗапустить один сейчас"), (p, c) -> {
            a.fire();
            p.sendMessage(T.c("§aПробую запустить ивент из пула"));
         });
         this.stepBtn(16, 10, 60, 300, 3600);
         this.back(18, p -> new Main(this.pl, 0).open(p));
      }
   }

   // ───────────────────────── зоны регенерации ─────────────────────────

   static final class ZonesMenu extends Menu {
      ZonesMenu(EventsPlugin pl) {
         super(pl, 6, "§8Зоны регенерации");
      }

      @Override
      void build() {
         List<RegenZone> zs = this.pl.zones();
         for (int i = 0; i < 45 && i < zs.size(); i++) {
            RegenZone z = zs.get(i);
            this.put(i, T.item(Material.GRASS_BLOCK, z.title, "§7Мир: §f" + z.world, "§7Размер: §f" + (z.x2 - z.x1 + 1) + "x" + (z.y2 - z.y1 + 1) + "x" + (z.z2 - z.z1 + 1),
               "§7Каждые: §f" + T.time(z.every), "§7Изменено блоков: §f" + z.pending()), (p, c) -> new ZoneMenu(this.pl, z).open(p));
         }
         this.put(49, T.item(Material.EMERALD, "§aСоздать зону из выделения", "§7Выдели область топором, потом нажми"), (p, c) -> {
            Location[] r = this.pl.region(p);
            if (r == null) {
               p.sendMessage(T.c("§cСначала выдели область топором (две точки в одном мире)"));
               return;
            }
            long vol = (long)(r[1].getBlockX() - r[0].getBlockX() + 1) * (r[1].getBlockY() - r[0].getBlockY() + 1) * (r[1].getBlockZ() - r[0].getBlockZ() + 1);
            if (vol > this.pl.getConfig().getLong("structure.max-blocks", 2000000L)) {
               p.sendMessage(T.c("§cСлишком большая область: " + vol + " блоков"));
               return;
            }
            this.pl.prompt.ask(p, "Введи название зоны", s -> {
               if (s != null && !s.isBlank() && this.pl.zone(s) == null) {
                  RegenZone z = this.pl.createZone(s, r[0], r[1]);
                  p.sendMessage(T.c("§7Снимаю снимок зоны..."));
                  z.takeSnapshot(() -> p.sendMessage(T.c("§aЗона §f" + z.name + " §aготова и работает")));
               } else if (s != null) {
                  p.sendMessage(T.c("§cПустое имя или зона уже есть"));
               }
               new ZonesMenu(this.pl).open(p);
            });
         });
         this.back(45, p -> new Main(this.pl, 0).open(p));
      }
   }

   static final class ZoneMenu extends Menu {
      private final RegenZone z;
      private boolean confirm;

      ZoneMenu(EventsPlugin pl, RegenZone z) {
         super(pl, 3, "§8Зона: " + T.strip(z.title));
         this.z = z;
         this.step = 30;
      }

      @Override
      void build() {
         RegenZone z = this.z;
         this.num(10, Material.CLOCK, "§eВосстанавливать каждые", T.time(z.every), () -> z.every, v -> z.every = v, 5, 86400, z::save);
         this.num(11, Material.BELL, "§eПредупредить за (сек)", String.valueOf(z.warn), () -> z.warn, v -> z.warn = v, 0, 600, z::save);
         this.toggle(12, Material.HOPPER, "§eУбирать выпавшие предметы", z.clearItems, v -> z.clearItems = v, z::save);
         this.put(13, T.item(Material.LIME_CONCRETE, "§aВосстановить сейчас", "§7Изменено блоков: §f" + z.pending(), "§7Заодно полная сверка со снимком"), (p, c) -> {
            z.restore(true);
            p.sendMessage(T.c("§aЗона восстанавливается"));
         });
         this.put(14, T.item(Material.GOLDEN_AXE, "§6Обновить снимок", "§7Новая область = текущее выделение топором", "§7Новый вид зоны запомнится как «правильный»"), (p, c) -> {
            Location[] r = this.pl.region(p);
            if (r == null || !r[0].getWorld().getName().equals(z.world)) {
               p.sendMessage(T.c("§cВыдели топором область в мире зоны"));
               return;
            }
            z.x1 = r[0].getBlockX();
            z.y1 = r[0].getBlockY();
            z.z1 = r[0].getBlockZ();
            z.x2 = r[1].getBlockX();
            z.y2 = r[1].getBlockY();
            z.z2 = r[1].getBlockZ();
            p.sendMessage(T.c("§7Снимаю новый снимок..."));
            z.takeSnapshot(() -> p.sendMessage(T.c("§aСнимок обновлён")));
         });
         this.stepBtn(15, 5, 30, 60, 300);
         this.put(16, T.item(Material.TNT, this.confirm ? "§4Нажми ещё раз - удалить зону" : "§cУдалить зону"), (p, c) -> {
            if (!this.confirm) {
               this.confirm = true;
               this.refresh();
            } else {
               this.pl.deleteZone(z);
               new ZonesMenu(this.pl).open(p);
            }
         });
         this.back(18, p -> new ZonesMenu(this.pl).open(p));
      }
   }

   // ───────────────────────── общие настройки (config.yml) ─────────────────────────

   static final class CfgPage extends Menu {
      private final Consumer<CfgPage> b;

      CfgPage(EventsPlugin pl, int rows, String title, int step, Consumer<CfgPage> b) {
         super(pl, rows, title);
         this.step = step;
         this.b = b;
      }

      @Override
      void build() {
         this.b.accept(this);
      }
   }

   static CfgPage settings(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Общие настройки", 1, m -> {
         m.cfgInt(10, Material.REPEATER, "§eБюджет на тик (мс)", "tick-budget-ms", 6, 1, 50);
         m.cfgInt(11, Material.STRUCTURE_BLOCK, "§eМакс. блоков в структуре/зоне", "structure.max-blocks", 2000000, 1000, 50000000);
         m.put(12, T.item(Material.MAP, "§aПоиск места"), (p, c) -> locate(pl).open(p));
         m.put(13, T.item(Material.GRASS_BLOCK, "§aРегенерация зон"), (p, c) -> regen(pl).open(p));
         m.put(14, T.item(Material.ARMOR_STAND, "§aГолограммы"), (p, c) -> holo(pl).open(p));
         m.put(15, T.item(Material.OAK_SIGN, "§aТабло в углу"), (p, c) -> hud(pl).open(p));
         m.put(16, T.item(Material.WRITABLE_BOOK, "§aТексты объявлений"), (p, c) -> texts(pl).open(p));
         m.stepBtn(26, 1, 5, 10, 100, 1000, 10000, 100000, 1000000);
         m.back(18, p -> new Main(pl, 0).open(p));
      });
   }

   static CfgPage locate(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Поиск места", 1, m -> {
         m.cfgInt(10, Material.COMPASS, "§eПопыток найти место", "locate.attempts", 40, 1, 500);
         m.cfgInt(11, Material.LADDER, "§eМакс. перепад высот", "locate.max-slope", 4, 0, 64);
         m.cfgInt(12, Material.ENDER_PEARL, "§eМин. расстояние между ивентами", "locate.min-distance-between-events", 150, 0, 10000);
         m.put(13, T.item(Material.WATER_BUCKET, "§eЗапретные биомы", "§7Сейчас: §f" + String.join(" ", pl.getConfig().getStringList("locate.avoid-biomes"))), (p, c) -> biomes(pl).open(p));
         m.stepBtn(26, 1, 5, 10, 50, 100, 500);
         m.back(18, p -> settings(pl).open(p));
      });
   }

   static CfgPage biomes(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Запретные биомы", 1, m -> {
         String path = "locate.avoid-biomes";
         String[] all = {"ocean", "river", "beach", "swamp", "desert", "jungle", "mountain", "snow", "frozen", "forest", "dark_forest", "badlands", "savanna", "taiga", "cave", "plains"};
         List<String> cur = pl.getConfig().getStringList(path);
         for (int i = 0; i < all.length; i++) {
            String b = all[i];
            boolean on = cur.contains(b);
            m.put(i, T.item(on ? Material.RED_CONCRETE : Material.LIME_CONCRETE, "§f" + b, on ? "§cЗапрещён" : "§aРазрешён", "§8Нажми, чтобы переключить"), (p, c) -> {
               List<String> l = new ArrayList<>(pl.getConfig().getStringList(path));
               if (!l.remove(b)) {
                  l.add(b);
               }
               pl.setCfg(path, l);
               m.refresh();
            });
         }
         m.put(22, T.item(Material.NAME_TAG, "§eСвой список текстом", "§7Сейчас: §f" + String.join(" ", cur), "§8Части названий биомов через пробел, «-» - очистить"), (p, c) -> pl.prompt.ask(p, "Введи части названий биомов через пробел (или «-»)", s -> {
            if (s != null) {
               List<String> l = new ArrayList<>();
               for (String x : s.toLowerCase().split("\\s+")) {
                  if (!x.isBlank() && !x.equals("-")) {
                     l.add(x);
                  }
               }
               pl.setCfg(path, l);
            }
            m.open(p);
         }));
         m.back(18, p -> locate(pl).open(p));
      });
   }

   static CfgPage regen(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Регенерация зон", 1, m -> {
         m.cfgInt(10, Material.CLOCK, "§eПолная сверка раз в N циклов", "regen.full-check-every", 6, 1, 100);
         m.cfgInt(11, Material.BELL, "§eРадиус оповещения (блоков)", "regen.notify-radius", 32, 0, 512);
         m.cfgText(12, Material.PAPER, "§eТекст предупреждения", "regen.messages.warn", "", "{title} {sec}");
         m.cfgText(13, Material.PAPER, "§eТекст «готово»", "regen.messages.done", "", "{title}");
         m.stepBtn(26, 1, 5, 10, 50);
         m.back(18, p -> settings(pl).open(p));
      });
   }

   static CfgPage holo(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Голограммы", 1, m -> {
         m.cfgDec(10, Material.LADDER, "§eВысота над сундуком (×0.1 блока)", "hologram.height", 1.6, 10, 0, 100);
         m.cfgText(11, Material.NAME_TAG, "§eЗаголовок до открытия", "hologram.countdown-title", "{title}", "{title} {name} {place} {time}");
         m.cfgText(12, Material.PAPER, "§eТекст до открытия", "hologram.countdown-text", "{time}", "{time} {title} {place}");
         m.cfgText(13, Material.NAME_TAG, "§eЗаголовок после открытия", "hologram.open-title", "{title}", "{title} {name} {place} {time}");
         m.cfgText(14, Material.PAPER, "§eТекст после открытия", "hologram.open-text", "{time}", "{time} {title} {place}");
         m.stepBtn(26, 1, 5, 10);
         m.back(18, p -> settings(pl).open(p));
      });
   }

   static CfgPage hud(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Табло в углу", 1, m -> {
         m.cfgToggle(10, Material.OAK_SIGN, "§eТабло включено", "hud.enabled", true);
         boolean all = !"world".equalsIgnoreCase(pl.getConfig().getString("hud.audience", "all"));
         m.put(11, T.item(Material.PLAYER_HEAD, "§eКому показывать", "§7Сейчас: §f" + (all ? "всем игрокам сервера" : "только в мире ивента"), "§8Нажми, чтобы переключить"), (p, c) -> {
            pl.setCfg("hud.audience", all ? "world" : "all");
            m.refresh();
         });
         String h = "{title} {name} {place} {world} {x} {y} {z} {time}";
         m.cfgText(12, Material.NAME_TAG, "§eДо открытия: строка 1", "hud.states.countdown.line1", "{title}", h);
         m.cfgText(13, Material.PAPER, "§eДо открытия: строка 2", "hud.states.countdown.line2", "§fX: {x}  Y: {y}  Z: {z}", h);
         m.cfgText(14, Material.NAME_TAG, "§eОткрыт: строка 1", "hud.states.open.line1", "{title}", h);
         m.cfgText(15, Material.PAPER, "§eОткрыт: строка 2", "hud.states.open.line2", "§fX: {x}  Y: {y}  Z: {z}", h);
         m.back(18, p -> settings(pl).open(p));
      });
   }

   static CfgPage texts(EventsPlugin pl) {
      return new CfgPage(pl, 3, "§8Тексты", 1, m -> {
         m.cfgLines(10, Material.BELL, "§eОбъявление: старт", "messages.start");
         m.cfgLines(11, Material.BELL, "§eОбъявление: открыт", "messages.open");
         m.cfgLines(12, Material.BELL, "§eОбъявление: конец", "messages.end");
         m.cfgText(13, Material.BARRIER, "§eСундук ещё закрыт", "messages.locked", "§cЕщё закрыто, откроется через §e{time}", "{time}");
         m.cfgText(14, Material.SHIELD, "§eОбласть под защитой", "messages.protected", "§cЭту область защищает ивент", "");
         m.back(18, p -> settings(pl).open(p));
      });
   }
}
