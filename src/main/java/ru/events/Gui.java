package ru.events;

import cn.nukkit.Player;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.element.Element;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementDropdown;
import cn.nukkit.form.element.ElementInput;
import cn.nukkit.form.element.ElementToggle;
import cn.nukkit.form.response.FormResponse;
import cn.nukkit.form.response.FormResponseCustom;
import cn.nukkit.form.response.FormResponseSimple;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowCustom;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.level.Position;
import cn.nukkit.math.BlockFace;
import cn.nukkit.scheduler.Task;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class Gui {
   static final List<String> TYPES = Arrays.asList(
      "Zombie",
      "Skeleton",
      "Creeper",
      "Spider",
      "CaveSpider",
      "Husk",
      "Stray",
      "Witch",
      "Blaze",
      "Enderman",
      "WitherSkeleton",
      "Vindicator",
      "Pillager",
      "Drowned",
      "IronGolem"
   );
   private final EventsPlugin pl;
   private final Map<String, Map<Integer, Consumer<FormResponse>>> handlers = new HashMap<>();

   public Gui(EventsPlugin pl) {
      this.pl = pl;
   }

   private void show(Player p, FormWindow w, Consumer<FormResponse> h) {
      int id = p.showFormWindow(w);
      this.handlers.computeIfAbsent(p.getName(), k -> new HashMap<>()).put(id, h);
   }

   public void handle(PlayerFormRespondedEvent e) {
      Map<Integer, Consumer<FormResponse>> m = this.handlers.get(e.getPlayer().getName());
      if (m != null) {
         Consumer<FormResponse> h = m.remove(e.getFormID());
         if (h != null && !e.wasClosed() && e.getResponse() != null) {
            h.accept(e.getResponse());
         }
      }
   }

   public void clear(Player p) {
      this.handlers.remove(p.getName());
   }

   void menu(Player p, String title, String content, List<String> buttons, Consumer<Integer> onClick) {
      FormWindowSimple f = new FormWindowSimple(title, content);

      for (String b : buttons) {
         f.addButton(new ElementButton(b));
      }

      this.show(p, f, r -> onClick.accept(((FormResponseSimple)r).getClickedButtonId()));
   }

   void custom(Player p, String title, List<Element> els, Consumer<FormResponseCustom> h) {
      this.show(p, new FormWindowCustom(title, els), r -> h.accept((FormResponseCustom)r));
   }

   private static List<Element> els(Element... e) {
      return new ArrayList<>(Arrays.asList(e));
   }

   private static String in(FormResponseCustom r, int i) {
      String s = r.getInputResponse(i);
      return s == null ? "" : s.trim();
   }

   private static double num(String s, double def) {
      try {
         return Double.parseDouble(s.replace(',', '.'));
      } catch (Exception var4) {
         return def;
      }
   }

   private static int inum(String s, int def) {
      try {
         return Integer.parseInt(s);
      } catch (Exception var3) {
         return def;
      }
   }

   private static String n(double d) {
      return d == Math.floor(d) ? String.valueOf((long)d) : String.valueOf(d);
   }

   private void save(EventData d) {
      d.save(this.pl.eventFile(d.name));
   }

   static String tag(EventData d) {
      if (d.eternal) {
         return d.mode == 1 ? " §d[вечный блок]" : (d.mode == 2 ? " §b[зона регенерации]" : " §d[вечный сундук]");
      } else {
         return d.raid ? " §d[постройка]" : "";
      }
   }

   private static boolean isRaid(EventData d) {
      return d.raid && !d.eternal;
   }

   private static boolean hasLoot(EventData d) {
      for (LootSet s : d.sets) {
         if (!s.items.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private static String pointType(EventPoint e) {
      if (e.kind == 1) {
         return "Сундук";
      } else if (e.kind == 2) {
         return e.id == 458 ? "Бочка" : "Шалкер";
      } else {
         return e.kind == 3 ? "Эндер-сундук" : "Блок " + e.id;
      }
   }

   private void open(Player p, EventData d) {
      if (isRaid(d)) {
         this.raidWizard(p, d);
      } else if (d.isRegen()) {
         this.regenWizard(p, d);
      } else {
         this.event(p, d);
      }
   }

   private void back(Player p, EventData d) {
      this.open(p, d);
   }

   public void main(Player p) {
      List<EventData> list = new ArrayList<>(this.pl.events.values());
      List<String> b = new ArrayList<>();
      b.add("§2[+] Создать ивент");
      b.add("§aЗапуск ивентов" + (this.pl.auto.running ? " §2[накат идёт]" : ""));

      for (EventData d : list) {
         b.add("§l" + d.name + tag(d) + (this.pl.isRunning(d) ? " §a[идёт]" : ""));
      }

      b.add("§6Топор выделения");
      b.add("§eУбрать невидимые блоки рядом");
      b.add("§5Ивент «Распад»");
      this.menu(p, "§lИвенты", "Создай ивент или выбери существующий", b, i -> {
         int n = list.size();
         if (i == 0) {
            this.createMenu(p);
         } else if (i == 1) {
            this.launcher(p);
         } else if (i <= n + 1) {
            this.open(p, list.get(i - 2));
         } else if (i == n + 2) {
            this.pl.giveWand(p);
         } else if (i == n + 4) {
            this.pl.decay.menu(p);
         } else {
            p.sendMessage("§6[Event] §f" + this.pl.clean(p, 20));
         }
      });
   }

   private void createMenu(Player p) {
      String info = "§fОбычный ивент §7- мистик-сундук: появляется на время, потом исчезает.\n§fВечный сундук §7- стоит всегда, лут по таймеру, без объявлений.\n§fВечный блок §7- ломается несколько раз, потом возрождается.\n§bЗона регенерации §7- выделяешь зону топором: всё, что игроки сломали или поставили в ней, раз в N минут убирается и восстанавливается (сундуки с лутом внутри тоже работают).\n§6Постройка по миру §7- ты строишь свою структуру и ставишь в ней сундуки, бочки, шалкеры, эндер-сундуки (находятся сами). Она появляется по миру, контейнеры открываются секретным ключом, после открытия всех постройка исчезает.";
      this.menu(
         p,
         "Создать ивент",
         info,
         Arrays.asList("Обычный ивент", "Вечный сундук", "Вечный блок", "§6Постройка по миру (своя структура + ключ)", "§bЗона регенерации", "Назад"),
         i -> {
            switch (i) {
               case 0:
                  this.create(p);
                  break;
               case 1:
                  this.createEternal(p);
                  break;
               case 2:
                  this.createEternalBlock(p);
                  break;
               case 3:
                  this.createRaid(p);
                  break;
               case 4:
                  this.createRegen(p);
                  break;
               default:
                  this.main(p);
            }
         }
      );
   }

   /**
    * Имя ивента: можно с пробелами, по-русски, с любыми знаками. Пустое - придумывается само (base1, base2...).
    * Убираются только цвета и символы, которые ломают команды/файлы. null - такое имя уже занято.
    */
   private String pickName(Player p, String raw, String base) {
      String nm = raw == null ? "" : raw;
      nm = nm.replaceAll("[§&][0-9a-zA-Z]", "").replaceAll("[\\p{Cntrl}/\\\\]", "").replaceAll("\\s+", " ").trim().toLowerCase();
      if (nm.length() > 48) {
         nm = nm.substring(0, 48).trim();
      }

      if (nm.isEmpty()) {
         int i = 1;
         while (this.pl.events.containsKey(base + i)) {
            i++;
         }

         nm = base + i;
         p.sendMessage("§6[Event] §fНазвание пустое - назвал ивент §e" + nm);
         return nm;
      } else if (this.pl.events.containsKey(nm)) {
         p.sendMessage("§6[Event] §f§cТакой ивент уже есть");
         return null;
      } else {
         return nm;
      }
   }

   private void create(Player p) {
      this.custom(p, "Обычный ивент", els(new ElementInput("Название (можно с пробелами, пусто = придумаю сам)", "мистик", "")), r -> {
         String nm = this.pickName(p, in(r, 0), "ивент");
         if (nm != null) {
            EventData d = new EventData(nm);
            this.pl.events.put(nm, d);
            this.save(d);
            this.event(p, d);
         }
      });
   }

   private String addChestFront(Player p, EventData d) {
      int[] faces = new int[]{2, 5, 3, 4};
      BlockFace dir = p.getDirection();
      int meta = faces[dir.getHorizontalIndex()];
      int tx = p.getFloorX() + dir.getXOffset();
      int tz = p.getFloorZ() + dir.getZOffset();
      return this.pl.addPoint(d, p.getLevel().getName(), tx, p.getFloorY(), tz, 54, meta, 1);
   }

   private void createEternal(Player p) {
      this.custom(p, "Вечный сундук", els(new ElementInput("Название (можно с пробелами, пусто = придумаю сам)", "сундук1", "")), r -> {
         String nm = this.pickName(p, in(r, 0), "ивент");
         if (nm != null) {
            EventData d = new EventData(nm);
            d.eternal = true;
            d.mode = 0;
            d.randomSpawn = false;
            d.announce = false;
            d.protectRadius = 0;
            d.delay = 300;
            d.duration = 120;
            d.title = "§l§6" + nm;
            this.pl.events.put(nm, d);
            String err = this.addChestFront(p, d);
            this.save(d);
            p.sendMessage("§6[Event] §f" + (err == null ? "Вечный сундук создан перед тобой. Добавь лут и нажми «Запустить»." : "§c" + err));
            this.event(p, d);
         }
      });
   }

   private void createEternalBlock(Player p) {
      this.custom(p, "Вечный блок", els(new ElementInput("Название (можно с пробелами, пусто = придумаю сам)", "руда1", "")), r -> {
         String nm = this.pickName(p, in(r, 0), "ивент");
         if (nm != null) {
            EventData d = new EventData(nm);
            d.eternal = true;
            d.mode = 1;
            d.hits = 5;
            d.respawn = 60;
            d.replaceId = 7;
            d.randomSpawn = false;
            d.announce = false;
            d.protectRadius = 0;
            d.holoHeight = 1.8;
            d.title = "§l§6" + nm;
            this.pl.events.put(nm, d);
            this.save(d);
            this.pl.picking.put(p.getName(), nm);
            p.sendMessage("§6[Event] §fНажми ПКМ по блоку, который станет вечным (руда, камень, любой). Потом добавь лут и нажми «Запустить».");
         }
      });
   }

   private void createRaid(Player p) {
      this.custom(p, "Постройка по миру", els(new ElementInput("Название (можно с пробелами, пусто = придумаю сам)", "форт", "")), r -> {
         String nm = this.pickName(p, in(r, 0), "ивент");
         if (nm != null) {
            EventData d = new EventData(nm);
            d.raid = true;
            d.randomSpawn = true;
            d.announce = false;
            d.protectRadius = 0;
            d.closeAfter = 900;
            d.raidInterval = 1800;
            d.raidMax = 2;
            d.title = "§l§6" + nm;
            this.pl.events.put(nm, d);
            this.save(d);
            p.sendMessage("§6[Event] §fПостройка создана. Иди по шагам мастера: топор → сохранить → лут → ключи → запуск.");
            this.raidWizard(p, d);
         }
      });
   }

   private void createRegen(Player p) {
      this.custom(
         p,
         "Зона регенерации",
         els(
            new ElementInput("Название (можно с пробелами, пусто = придумаю сам)", "шахта", ""),
            new ElementInput("Восстанавливать каждые (300, 5m, 1h)", "5m", "300")
         ),
         r -> {
            String nm = this.pickName(p, in(r, 0), "зона");
            if (nm != null) {
               EventData d = new EventData(nm);
               d.eternal = true;
               d.mode = 2;
               d.randomSpawn = false;
               d.announce = false;
               d.protectRadius = 0;
               d.delay = 300;
               d.duration = 120;
               int ev = EventsPlugin.parseTime(in(r, 1));
               if (ev > 0) {
                  d.regenEvery = ev;
               }

               d.title = "§l§b" + nm;
               this.pl.events.put(nm, d);
               this.save(d);
               if (this.pl.sels.containsKey(p.getName())) {
                  this.setZone(p, d);
               } else {
                  p.sendMessage("§6[Event] §fЗона создана. Возьми топор, выдели зону (ЛКМ - точка 1, ПКМ - точка 2) и нажми «Задать зону из выделения».");
                  this.regenWizard(p, d);
               }
            }
         }
      );
   }

   /** Зона регенерации: снимок выделения + запуск. Старая зона перед этим откатывается. */
   private void setZone(Player p, EventData d) {
      boolean was = this.pl.isRunning(d);
      if (was) {
         this.pl.stopAll(d);
      }

      String res = this.pl.saveStructure(p, d);
      boolean ok = res.startsWith("§a");
      p.sendMessage("§6[Event] §f" + res.replace("Постройка сохранена", "Зона сохранена"));
      if ((ok || was) && d.hasStructure) {
         String err = this.pl.start(d, d.delay);
         p.sendMessage("§6[Event] §f" + (err == null
            ? "Зона работает: всё, что сломают или поставят, вернётся к снимку каждые §e" + ActiveEvent.fmt((long)d.regenEvery)
            : "§c" + err));
      }

      this.regenWizard(p, d);
   }

   public void regenWizard(Player p, EventData d) {
      boolean run = this.pl.isRunning(d);
      long left = this.pl.regen.secondsLeft(d);
      String size = "не задана";
      if (d.hasStructure) {
         Structure st = Structure.load(this.pl.structFile(d.name));
         size = st == null ? "не читается" : st.sx + "x" + st.sy + "x" + st.sz + " в мире " + d.world + ", от " + d.ox + " " + d.oy + " " + d.oz;
      }

      String info = "§7Зона: §f" + size
         + "\n§7Выделение топором: §f" + this.pl.selStatus(p)
         + "\n§7Состояние: " + (run ? "§aработает" : "§cвыключена")
         + "\n§7Восстановление каждые: §f" + ActiveEvent.fmt((long)d.regenEvery)
         + "  §7предупреждение за: §f" + d.regenWarn + " сек."
         + (left >= 0L ? "\n§7До восстановления: §f" + ActiveEvent.fmt(left) + "  §7изменено блоков: §f" + this.pl.regen.dirtyCount(d) : "")
         + "\n§7Лут: " + (hasLoot(d) ? "§aнаборов " + d.sets.size() + " §7(сундуки в зоне: §f" + d.points.size() + "§7)" : "§7не нужен, если в зоне нет сундуков");
      this.menu(
         p,
         "§lЗона: " + d.name,
         info,
         Arrays.asList(
            "§21. Задать зону из выделения",
            "§61. Выдать топор выделения",
            run ? "§cОстановить зону" : "§aЗапустить зону",
            "Восстановить прямо сейчас",
            "Интервал и предупреждение",
            "Лут сундуков в зоне",
            "Все настройки ивента",
            "§4Удалить зону",
            "Назад"
         ),
         i -> {
            switch (i) {
               case 0:
                  this.setZone(p, d);
                  break;
               case 1:
                  this.pl.giveWand(p);
                  break;
               case 2:
                  if (run) {
                     this.pl.stopAll(d);
                     p.sendMessage("§6[Event] §fЗона остановлена, блоки возвращены к снимку");
                  } else {
                     String err = this.pl.start(d, d.delay);
                     p.sendMessage("§6[Event] §f" + (err == null ? "Зона запущена" : "§c" + err));
                  }

                  this.regenWizard(p, d);
                  break;
               case 3:
                  String er = this.pl.regen.now(d);
                  p.sendMessage("§6[Event] §f" + (er == null ? "Восстановление пошло" : "§c" + er));
                  this.regenWizard(p, d);
                  break;
               case 4:
                  this.regenForm(p, d);
                  break;
               case 5:
                  this.loot(p, d);
                  break;
               case 6:
                  this.event(p, d);
                  break;
               case 7:
                  this.confirmDelete(p, d);
                  break;
               default:
                  this.main(p);
            }
         }
      );
   }

   private void regenForm(Player p, EventData d) {
      this.custom(
         p,
         "Зона: " + d.name,
         els(
            new ElementInput("Восстанавливать каждые (300, 5m, 1h)", "5m", String.valueOf(d.regenEvery)),
            new ElementInput("Предупредить игроков за ... сек. (0 = нет)", "10", String.valueOf(d.regenWarn))
         ),
         r -> {
            int re = EventsPlugin.parseTime(in(r, 0));
            if (re > 0) {
               d.regenEvery = Math.max(10, re);
            }

            d.regenWarn = Math.max(0, inum(in(r, 1), d.regenWarn));
            this.save(d);
            p.sendMessage("§6[Event] §fСохранено. Новый интервал сработает после следующего восстановления.");
            this.regenWizard(p, d);
         }
      );
   }

   public void raidWizard(Player p, EventData d) {
      int chests = 0;
      int barrels = 0;
      int shulkers = 0;
      int enders = 0;

      for (EventPoint e : d.points) {
         if (e.kind == 1) {
            chests++;
         } else if (e.kind == 3) {
            enders++;
         } else if (e.id == 458) {
            barrels++;
         } else if (EventPoint.isShulker(e.id)) {
            shulkers++;
         }
      }

      int total = chests + barrels + shulkers + enders;
      boolean run = this.pl.isRunning(d);
      List<ActiveEvent> inst = this.pl.instances(d);
      StringBuilder where = new StringBuilder();

      for (int i = 0; i < inst.size() && i < 4; i++) {
         ActiveEvent ev = inst.get(i);
         where.append("\n§7- §f")
            .append(ev.level.getName())
            .append(" ")
            .append(ev.cx)
            .append(" ")
            .append(ev.cy)
            .append(" ")
            .append(ev.cz)
            .append(" §7(открыто ")
            .append(ev.openedCount())
            .append(" из ")
            .append(ev.slotCount())
            .append(")");
      }

      String info = "§7Шаг 1. Постройка: "
         + (
            d.hasStructure
               ? "§aсохранена §7(контейнеров: §f"
                  + total
                  + "§7 - сундуков "
                  + chests
                  + ", бочек "
                  + barrels
                  + ", шалкеров "
                  + shulkers
                  + ", эндер-сундуков "
                  + enders
                  + ")"
               : "§cне сохранена"
         )
         + "\n§7Выделение топором: §f"
         + this.pl.selStatus(p)
         + "\n§7Шаг 2. Лут: "
         + (hasLoot(d) ? "§aнаборов " + d.sets.size() : "§cне добавлен")
         + "\n§7Шаг 3. Ключ: §fID "
         + d.keyId
         + (d.keyConsume ? " (расходуется)" : " (не расходуется)")
         + "\n§7Шаг 4. Спавн: §fкаждые "
         + ActiveEvent.fmt((long)d.raidInterval)
         + ", одновременно "
         + d.raidMax
         + ", исчезает через "
         + ActiveEvent.fmt((long)d.closeAfter)
         + " после открытия всех\n§7Уникальная: §f"
         + (d.unique ? (d.uniqueDone ? "да (уже появлялась)" : "да (ещё не появлялась)") : "нет")
         + "\n§7Цикл: "
         + (run ? "§aвключён" : "§cвыключен")
         + "  §7Сейчас на карте: §f"
         + inst.size()
         + where;
      this.menu(
         p,
         "§lПостройка: " + d.name,
         info,
         Arrays.asList(
            "§61. Выдать топор выделения",
            "§61. Сохранить постройку из выделения",
            "§22. Лут (наборы)",
            "§e3. Выдать мне 5 секретных ключей",
            "§e4. Настройки: ключ, спавн, время, уникальная",
            "§bЗаспавнить перед собой (проверка)",
            run ? "§cОстановить" : "§aЗапустить (появляться по миру)",
            "Телепорт к постройке",
            "Все настройки ивента",
            "Назад"
         ),
         i -> {
            switch (i) {
               case 0:
                  this.pl.giveWand(p);
                  break;
               case 1:
                  p.sendMessage("§6[Event] §f" + this.pl.saveStructure(p, d));
                  this.raidWizard(p, d);
                  break;
               case 2:
                  this.loot(p, d);
                  break;
               case 3:
                  for (Item left : p.getInventory().addItem(new Item[]{this.pl.makeKey(d, 5)})) {
                     p.getLevel().dropItem(p, left);
                  }

                  p.sendMessage("§6[Event] §fВыдано 5 ключей (ID ключа: §e" + d.keyId + "§f)");
                  this.raidWizard(p, d);
                  break;
               case 4:
                  this.raidForm(p, d);
                  break;
               case 5:
                  String err = this.pl.startRaidTest(d, p);
                  p.sendMessage("§6[Event] §f" + (err == null ? "Постройка ставится перед тобой. Для проверки она исчезнет сама через 10 минут." : "§c" + err));
                  break;
               case 6:
                  if (run) {
                     this.pl.stopAll(d);
                     p.sendMessage("§6[Event] §fОстановлено, постройки убираются");
                  } else {
                     String err9 = this.pl.start(d, 0);
                     p.sendMessage("§6[Event] §f" + (err9 == null ? "Запущено: постройка появилась по миру" : "§e" + err9));
                  }
                  break;
               case 7:
                  List<ActiveEvent> now = this.pl.instances(d);
                  if (now.isEmpty()) {
                     p.sendMessage("§6[Event] §f§cПостроек сейчас нет");
                  } else {
                     ActiveEvent evx = now.get(0);
                     p.teleport(new Position((double)evx.cx + 0.5, (double)(evx.cy + 1), (double)evx.cz + 0.5, evx.level));
                     p.sendMessage("§6[Event] §fТелепорт к постройке: §e" + evx.cx + " " + evx.cy + " " + evx.cz);
                  }
                  break;
               case 8:
                  this.event(p, d);
                  break;
               default:
                  this.main(p);
            }
         }
      );
   }

   public void event(Player p, EventData d) {
      boolean run = this.pl.isRunning(d);
      boolean blk = d.eternal && d.mode == 1;
      boolean raid = isRaid(d);
      int items = 0;

      for (LootSet s : d.sets) {
         items += s.items.size();
      }

      String mode = d.eternal ? (blk ? "вечный: респавнящийся блок" : (d.isRegen() ? "зона регенерации" : "вечный сундук с лутом")) : (raid ? "постройка по миру (нужен ключ)" : "обычный");
      String timing;
      if (d.isRegen()) {
         long left = this.pl.regen.secondsLeft(d);
         timing = "\n§7Восстановление каждые: §f"
            + ActiveEvent.fmt((long)d.regenEvery)
            + "  §7предупреждение за: §f"
            + d.regenWarn
            + " сек."
            + (left >= 0L ? "\n§7До восстановления: §f" + ActiveEvent.fmt(left) + "  §7изменено блоков: §f" + this.pl.regen.dirtyCount(d) : "");
      } else if (blk) {
         timing = "\n§7Ударов: §f"
            + d.hits
            + "  §7Вернётся через: §f"
            + ActiveEvent.fmt((long)d.respawn)
            + "\n§7Пока нет блока: §f"
            + (d.replaceId == 0 ? "воздух" : "блок id " + d.replaceId);
      } else if (raid) {
         timing = "\n§7Ключ: §f"
            + d.keyId
            + (d.keyConsume ? " (расходуется)" : " (не расходуется)")
            + "\n§7Исчезнет через: §f"
            + ActiveEvent.fmt((long)d.closeAfter)
            + " §7после открытия всех\n§7Появляется каждые: §f"
            + ActiveEvent.fmt((long)d.raidInterval)
            + "  §7одновременно: §f"
            + d.raidMax
            + "\n§7Уникальная: §f"
            + (d.unique ? (d.uniqueDone ? "да (уже появлялась)" : "да (ещё не появлялась)") : "нет")
            + "\n§7Сейчас построек: §f"
            + this.pl.countInstances(d);
      } else {
         timing = "\n§7Длительность: §f" + ActiveEvent.fmt((long)d.duration) + "  §7До открытия: §f" + ActiveEvent.fmt((long)d.delay);
      }

      String info = "§7Режим: §f"
         + mode
         + "\n§7Название: §f"
         + d.title
         + (d.eternal ? "" : "\n§7Место: §f" + (d.place.isEmpty() ? "-" : d.place))
         + timing
         + (d.eternal ? "" : "\n§7Спавн: §f" + (d.randomSpawn ? "случайные координаты (" + d.randMin + "-" + d.randMax + " блоков)" : "фиксированное место"))
         + "\n§7Защита от ломания: §f"
         + (d.protectRadius > 0 ? d.protectRadius + " блоков" : "выкл")
         + (d.eternal && !d.isRegen() ? "" : "\n§7Структура: §f" + (d.hasStructure ? "есть" : "нет"))
         + "\n§7Точек: §f"
         + d.points.size()
         + "  §7Наборов лута: §f"
         + d.sets.size()
         + " §7(предметов: §f"
         + items
         + "§7)  §7Мобов: §f"
         + d.mobs.size()
         + (d.eternal ? "" : "\n§7Автозапуск: §f" + (d.times.isEmpty() ? "нет" : d.times.toString()));
      this.menu(
         p,
         "§l" + d.name,
         info,
         Arrays.asList(
            run ? "§cОстановить" : "§aЗапустить",
            "Основные настройки",
            "Случайные координаты",
            "Постройка по миру (ключ)",
            "Точки (блоки ивента)",
            "Лут",
            "Мобы",
            "Структура",
            "Автозапуск",
            "Голограммы",
            "§4Удалить",
            "Назад"
         ),
         i -> {
            switch (i) {
               case 0:
                  if (run) {
                     this.pl.stopAll(d);
                     p.sendMessage("§6[Event] §fИвент останавливается");
                  } else {
                     String err = this.pl.start(d, d.delay);
                     p.sendMessage("§6[Event] §f" + (err == null ? "Ивент запускается..." : "§c" + err));
                  }
                  break;
               case 1:
                  this.settings(p, d);
                  break;
               case 2:
                  this.randomForm(p, d);
                  break;
               case 3:
                  this.raidForm(p, d);
                  break;
               case 4:
                  this.points(p, d);
                  break;
               case 5:
                  this.loot(p, d);
                  break;
               case 6:
                  this.mobs(p, d);
                  break;
               case 7:
                  this.structure(p, d);
                  break;
               case 8:
                  this.schedule(p, d);
                  break;
               case 9:
                  Holo.menu(this.pl, this, p, d);
                  break;
               case 10:
                  this.confirmDelete(p, d);
                  break;
               default:
                  this.main(p);
            }
         }
      );
   }

   private static String launchLabel(EventsPlugin pl, EventData d) {
      boolean on;
      String kind;
      if (d.eternal) {
         on = pl.isRunning(d);
         kind = d.isRegen() ? "зона" : "вечный";
      } else if (d.raid) {
         on = pl.isRunning(d);
         kind = "постройка";
      } else {
         on = d.auto;
         kind = "ценность " + d.rarity;
      }

      return (on ? "§2[ВКЛ] §r" : "§4[ВЫКЛ] §r") + "§l" + d.name + " §r§7(" + kind + ")";
   }

   /** Запуск ивентов: вкл/выкл каждого ивента и накат (авто-спавн раз в N времени с учётом редкости). */
   public void launcher(Player p) {
      List<EventData> list = new ArrayList<>(this.pl.events.values());
      AutoSpawn au = this.pl.auto;
      String info = "§7Накат: "
         + (au.running ? "§aвключён §7(следующий через §f" + ActiveEvent.fmt(au.secondsLeft()) + "§7)" : "§cвыключен")
         + "\n§7Новый ивент каждые: §f" + ActiveEvent.fmt((long)au.interval)
         + "\n§7Одновременно идёт не больше: §f" + au.maxActive
         + "§7, редких (ценность от §f" + au.rareFrom + "§7) не больше: §f" + au.maxRare
         + "\n§7В накате ивентов, готовых к запуску: §f" + au.readyCount()
         + "\n§7Чем выше ценность мистика, тем реже он выпадает. Нажми на ивент, чтобы включить или выключить: у обычных - участие в накате, у вечных, зон и построек - запуск и остановка.";
      List<String> b = new ArrayList<>();
      for (EventData d : list) {
         b.add(launchLabel(this.pl, d));
      }

      b.add(au.running ? "§c■ Остановить накат" : "§a▶ Накатать ивенты");
      b.add("Настройки наката (как часто, лимиты)");
      b.add("Назад");
      this.menu(p, "§lЗапуск ивентов", info, b, i -> {
         int n = list.size();
         if (i < n) {
            EventData d = list.get(i);
            if (d.eternal || d.raid) {
               if (this.pl.isRunning(d)) {
                  this.pl.stopAll(d);
                  p.sendMessage(EventsPlugin.P + "Остановлено: §e" + d.name);
               } else {
                  String err = this.pl.start(d, d.delay);
                  p.sendMessage(EventsPlugin.P + (err == null ? "Запущено: §e" + d.name : "§c" + d.name + ": " + err));
               }
            } else {
               d.auto = !d.auto;
               this.save(d);
               p.sendMessage(EventsPlugin.P + "§e" + d.name + (d.auto ? " §aвключён в накат" : " §cвыключен из наката"));
            }

            this.launcher(p);
         } else if (i == n) {
            if (au.running) {
               au.stop();
               p.sendMessage(EventsPlugin.P + "Накат остановлен, уже идущие ивенты доиграют");
            } else if (au.readyCount() == 0) {
               p.sendMessage(EventsPlugin.P + "§cНет подходящих ивентов: включи обычный ивент, у него должны быть точка и лут");
            } else {
               au.start(true);
               p.sendMessage(EventsPlugin.P + "Накат запущен: в пуле §e" + au.readyCount() + "§f, дальше новый ивент каждые §e" + ActiveEvent.fmt((long)au.interval));
            }

            this.launcher(p);
         } else if (i == n + 1) {
            this.autoSettings(p);
         } else {
            this.main(p);
         }
      });
   }

   private void autoSettings(Player p) {
      AutoSpawn au = this.pl.auto;
      this.custom(
         p,
         "Настройки наката",
         els(
            new ElementInput("Как часто запускать новый ивент (10m, 1h, 90)", "10m", String.valueOf(au.interval)),
            new ElementInput("Сколько обычных ивентов может идти одновременно", "3", String.valueOf(au.maxActive)),
            new ElementInput("Редкими считать ивенты с ценностью от (1–100)", "70", String.valueOf(au.rareFrom)),
            new ElementInput("Сколько редких может идти одновременно (0 = не запускать редких)", "1", String.valueOf(au.maxRare))
         ),
         r -> {
            int iv = EventsPlugin.parseTime(in(r, 0));
            if (iv > 0) {
               au.interval = Math.max(10, iv);
            }

            au.maxActive = Math.max(1, Math.min(50, inum(in(r, 1), au.maxActive)));
            au.rareFrom = EventData.clampRarity(inum(in(r, 2), au.rareFrom));
            au.maxRare = Math.max(0, Math.min(50, inum(in(r, 3), au.maxRare)));
            au.applied();
            p.sendMessage(EventsPlugin.P + "Сохранено: каждые §e" + ActiveEvent.fmt((long)au.interval) + "§f, одновременно §e" + au.maxActive + "§f, редких §e" + au.maxRare);
            this.launcher(p);
         }
      );
   }

   private void confirmDelete(Player p, EventData d) {
      this.menu(p, "Удалить " + d.name + "?", "Ивент и его структура будут удалены безвозвратно.", Arrays.asList("§4Да, удалить", "Отмена"), i -> {
         if (i == 0) {
            if (this.pl.hasInstances(d)) {
               p.sendMessage("§6[Event] §f§cСначала останови ивент");
               return;
            }

            this.pl.events.remove(d.name);
            this.pl.eventFile(d.name).delete();
            this.pl.structFile(d.name).delete();
            p.sendMessage("§6[Event] §fИвент удалён");
            this.main(p);
         } else {
            this.back(p, d);
         }
      });
   }

   private static List<String> colorList(String first) {
      List<String> l = new ArrayList<>();
      l.add(first);
      l.addAll(Arrays.asList(Hud.COLOR_NAMES));
      return l;
   }

   private static int colorIndex(String code) {
      for (int i = 0; i < Hud.COLOR_CODES.length; i++) {
         if (Hud.COLOR_CODES[i].equals(code)) {
            return i + 1;
         }
      }
      return 0;
   }

   private void settings(Player p, EventData d) {
      this.custom(
         p,
         "Настройки: " + d.name,
         els(
            new ElementInput("Название над ивентом (цвета через &, можно пустое)", "&l&dМистик", d.title.replace('§', '&')),
            new ElementInput("Название места (можно по-русски)", "&eЗаброшенная шахта", d.place.replace('§', '&')),
            new ElementInput("Длительность открытия (300, 5m, 1h)", "", String.valueOf(d.duration)),
            new ElementInput("Время до открытия / между открытиями (60, 1m30s)", "", String.valueOf(d.delay)),
            new ElementInput("Высота голограммы над блоком", "", n(d.holoHeight)),
            new ElementInput("Радиус защиты от ломания (0 = выкл)", "10", String.valueOf(d.protectRadius)),
            new ElementToggle("Завершать, когда всё забрали", d.finishWhenEmpty),
            new ElementToggle("Объявлять в чат", d.announce),
            new ElementToggle("Вечный ивент (стоит всегда, без объявлений)", d.eternal),
            new ElementDropdown("Вид вечного ивента", Arrays.asList("Сундук с лутом", "Респавнящийся блок", "Зона регенерации"), Math.max(0, Math.min(2, d.mode))),
            new ElementInput("Блок: сколько ударов нужно сломать", "5", String.valueOf(d.hits)),
            new ElementInput("Блок: через сколько вернётся (60, 5m)", "", String.valueOf(d.respawn)),
            new ElementInput("Блок: что стоит, пока он восстанавливается (0 = воздух, 7 = бедрок)", "7", String.valueOf(d.replaceId)),
            new ElementInput("Зона: восстанавливать каждые (300, 5m, 1h)", "5m", String.valueOf(d.regenEvery)),
            new ElementInput("Зона: предупредить игроков за ... сек. (0 = нет)", "10", String.valueOf(d.regenWarn)),
            new ElementToggle("Табло этого ивента в углу экрана", d.hud),
            new ElementInput("Ценность мистика (1–100): выше = реже при автозапуске", "20", String.valueOf(d.rarity)),
            new ElementToggle("Входит в накат («Запуск ивентов»)", d.auto),
            new ElementDropdown("Цвет названия на табло", colorList("Авто (плагин выберет сам)"), colorIndex(d.hudColor)),
            new ElementDropdown("Цвет слова в скобках, например (Легендарный)", colorList("По умолчанию (золотой)"), colorIndex(d.hudRarityColor)),
            new ElementInput("Цвета по словам, по порядку через пробел (пример: 5 6 c). Пусто = выбор выше", "5 6 c", d.hudWords)
         ),
         r -> {
            boolean wasRegen = d.isRegen();
            d.title = EventData.cleanTitle(in(r, 0).replace('&', '§'));

            d.place = in(r, 1).replace('&', '§');
            int du = EventsPlugin.parseTime(in(r, 2));
            if (du > 0) {
               d.duration = du;
            }

            int de = EventsPlugin.parseTime(in(r, 3));
            if (de > 0) {
               d.delay = de;
            }

            d.holoHeight = num(in(r, 4), d.holoHeight);
            d.protectRadius = Math.max(0, inum(in(r, 5), d.protectRadius));
            d.finishWhenEmpty = r.getToggleResponse(6);
            d.announce = r.getToggleResponse(7);
            boolean et = r.getToggleResponse(8);
            if (et && !d.eternal) {
               d.randomSpawn = false;
               d.announce = false;
               d.raid = false;
            }

            if (!et && d.eternal) {
               d.running = false;
            }

            d.eternal = et;
            d.mode = r.getDropdownResponse(9).getElementID();
            d.hits = Math.max(1, Math.min(1000, inum(in(r, 10), d.hits)));
            int rs = EventsPlugin.parseTime(in(r, 11));
            if (rs > 0) {
               d.respawn = rs;
            }

            d.replaceId = Math.max(0, inum(in(r, 12), d.replaceId));
            int re = EventsPlugin.parseTime(in(r, 13));
            if (re > 0) {
               d.regenEvery = Math.max(10, re);
            }

            d.regenWarn = Math.max(0, inum(in(r, 14), d.regenWarn));
            d.hud = r.getToggleResponse(15);
            d.rarity = EventData.clampRarity(inum(in(r, 16), d.rarity));
            d.auto = r.getToggleResponse(17);
            int c1 = r.getDropdownResponse(18).getElementID();
            int c2 = r.getDropdownResponse(19).getElementID();
            d.hudColor = c1 <= 0 ? "" : Hud.COLOR_CODES[c1 - 1];
            d.hudRarityColor = c2 <= 0 ? "" : Hud.COLOR_CODES[c2 - 1];
            d.hudWords = Hud.parseWords(in(r, 20));
            this.save(d);
            if (wasRegen && !d.isRegen()) {
               this.pl.regen.stop(d, false);
            } else if (!wasRegen && d.isRegen() && d.running) {
               String er = this.pl.start(d, d.delay);
               if (er != null) {
                  p.sendMessage("§6[Event] §f§c" + er);
               }
            }

            p.sendMessage("§6[Event] §fСохранено");
            this.back(p, d);
         }
      );
   }

   private void raidForm(Player p, EventData d) {
      this.custom(
         p,
         "Постройка по миру: " + d.name,
         els(
            new ElementToggle("Постройка по миру (нужен ключ, исчезает после открытия)", d.raid),
            new ElementInput("ID ключа (одинаковый ID = один и тот же ключ)", "secret", d.keyId),
            new ElementToggle("Ключ расходуется при открытии контейнера", d.keyConsume),
            new ElementInput("Исчезнет через ... после открытия ВСЕХ контейнеров (15m)", "15m", String.valueOf(d.closeAfter)),
            new ElementInput("Макс. время жизни, если не открыли (0 = без лимита)", "0", String.valueOf(d.maxLife)),
            new ElementInput("Как часто появляется новая (30m)", "30m", String.valueOf(d.raidInterval)),
            new ElementInput("Сколько построек одновременно", "2", String.valueOf(d.raidMax)),
            new ElementToggle("Уникальная: появляется только 1 раз", d.unique),
            new ElementToggle("Сбросить уникальность (разрешить появиться снова)", false),
            new ElementToggle("Объявлять в чат при появлении", d.announce),
            new ElementToggle("Выдать мне 5 секретных ключей", false)
         ),
         r -> {
            boolean raid = r.getToggleResponse(0);
            if (raid && !d.raid) {
               d.announce = false;
               d.randomSpawn = true;
               d.eternal = false;
               d.running = false;
            }

            if (!raid && d.raid) {
               d.running = false;
            }

            d.raid = raid;
            String k = in(r, 1);
            if (!k.isEmpty()) {
               d.keyId = k;
            }

            d.keyConsume = r.getToggleResponse(2);
            int ca = EventsPlugin.parseTime(in(r, 3));
            if (ca > 0) {
               d.closeAfter = ca;
            }

            int ml = EventsPlugin.parseTime(in(r, 4));
            if (ml >= 0) {
               d.maxLife = ml;
            }

            int ri = EventsPlugin.parseTime(in(r, 5));
            if (ri > 0) {
               d.raidInterval = ri;
            }

            d.raidMax = Math.max(1, Math.min(20, inum(in(r, 6), d.raidMax)));
            d.unique = r.getToggleResponse(7);
            if (r.getToggleResponse(8)) {
               d.uniqueDone = false;
            }

            d.announce = r.getToggleResponse(9);
            if (r.getToggleResponse(10)) {
               for (Item left : p.getInventory().addItem(new Item[]{this.pl.makeKey(d, 5)})) {
                  p.getLevel().dropItem(p, left);
               }

               p.sendMessage("§6[Event] §fВыдано 5 ключей (ID ключа: §e" + d.keyId + "§f)");
            }

            this.save(d);
            p.sendMessage("§6[Event] §fСохранено");
            this.back(p, d);
         }
      );
   }

   private void randomForm(Player p, EventData d) {
      this.custom(
         p,
         "Случайные координаты: " + d.name,
         els(
            new ElementToggle("Спавнить на случайных координатах", d.randomSpawn),
            new ElementInput("Мир (пусто = мир ивента)", "world", d.randWorld),
            new ElementToggle("Центр зоны = моя позиция", false),
            new ElementToggle("Сбросить центр на спавн мира", false),
            new ElementInput("Мин. расстояние от центра (блоки)", "0", String.valueOf(d.randMin)),
            new ElementInput("Макс. расстояние от центра (блоки). Лучше по уже сгенерированной области", "1000", String.valueOf(d.randMax)),
            new ElementInput("Смещение по высоте (-1, если в структуре есть пол)", "0", String.valueOf(d.yOffset))
         ),
         r -> {
            d.randomSpawn = r.getToggleResponse(0);
            d.randWorld = in(r, 1);
            if (r.getToggleResponse(3)) {
               d.hasRandCenter = false;
            }

            if (r.getToggleResponse(2)) {
               d.hasRandCenter = true;
               d.randCx = p.getFloorX();
               d.randCz = p.getFloorZ();
               if (d.randWorld.isEmpty()) {
                  d.randWorld = p.getLevel().getName();
               }
            }

            d.randMin = Math.max(0, inum(in(r, 4), d.randMin));
            d.randMax = Math.max(d.randMin + 1, inum(in(r, 5), d.randMax));
            d.yOffset = inum(in(r, 6), d.yOffset);
            this.save(d);
            p.sendMessage("§6[Event] §fСохранено. Центр зоны: " + (d.hasRandCenter ? d.randCx + " " + d.randCz : "спавн мира"));
            this.back(p, d);
         }
      );
   }

   public void points(Player p, EventData d) {
      boolean blk = d.eternal && d.mode == 1;
      boolean raid = isRaid(d);
      List<String> b = new ArrayList<>();
      b.add("§2Добавить: нажать на блок");
      b.add("§2Добавить сундук перед собой");

      for (int i = 0; i < d.points.size(); i++) {
         EventPoint e = d.points.get(i);
         b.add("#" + (i + 1) + " " + pointType(e) + " §7" + (d.ox + e.x) + " " + (d.oy + e.y) + " " + (d.oz + e.z));
      }

      b.add("Назад");
      String text;
      if (blk) {
         text = "Режим «респавнящийся блок»: любой блок можно добавить как точку. Его нужно сломать несколько раз, чтобы получить ресурсы из наборов лута, потом он вернётся через время. Над каждым блоком голограмма.";
      } else if (raid) {
         text = "Для постройки контейнеры (сундуки, бочки, шалкеры, эндер-сундуки) находятся автоматически при сохранении структуры. Каждый открывается секретным ключом. Эти точки обычно вручную не добавляют.";
      } else {
         text = "Любой блок может быть ивентом: сундук, бочка, шалкер, эндер-сундук или обычный. Нажатие открывает окно на 54 слота (как двойной сундук), даже если стоит один сундук. Контейнеры в сохранённой структуре добавляются сами. Мобы спавнятся вокруг точки #1.";
      }

      this.menu(p, "Точки: " + d.name, text, b, i -> {
         if (i == 0) {
            this.pl.picking.put(p.getName(), d.name);
            p.sendMessage("§6[Event] §fНажми ПКМ по блоку, который станет ивентом");
         } else if (i == 1) {
            String err = this.addChestFront(p, d);
            p.sendMessage("§6[Event] §f" + (err == null ? "Сундук добавлен перед тобой" : "§c" + err));
            this.points(p, d);
         } else if (i - 2 < d.points.size()) {
            int idx = i - 2;
            this.menu(p, "Точка #" + (idx + 1), "Удалить эту точку?", Arrays.asList("§4Удалить", "Назад"), j -> {
               if (j == 0) {
                  d.points.remove(idx);
                  this.save(d);
               }

               this.points(p, d);
            });
         } else {
            this.back(p, d);
         }
      });
   }

   private void loot(Player p, EventData d) {
      List<String> b = new ArrayList<>();
      b.add("§2Добавить набор");

      for (int i = 0; i < d.sets.size(); i++) {
         LootSet s = d.sets.get(i);
         b.add(i + 1 + ". " + s.name + " §7(" + s.items.size() + " предм., " + (s.one ? "один из" : "по шансам") + ", " + n(s.chance) + "%)");
      }

      b.add("Назад");
      this.menu(
         p,
         "Лут: " + d.name,
         "Лут состоит из наборов. Каждый набор бросается отдельно, поэтому выпадает разное. Набор настраивается в окне на 27 слотов: кладёшь предметы, закрываешь, задаёшь шансы. У постройки каждый контейнер получает свой бросок.",
         b,
         ix -> {
            if (ix == 0) {
               LootSet sx = new LootSet();
               sx.name = "Набор " + (d.sets.size() + 1);
               d.sets.add(sx);
               this.save(d);
               this.openEditor(p, d, sx);
            } else if (ix - 1 < d.sets.size()) {
               this.setMenu(p, d, d.sets.get(ix - 1));
            } else {
               this.back(p, d);
            }
         }
      );
   }

   private void setMenu(Player p, EventData d, LootSet s) {
      String info = "§7Предметов: §f"
         + s.items.size()
         + "\n§7Режим: §f"
         + (s.one ? "выпадает ОДИН предмет (шанс = вес)" : "каждый предмет по своему шансу")
         + "\n§7Бросков: §f"
         + s.rolls
         + "  §7Шанс набора: §f"
         + n(s.chance)
         + "%";
      this.menu(
         p, s.name, info, Arrays.asList("§2Изменить предметы (окно 27 слотов)", "Шансы предметов", "Настройки набора", "§4Удалить набор", "Назад"), i -> {
            switch (i) {
               case 0:
                  this.openEditor(p, d, s);
                  break;
               case 1:
                  this.chanceForm(p, d, s);
                  break;
               case 2:
                  this.setSettings(p, d, s);
                  break;
               case 3:
                  d.sets.remove(s);
                  this.save(d);
                  p.sendMessage("§6[Event] §fНабор удалён");
                  this.loot(p, d);
                  break;
               default:
                  this.loot(p, d);
            }
         }
      );
   }

   private void openEditor(final Player p, final EventData d, final LootSet s) {
      final Map<String, Double> old = new HashMap<>();

      for (LootEntry e : s.items) {
         old.putIfAbsent(e.data, e.chance);
      }

      final List<Item> pre = new ArrayList<>();

      for (int i = 0; i < s.items.size() && i < 27; i++) {
         pre.add(s.items.get(i).toItem());
      }

      p.sendMessage("§6[Event] §fОткрываю окно набора...");
      this.pl.getServer().getScheduler().scheduleDelayedTask(this.pl, new Task() {
         public void onRun(int tick) {
            if (p.isOnline()) {
               LootEditor.open(Gui.this.pl, p, "§6" + s.name + " §7- клади предметы", pre, (pp, items) -> {
                  List<LootEntry> list = new ArrayList<>();

                  for (Item it : items) {
                     LootEntry ne = LootEntry.of(it, 0.0);
                     ne.chance = old.getOrDefault(ne.data, s.one ? 10.0 : 100.0);
                     list.add(ne);
                  }

                  s.items = list;
                  Gui.this.save(d);
                  if (pp.isOnline()) {
                     pp.sendMessage("§6[Event] §fВ наборе предметов: §e" + list.size());
                     if (list.isEmpty()) {
                        Gui.this.setMenu(pp, d, s);
                     } else {
                        Gui.this.chanceForm(pp, d, s);
                     }
                  }
               });
            }
         }
      }, 8);
   }

   private void chanceForm(Player p, EventData d, LootSet s) {
      if (s.items.isEmpty()) {
         p.sendMessage("§6[Event] §f§cВ наборе нет предметов");
         this.setMenu(p, d, s);
      } else {
         List<Element> e = new ArrayList<>();

         for (LootEntry le : s.items) {
            Item it = le.toItem();
            e.add(new ElementInput(it.getName() + " x" + it.getCount() + (s.one ? " - вес" : " - шанс в %"), s.one ? "10" : "100", n(le.chance)));
         }

         e.add(new ElementToggle("Вернуть предметы мне в инвентарь", false));
         this.custom(p, "Шансы: " + s.name, e, r -> {
            double max = s.one ? 100000.0 : 100.0;

            for (int i = 0; i < s.items.size(); i++) {
               LootEntry lexx = s.items.get(i);
               lexx.chance = Math.max(0.0, Math.min(max, num(in(r, i), lexx.chance)));
            }

            if (r.getToggleResponse(s.items.size())) {
               for (LootEntry lex : s.items) {
                  for (Item left : p.getInventory().addItem(new Item[]{lex.toItem()})) {
                     p.getLevel().dropItem(p, left);
                  }
               }
            }

            this.save(d);
            p.sendMessage("§6[Event] §fШансы сохранены");
            this.setMenu(p, d, s);
         });
      }
   }

   private void setSettings(Player p, EventData d, LootSet s) {
      this.custom(
         p,
         "Набор: " + s.name,
         els(
            new ElementInput("Название набора", "Редкое", s.name.replace('§', '&')),
            new ElementToggle("Выпадает ОДИН предмет (шанс = вес). Выкл: каждый по своему шансу", s.one),
            new ElementInput("Сколько раз бросать набор", "1", String.valueOf(s.rolls)),
            new ElementInput("Шанс, что набор сработает вообще (%)", "100", n(s.chance))
         ),
         r -> {
            String nm = in(r, 0);
            if (!nm.isEmpty()) {
               s.name = nm.replace('&', '§');
            }

            s.one = r.getToggleResponse(1);
            s.rolls = Math.max(1, Math.min(20, inum(in(r, 2), s.rolls)));
            s.chance = Math.max(0.0, Math.min(100.0, num(in(r, 3), s.chance)));
            this.save(d);
            p.sendMessage("§6[Event] §fСохранено");
            this.setMenu(p, d, s);
         }
      );
   }

   private void mobs(Player p, EventData d) {
      List<String> b = new ArrayList<>();
      b.add("§2Добавить моба");

      for (MobDef m : d.mobs) {
         b.add(m.name + " §7(" + m.type + " x" + m.count + ", " + n(m.hp) + " HP)");
      }

      b.add("Назад");
      this.menu(
         p,
         "Мобы: " + d.name,
         "Мобы спавнятся вокруг первой точки ивента и исчезают, когда ивент заканчивается. В режиме «респавнящийся блок» мобы не используются.",
         b,
         i -> {
            if (i == 0) {
               this.mobForm(p, d, new MobDef(), true);
            } else if (i - 1 < d.mobs.size()) {
               this.mobForm(p, d, d.mobs.get(i - 1), false);
            } else {
               this.back(p, d);
            }
         }
      );
   }

   private void mobForm(Player p, EventData d, MobDef m, boolean isNew) {
      int idx = TYPES.indexOf(m.type);
      List<Element> e = els(
         new ElementDropdown("Тип моба", TYPES, Math.max(idx, 0)),
         new ElementInput("Свой тип (если нет в списке, иначе пусто)", "Zombie", idx < 0 ? m.type : ""),
         new ElementInput("Имя над мобом (цвета через &)", "&cСтраж", m.name.replace('§', '&')),
         new ElementInput("HP", "", n(m.hp)),
         new ElementInput("Количество", "", String.valueOf(m.count)),
         new ElementInput("Радиус спавна от главной точки", "", n(m.radius)),
         new ElementInput("Размер (1 = обычный)", "", n(m.scale)),
         new ElementToggle("Падает дроп", m.drops),
         new ElementToggle("Спавнить при открытии (иначе сразу)", m.onOpen)
      );
      if (!isNew) {
         e.add(new ElementToggle("§cУдалить этого моба", false));
      }

      this.custom(p, isNew ? "Новый моб" : "Моб: " + m.type, e, r -> {
         if (!isNew && r.getToggleResponse(9)) {
            d.mobs.remove(m);
         } else {
            String custom = in(r, 1);
            m.type = custom.isEmpty() ? TYPES.get(r.getDropdownResponse(0).getElementID()) : custom;
            String nm = in(r, 2);
            if (!nm.isEmpty()) {
               m.name = nm.replace('&', '§');
            }

            m.hp = Math.max(1.0, num(in(r, 3), m.hp));
            m.count = Math.max(1, Math.min(50, inum(in(r, 4), m.count)));
            m.radius = Math.max(0.0, num(in(r, 5), m.radius));
            m.scale = Math.max(0.1, num(in(r, 6), m.scale));
            m.drops = r.getToggleResponse(7);
            m.onOpen = r.getToggleResponse(8);
            if (isNew) {
               d.mobs.add(m);
            }
         }

         this.save(d);
         this.mobs(p, d);
      });
   }

   private void structure(Player p, EventData d) {
      String info = "Выдели территорию топором (ЛКМ — точка 1, ПКМ — точка 2). Для неровной пещеры выдели одну зону и нажми «Выделить пещеру по контуру». Воздух внутри сохраняется. У вечных сундука и блока структура не используется, у «Зоны регенерации» это и есть восстанавливаемая область.\n§7Выделение: §f"
         + this.pl.selStatus(p)
         + "\n§7Сейчас: §f"
         + (d.hasStructure ? "есть (контейнеров: " + d.points.size() + ")" : "нет")
         + "\n§7Место ивента (если случайный спавн выключен): §f"
         + (d.hasOrigin ? d.ox + " " + d.oy + " " + d.oz : "не задано");
      this.menu(
         p,
         "Структура: " + d.name,
         info,
         Arrays.asList("§2Сохранить из выделения", "Выдать топор", "Перенести ивент на мою позицию", "§cУбрать структуру", "Выделить пещеру по контуру", "Очистить выделение", "Добавить прямоугольную часть", "Назад"),
         i -> {
            switch (i) {
               case 0:
                  p.sendMessage("§6[Event] §f" + this.pl.saveStructure(p, d));
                  this.structure(p, d);
                  break;
               case 1:
                  this.pl.giveWand(p);
                  break;
               case 2:
                  if (this.pl.isRunning(d)) {
                     p.sendMessage("§cСначала останови ивент.");
                     this.structure(p, d);
                     break;
                  }
                  d.world = p.getLevel().getName();
                  d.hasOrigin = true;
                  d.ox = p.getFloorX();
                  d.oy = p.getFloorY();
                  d.oz = p.getFloorZ();
                  this.save(d);
                  p.sendMessage("§6[Event] §fИвент будет появляться от §e" + d.ox + " " + d.oy + " " + d.oz + " §f(мин. угол структуры)");
                  this.structure(p, d);
                  break;
               case 3:
                  this.pl.regen.stop(d, false);
                  this.pl.structFile(d.name).delete();
                  d.hasStructure = false;
                  this.save(d);
                  p.sendMessage("§6[Event] §fСтруктура убрана, точки остались");
                  this.structure(p, d);
                  break;
               case 4:
                  p.sendMessage(EventsPlugin.P + this.pl.addSelectionPart(p, true));
                  this.structure(p, d);
                  break;
               case 5:
                  this.pl.clearSelection(p);
                  this.structure(p, d);
                  break;
               case 6:
                  p.sendMessage(EventsPlugin.P + this.pl.addSelectionPart(p, false));
                  this.structure(p, d);
                  break;
               default:
                  this.back(p, d);
            }
         }
      );
   }

   private void schedule(Player p, EventData d) {
      this.custom(
         p,
         "Автозапуск: " + d.name,
         els(new ElementInput("Время запуска (HH:mm, через запятую). Из мистиков на одно время выбирается один по ценности. Пусто = выкл.", "18:00, 21:30", String.join(", ", d.times))),
         r -> {
            List<String> t = new ArrayList<>();

            for (String s : in(r, 0).split(",")) {
               s = s.trim();
               if (s.matches("\\d{1,2}:\\d{2}")) {
                  t.add(s.length() == 4 ? "0" + s : s);
               }
            }

            d.times = t;
            this.save(d);
            p.sendMessage("§6[Event] §fАвтозапуск: " + (t.isEmpty() ? "выкл" : t.toString()));
            this.back(p, d);
         }
      );
   }
}
