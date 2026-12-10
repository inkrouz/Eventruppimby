package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerRespawnEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.form.element.Element;
import cn.nukkit.form.element.ElementInput;
import cn.nukkit.form.element.ElementToggle;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.Sound;
import cn.nukkit.math.Vector3;
import cn.nukkit.scheduler.Task;
import cn.nukkit.utils.Config;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Ивент «Распад»: портал, арена (верх без PvP, низ с PvP и боссом), таймер, отсчёт, награды. */
public final class Decay implements Listener {
   // ====================================================================
   //  Настройки по умолчанию + комментарии (так пишется decay.yml)
   // ====================================================================
   private static final Map<String, Object> DEF = new LinkedHashMap<>();
   private static final Map<String, String> COM = new HashMap<>();
   private static final Map<String, String> HEAD = new HashMap<>();
   private static final Map<String, Integer> ORDER = new HashMap<>();

   private static void d(String k, Object v, String comment) {
      DEF.put(k, v);
      if (comment != null) COM.put(k, comment);
   }

   private static void msg(String k, String text, String comment) { d("messages." + k, text, comment); }

   static {
      HEAD.put("timer-enabled", "ТАЙМЕР И ВРЕМЯ");
      d("timer-enabled", true, "Работает ли таймер вообще.\ntrue  - ивент запускается сам каждые interval-min минут;\nfalse - автозапуска нет, ивент стартует только командой /event decay start");
      d("interval-min", 60, "Интервал между автозапусками, минут (0 = автозапуск выключен). Отсчёт идёт от конца прошлого ивента или от старта сервера");
      d("duration-sec", 900, "Длительность ивента, сек");
      d("countdown-before-sec", 60, "Отсчёт до старта, сек: за столько секунд до автозапуска всем игрокам показывается\nобратный отсчёт (боссбар/экшнбар, цифры 5-4-3-2-1 на экране). 0 = без отсчёта");
      d("countdown-on-manual-start", false, "Делать ли такой же отсчёт при ручном запуске командой /event decay start\n(команда /event decay start now всегда стартует сразу)");
      d("announce-times", Arrays.asList(300, 60, 30, 10, 5), "Когда объявлять в чат, сколько осталось, сек.\nДо старта пишется сообщение announce-start, во время ивента - announce-end.\nПустой список [] = не объявлять");
      d("show-bossbar", true, "Показывать оставшееся время полосой босса (боссбар)");
      d("show-actionbar", true, "Показывать оставшееся время над хотбаром (экшнбар)");
      d("bar-audience", "arena", "Кому показывать время во время ивента: arena - только игрокам на арене, all - всем игрокам сервера.\nОтсчёт до старта всегда видят все");
      d("time-format", "mm:ss", "Формат времени. H/HH - часы, m/mm - минуты, s/ss - секунды (двойная буква = с нулём впереди).\nТекст в одинарных кавычках пишется как есть. Примеры: mm:ss | H:mm:ss | m 'мин' s 'сек'\nЕсли часов в формате нет, минуты считаются полностью (75:00)");
      d("after-boss-kill-sec", -1, "Сколько секунд оставить до конца ивента после убийства босса (чтобы забрать лут).\n-1 = не сокращать, ивент идёт до конца времени");
      d("timeout-reward-percent", 50, "Если время вышло, а босс жив: какую часть фонда damage-pool выплатить за нанесённый урон, % (0 = ничего)");
      d("reward-on-admin-stop", false, "Выплачивать ли такую награду, если ивент остановлен командой /event decay stop");

      HEAD.put("world", "ПОРТАЛЫ");
      d("world", "", "Мир, куда портал-рамка (/event decay frame) телепортирует игроков ВО ВРЕМЯ ивента.\nПросто впиши название мира. Пусто = точка /event decay set top.\nЕсли в этом мире есть точка top - игроки попадут на неё, иначе на спавн мира");
      d("world2", "", "Мир, куда ведёт вторая рамка (/event decay frame2) ПОСЛЕ ивента (пока ивента нет).\nПусто = точка /event decay set exit. Во время ивента вторая рамка закрыта");

      HEAD.put("split-y", "АРЕНА");
      d("split-y", 64, "Высота границы: выше - PvP выключено, ниже - PvP и босс");
      d("protect-arena", true, "Запретить ломать и ставить блоки на арене (кроме админов events.admin)");

      HEAD.put("mob-type", "МОБЫ");
      d("mob-type", "Blaze", "Какой моб спавнится наверху (Blaze, Zombie...)");
      d("mob-count", 10, "Сколько мобов держать на арене");
      d("mob-hp", 20, "Здоровье моба");
      d("mob-respawn-sec", 20, "Как часто доспавнивать мобов, сек");
      d("mob-coins", 50, "Монеты за убийство моба");
      d("mob-item-chance", 40, "Шанс выпадения предметов из mob-loot, %");

      HEAD.put("boss-type", "БОСС");
      d("boss-type", "custom", "custom - свой босс ruppim:nether_boss с анимациями, либо имя обычного моба (например WitherSkeleton)");
      d("boss-hp", 600, "Здоровье босса");
      d("boss-damage", 8, "Базовый урон своего босса (умения умножают его на свой множитель)");

      HEAD.put("kill-reward", "НАГРАДЫ");
      d("kill-reward", 2000, "Награда тому, кто добил босса");
      d("damage-pool", 5000, "Фонд наград за урон по боссу: делится между игроками пропорционально урону");
      d("don-currency", false, "true - награды в донат-валюте, false - в обычных монетах");

      for (Map.Entry<String, Object> e : NetherBoss.DEFAULTS.entrySet()) DEF.put(e.getKey(), e.getValue());
      COM.putAll(NetherBoss.COMMENTS);
      HEAD.put("skills", "УМЕНИЯ БОССА (анимации ресурспака RuppimBoss)");

      HEAD.put("messages", "СООБЩЕНИЯ\nЦветовые коды: § или & (например &c = красный). Плейсхолдеры в фигурных скобках {…} подставляются автоматически.\n\\n в тексте = перенос строки");
      COM.put("messages", "Все тексты ивента. Если ключ удалить, будет использовано значение по умолчанию.");
      msg("prefix", "§5[Распад] ", "Префикс ответов на команды");
      msg("usage", "§e/event decay start [now] §7- запустить\\n§e/event decay stop §7- остановить\\n§e/event decay time <сек|+сек|-сек|5m> §7- изменить оставшееся время\\n§e/event decay reload §7- перечитать decay.yml\\n§e/event decay status §7- состояние\\n§7Настройка: frame, unframe, frame2, unframe2, world <мир>, world2 <мир>, set top|boss|exit|split|mob, clearmobs, loot mob|boss", "Подсказка по командам");
      msg("only-player", "§cЭта команда доступна только в игре", null);
      msg("err-running", "§cУже идёт", null);
      msg("err-no-frame", "§cНет рамки портала", null);
      msg("err-no-points", "§cЗадай точки top, boss и exit", null);
      msg("err-exit-same-world", "§cТочка exit должна быть в другом мире", null);
      msg("started", "§aЗапущен", null);
      msg("stopped", "§eОстановлен", null);
      msg("nothing-to-stop", "§7Ивент сейчас не идёт", null);
      msg("countdown-started", "§aОтсчёт запущен, ивент начнётся через §e{time}", null);
      msg("countdown-cancelled", "§eОтсчёт отменён", null);
      msg("reloaded", "§aНастройки decay.yml перезагружены", null);
      msg("reload-failed", "§cНе удалось перечитать decay.yml: {error}", null);
      msg("time-usage", "§c/event decay time <сек> §7(можно +30, -30, 5m, 1h30m)", null);
      msg("time-bad", "§cВремя должно быть положительным числом секунд", null);
      msg("time-nothing", "§cТаймер выключен и ивент не идёт - менять нечего", null);
      msg("time-set-running", "§aДо конца ивента: §e{time}", null);
      msg("time-set-countdown", "§aДо старта: §e{time}", null);
      msg("time-set-wait", "§aДо автозапуска: §e{time}", null);
      msg("status-idle", "§7Ивент не идёт. Автозапуск через §e{time}", null);
      msg("status-idle-manual", "§7Ивент не идёт. Автозапуска нет (таймер выключен или interval-min = 0)", null);
      msg("status-countdown", "§7Отсчёт: старт через §e{time}", null);
      msg("status-running", "§7Идёт, осталось §e{time}§7. Босс: {boss}", null);
      msg("boss-state-alive", "§aжив §7({hp}/{max})", null);
      msg("boss-state-dead", "§cпобеждён", null);
      msg("boss-state-none", "§7ещё не появился", null);

      msg("announce-start", "§5[Распад] §7начнётся через §e{time}", "Объявление до старта (время из announce-times)");
      msg("announce-end", "§5[Распад] §7до конца ивента §e{time}", "Объявление во время ивента");
      msg("countdown-title", "§5§lРАСПАД", "Заголовок на экране при отсчёте (последние 5 секунд)");
      msg("countdown-sub", "§7Старт через §e{sec}", null);
      msg("bossbar-countdown", "§5Распад §7начнётся через §e{time}", "Боссбар до старта");
      msg("actionbar-countdown", "§5Распад §7старт через §e{time}", "Экшнбар до старта");
      msg("bossbar-running", "§5Распад §7| осталось §e{time}", "Боссбар во время ивента");
      msg("actionbar-running", "§5Распад §7| осталось §e{time}", "Экшнбар во время ивента");
      msg("portal-open-title", "§5§lРАСПАД", "Объявление о старте (заголовок + чат)");
      msg("portal-open-sub", "§7Портал открыт: §f{x} {y} {z}", null);
      msg("ended-title", "§5§lРАСПАД", "Объявление о конце ивента");
      msg("ended-timeout", "§cВремя вышло, ивент окончен", null);
      msg("ended-admin", "§cИвент остановлен администратором", null);
      msg("ended-boss", "§cИвент окончен", null);
      msg("returned", "§7Ивент окончен, вы возвращены на спавн", "Личное сообщение игрокам, которых вернули с арены");
      msg("sent-top-title", "§5Распад", "Когда игрок входит в портал");
      msg("sent-top-sub", "§7Сверху мир, снизу PvP и босс", null);
      msg("boss-name", "§4§lСтраж Распада\n§c❤ {hp}§7/§c{max}", "Имя босса над головой");
      msg("boss-name-rage", "§4§lСтраж Распада §c§l[ЯРОСТЬ]\n§c❤ {hp}§7/§c{max}", "Имя босса в ярости");
      msg("rage-title", "§4§lЯРОСТЬ!", "Когда босс впадает в ярость (показывается игрокам на арене)");
      msg("rage-sub", "§cСтраж Распада в бешенстве", null);
      msg("boss-killed", "§4§lСтраж Распада повержен!", "Босс убит: заголовок");
      msg("boss-killed-line", "\n§e{place}. §f{player} §7урон {dmg} §6+{reward}", "Строка рейтинга по урону (первые три места)");
      msg("boss-killed-killer", "\n§7Добил: §f{player} §6+{reward}", null);
      msg("timeout-rewards", "§5[Распад] §7Время вышло, босс жив. Награда за урон:", "Время вышло, босс остался жив");
      msg("timeout-rewards-line", "§e{place}. §f{player} §7урон {dmg} §6+{reward}", null);
      msg("reward-personal", "§6Награда за урон по боссу: §e+{reward}", "Личное сообщение игроку о награде за урон");
      msg("mob-coins", "§6+{n} монет", "Подсказка над хотбаром при убийстве моба");
      msg("pvp-off", "§aНаверху PvP выключено", null);

      msg("set-saved", "§aСохранено: {what}", null);
      msg("set-usage", "§c/event decay set top|boss|exit|split|mob|mobzone|bosszone", null);
      msg("mobs-cleared", "§aТочки мобов очищены", null);
      msg("loot-saved", "§aСохранено предметов: {n}", null);
      msg("settings-saved", "§aНастройки сохранены", null);
      msg("settings-bad-number", "§cНе число: {label}", null);
      msg("no-event", "§cИвента Распад сейчас нет", "Показывается игроку, который стоит в портале, пока ивента нет");
      msg("exit-closed", "§cВыход откроется после ивента", "Показывается у второй рамки, пока идёт ивент");
      msg("sent-exit-title", "§a§lВЫХОД", null);
      msg("sent-exit-sub", "§7Ты покинул арену Распада", null);
      msg("frame2-built", "§aВторая рамка построена. Она работает, когда ивента нет", null);
      msg("frame2-none", "§cВторой рамки нет", null);
      msg("frame2-removed", "§aВторая рамка убрана", null);
      msg("world-usage", "§c/event decay world <мир> | world2 <мир> | - (очистить: /event decay world -)", null);
      msg("world-missing", "§cМир §f{world}§c не найден", null);
      msg("world-set", "§aСохранено: §f{what} §7= §f{world}", null);
      msg("world-cleared", "§aСброшено: §f{what}", null);
      msg("frame-select", "§cСначала выдели область портала: /event pos1 и /event pos2", null);
      msg("frame-need-block", "§cВозьми в руку блок для рамки", null);
      msg("frame-flat", "§cОбласть должна быть плоской стеной (толщина 1 блок)", null);
      msg("frame-size", "§cРазмер: минимум 3x4, максимум 900 блоков", null);
      msg("frame-exists", "§cСначала убери старую рамку: /event decay unframe", null);
      msg("frame-built", "§aРамка портала построена из обсидиана. Во время ивента она телепортирует игроков, без ивента пишет, что ивента нет", null);
      msg("frame-none", "§cРамки нет", null);
      msg("frame-world", "§cМир рамки не загружен", null);
      msg("frame-removed", "§aРамка убрана", null);
      msg("unframe-running", "§cСначала останови ивент", null);

      HEAD.put("gui", "МЕНЮ (формы в игре)");
      COM.put("gui", "Надписи в меню /event decay и в окне настроек");
      d("gui.menu-title", "§5Распад", null);
      d("gui.menu-content", "Рамка строится по выделению: /event pos1, /event pos2", null);
      d("gui.menu.start", "§aЗапустить", null);
      d("gui.menu.stop", "§cОстановить", null);
      d("gui.menu.frame", "Построить рамку портала", null);
      d("gui.menu.frame2", "Построить вторую рамку (после ивента)", null);
      d("gui.menu.unframe2", "Убрать вторую рамку", null);
      d("gui.menu.unframe", "Убрать рамку", null);
      d("gui.menu.set-top", "Точка входа (верх) здесь", null);
      d("gui.menu.set-boss", "Точка босса здесь", null);
      d("gui.menu.set-exit", "Точка выхода здесь", null);
      d("gui.menu.set-split", "Граница PvP = моя высота", null);
      d("gui.menu.add-mob", "Добавить точку мобов", null);
      d("gui.menu.clear-mobs", "Очистить точки мобов", null);
      d("gui.menu.loot-mob", "Лут мобов", null);
      d("gui.menu.loot-boss", "Лут босса", null);
      d("gui.menu.settings", "Настройки", null);
      d("gui.loot-title", "§5Лут: клади предметы", null);
      d("gui.settings-title", "Настройки Распада", null);
      COM.put("gui.settings", "Подписи полей окна настроек");
      d("gui.settings.world", "Мир портала во время ивента", null);
      d("gui.settings.world2", "Мир второй рамки после ивента", null);
      d("gui.settings.timer-enabled", "Таймер включён (автозапуск)", null);
      d("gui.settings.interval-min", "Автозапуск каждые N минут (0 = выкл)", null);
      d("gui.settings.duration-sec", "Длительность, сек", null);
      d("gui.settings.countdown-before-sec", "Отсчёт до старта, сек", null);
      d("gui.settings.show-bossbar", "Показывать время боссбаром", null);
      d("gui.settings.show-actionbar", "Показывать время над хотбаром", null);
      d("gui.settings.time-format", "Формат времени (mm:ss)", null);
      d("gui.settings.mob-type", "Моб сверху (Blaze, Zombie...)", null);
      d("gui.settings.mob-count", "Сколько мобов", null);
      d("gui.settings.mob-hp", "HP моба", null);
      d("gui.settings.mob-respawn-sec", "Доспавн мобов, сек", null);
      d("gui.settings.mob-coins", "Монеты за моба", null);
      d("gui.settings.mob-item-chance", "Шанс предмета с моба, %", null);
      d("gui.settings.boss-type", "Босс: custom или имя моба", null);
      d("gui.settings.boss-hp", "HP босса", null);
      d("gui.settings.boss-damage", "Урон своего босса", null);
      d("gui.settings.kill-reward", "Награда за добивание", null);
      d("gui.settings.damage-pool", "Фонд за урон (делится по урону)", null);

      int n = 0;
      for (String k : DEF.keySet()) {
         String[] p = k.split("\\.");
         StringBuilder sb = new StringBuilder();
         for (String s : p) {
            sb.append(sb.length() > 0 ? "." : "").append(s);
            ORDER.putIfAbsent(sb.toString(), n++);
         }
      }
   }

   // ====================================================================
   //  Состояние
   // ====================================================================
   private enum State { IDLE, COUNTDOWN, RUNNING }

   private enum Reason { TIMEOUT, ADMIN, SHUTDOWN }

   private final EventsPlugin pl;
   private final Config c;
   private final File file;
   private final boolean customOk;
   private State state = State.IDLE;
   /** true только пока ивент идёт (не отсчёт) */
   boolean running = false;
   private long endAt, nextAt, nextMobs;
   private int totalSec, countdownTotal;
   private int lastInterval;
   private long lastShown = -1;
   private Entity boss;
   private boolean bossDead, rageShown;
   private float bossHp;
   private final Set<Long> mobs = new HashSet<>();
   private final List<Entity> mobList = new ArrayList<>();
   private final Map<UUID, Double> dmg = new HashMap<>();
   private final Map<UUID, String> names = new HashMap<>();
   private final Set<Integer> announced = new HashSet<>();
   private final Map<UUID, Long> bars = new HashMap<>();
   private int ticks;

   Decay(EventsPlugin pl) {
      this.pl = pl;
      this.file = new File(pl.getDataFolder(), "decay.yml");
      this.c = new Config(file, Config.YAML);
      fillDefaults();
      save();
      NetherBoss.load(c);
      customOk = NetherBoss.register(pl);
      lastInterval = ci("interval-min");
      schedule();
      filmAll(true); // рамки всегда выглядят как портал
   }

   // ---------- конфиг ----------
   private void fillDefaults() {
      for (Map.Entry<String, Object> e : DEF.entrySet()) {
         if (!c.exists(e.getKey())) {
            Object v = e.getValue();
            c.set(e.getKey(), v instanceof Collection<?> col ? new ArrayList<Object>(col) : v);
         }
      }
   }

   private int ci(String k) {
      Object def = DEF.get(k);
      return c.getInt(k, def instanceof Number n ? n.intValue() : 0);
   }

   private boolean cb(String k) {
      Object def = DEF.get(k);
      return c.getBoolean(k, def instanceof Boolean b && b);
   }

   private String cs(String k) {
      Object def = DEF.get(k);
      return c.getString(k, def == null ? "" : def.toString());
   }

   private static String color(String s) {
      return s.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1").replace("\\n", "\n");
   }

   private static String strip(String s) { return s.replaceAll("§.", ""); }

   /** сообщение из конфига с подстановкой пар «ключ, значение» */
   private String m(String key, Object... kv) {
      String t = cs("messages." + key);
      for (int i = 0; i + 1 < kv.length; i += 2) t = t.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
      return color(t);
   }

   private String fmt(long sec) {
      sec = Math.max(0, sec);
      String f = cs("time-format");
      if (f.isEmpty()) f = "mm:ss";
      boolean hasH = false, q = false;
      for (char ch : f.toCharArray()) {
         if (ch == '\'') q = !q;
         else if (!q && ch == 'H') hasH = true;
      }
      long h = sec / 3600, mi = hasH ? sec % 3600 / 60 : sec / 60, s = sec % 60;
      StringBuilder sb = new StringBuilder();
      q = false;
      int i = 0;
      while (i < f.length()) {
         char ch = f.charAt(i);
         if (ch == '\'') { q = !q; i++; continue; }
         if (q || "Hms".indexOf(ch) < 0) { sb.append(ch); i++; continue; }
         int j = i;
         while (j < f.length() && f.charAt(j) == ch) j++;
         long v = ch == 'H' ? h : ch == 'm' ? mi : s;
         sb.append(j - i >= 2 ? String.format("%02d", v) : String.valueOf(v));
         i = j;
      }
      return sb.toString();
   }

   // ---------- запись decay.yml с комментариями ----------
   private static String q(String s) {
      StringBuilder sb = new StringBuilder("\"");
      for (char ch : s.toCharArray()) {
         switch (ch) {
            case '\\' -> sb.append("\\\\");
            case '"' -> sb.append("\\\"");
            case '\n' -> sb.append("\\n");
            case '\r' -> sb.append("\\r");
            case '\t' -> sb.append("\\t");
            default -> { if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch)); else sb.append(ch); }
         }
      }
      return sb.append('"').toString();
   }

   private static String key(String k) { return k.matches("[A-Za-z0-9_\\-]+") ? k : q(k); }

   private static String scalar(Object v) {
      if (v == null) return "\"\"";
      if (v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) return v.toString();
      if (v instanceof Double || v instanceof Float) {
         double dd = ((Number) v).doubleValue();
         if (Double.isNaN(dd) || Double.isInfinite(dd)) return "0.0";
         String p = new BigDecimal(v.toString()).toPlainString();
         return p.contains(".") ? p : p + ".0";
      }
      return q(v.toString());
   }

   private static void comment(StringBuilder sb, String text, String pad) {
      for (String line : text.split("\n")) sb.append(pad).append("# ").append(line).append('\n');
   }

   @SuppressWarnings("unchecked")
   private void emit(StringBuilder sb, String path, String k, Object v, int ind) {
      String pad = " ".repeat(ind);
      String cm = COM.get(path);
      if (cm != null) comment(sb, cm, pad);
      if (v instanceof Map<?, ?> mp) {
         if (mp.isEmpty()) { sb.append(pad).append(key(k)).append(": {}\n"); return; }
         sb.append(pad).append(key(k)).append(":\n");
         List<String> ks = new ArrayList<>();
         for (Object o : mp.keySet()) ks.add(String.valueOf(o));
         ks.sort(Comparator.comparingInt(x -> ORDER.getOrDefault(path + "." + x, 1_000_000)));
         for (String ck : ks) emit(sb, path + "." + ck, ck, ((Map<Object, Object>) mp).get(ck), ind + 2);
      } else if (v instanceof Collection<?> col) {
         if (col.isEmpty()) { sb.append(pad).append(key(k)).append(": []\n"); return; }
         boolean nums = true;
         for (Object o : col) if (!(o instanceof Number)) nums = false;
         if (nums) {
            StringJoiner j = new StringJoiner(", ", "[", "]");
            for (Object o : col) j.add(scalar(o));
            sb.append(pad).append(key(k)).append(": ").append(j).append('\n');
         } else {
            sb.append(pad).append(key(k)).append(":\n");
            for (Object o : col) sb.append(pad).append("  - ").append(scalar(o)).append('\n');
         }
      } else {
         sb.append(pad).append(key(k)).append(": ").append(scalar(v)).append('\n');
      }
   }

   private void save() {
      try {
         StringBuilder sb = new StringBuilder();
         sb.append("# ══════════════════════════════════════════════════════════════\n");
         sb.append("#  Ивент «Распад» - decay.yml\n");
         sb.append("#  Изменения применяются командой /event decay reload\n");
         sb.append("#  Файл перезаписывается плагином: комментарии и порядок ключей сохраняются сами\n");
         sb.append("# ══════════════════════════════════════════════════════════════\n");
         Map<String, Object> all = c.getAll();
         List<String> ks = new ArrayList<>(all.keySet());
         ks.sort(Comparator.comparingInt(x -> ORDER.getOrDefault(x, 1_000_000)));
         boolean service = false;
         for (String k : ks) {
            if (!service && !ORDER.containsKey(k)) {
               service = true;
               sb.append("\n# ══ СЛУЖЕБНЫЕ ДАННЫЕ (точки, рамка портала, лут) - меняются командами и меню, руками лучше не трогать ══\n");
            }
            String h = HEAD.get(k);
            if (h != null) {
               sb.append('\n');
               String[] lines = h.split("\n");
               sb.append("# ══ ").append(lines[0]).append(" ══\n");
               for (int i = 1; i < lines.length; i++) sb.append("# ").append(lines[i]).append('\n');
            }
            emit(sb, k, k, all.get(k), 0);
         }
         Files.writeString(file.toPath(), sb.toString(), StandardCharsets.UTF_8);
      } catch (Exception e) {
         pl.getLogger().warning("Не удалось сохранить decay.yml: " + e);
      }
   }

   /** перечитать decay.yml с диска */
   private void reload() {
      c.reload();
      fillDefaults();
      save();
      NetherBoss.load(c);
      int iv = ci("interval-min");
      if (state == State.IDLE && (iv != lastInterval || nextAt == 0 && b("timer-enabled"))) schedule();
      lastInterval = iv;
   }

   private boolean b(String k) { return cb(k); }

   // ---------- таймер ----------
   /** запланировать следующий автозапуск */
   private void schedule() {
      int mi = ci("interval-min");
      if (!cb("timer-enabled") || mi <= 0) {
         nextAt = 0;
         return;
      }
      nextAt = System.currentTimeMillis() + mi * 60000L;
      markAnnounced(mi * 60L);
   }

   private static long leftSec(long at) { return Math.max(0, (at - System.currentTimeMillis() + 999) / 1000); }

   private List<Integer> announceTimes() {
      List<Integer> out = new ArrayList<>();
      for (Object o : c.getList("announce-times", new ArrayList<>())) {
         try { out.add(o instanceof Number n ? n.intValue() : Integer.parseInt(o.toString().trim())); } catch (Exception ignored) { }
      }
      out.sort(Collections.reverseOrder());
      return out;
   }

   /** пометить уже «прошедшие» пороги объявлений, чтобы после смены времени не было лишних сообщений */
   private void markAnnounced(long left) {
      announced.clear();
      for (int t : announceTimes()) if (t > left) announced.add(t);
   }

   private void announce(long left, String key) {
      for (int t : announceTimes()) {
         if (left <= t && announced.add(t)) pl.getServer().broadcastMessage(m(key, "time", fmt(t), "sec", t));
      }
   }

   // ---------- боссбар / экшнбар ----------
   private Collection<Player> audience(boolean all) {
      if (all || "all".equalsIgnoreCase(cs("bar-audience"))) return pl.getServer().getOnlinePlayers().values();
      Level a = arena();
      return a == null ? Collections.<Player>emptyList() : a.getPlayers().values();
   }

   private void showBars(Collection<Player> who, String barText, String actionText, double frac) {
      boolean useBar = cb("show-bossbar"), useAction = cb("show-actionbar");
      int len = (int) Math.max(0, Math.min(100, Math.round(frac * 100)));
      Set<UUID> seen = new HashSet<>();
      for (Player p : who) {
         if (!p.isOnline()) continue;
         if (useAction) p.sendActionBar(actionText);
         if (useBar) {
            seen.add(p.getUniqueId());
            Long id = bars.get(p.getUniqueId());
            if (id == null || p.getDummyBossBar(id) == null) bars.put(p.getUniqueId(), p.createBossBar(barText, len));
            else p.updateBossBar(barText, len, id);
         }
      }
      dropBars(seen);
   }

   private void dropBars(Set<UUID> keep) {
      for (Iterator<Map.Entry<UUID, Long>> it = bars.entrySet().iterator(); it.hasNext(); ) {
         Map.Entry<UUID, Long> e = it.next();
         if (keep.contains(e.getKey())) continue;
         Player p = pl.getServer().getOnlinePlayers().get(e.getKey());
         if (p != null && p.isOnline()) p.removeBossBar(e.getValue());
         it.remove();
      }
   }

   private void clearBars() { dropBars(Collections.emptySet()); }

   private String pos(Player p) {
      return p.getLevel().getName() + ";" + p.x + ";" + p.y + ";" + p.z + ";" + p.yaw + ";" + p.pitch;
   }

   private Location locOf(String raw) {
      String[] a = raw.split(";");
      if (a.length < 6) return null;
      try {
         pl.getServer().loadLevel(a[0]);
         Level l = pl.getServer().getLevelByName(a[0]);
         if (l == null) return null;
         return new Location(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5]), l);
      } catch (Exception e) {
         return null;
      }
   }

   private Location loc(String key) { return locOf(c.getString(key, "")); }

   private Level levelByName(String n) {
      if (n == null || n.isEmpty()) return null;
      pl.getServer().loadLevel(n);
      return pl.getServer().getLevelByName(n);
   }

   private Location spawnOf(Level l) { return Location.fromObject(l.getSafeSpawn(), l); }

   /** куда попадает игрок из портала во время ивента: мир из настройки world, иначе точка top */
   private Location top() {
      Location t = loc("top");
      Level l = levelByName(cs("world"));
      if (l == null) return t;
      return t != null && t.getLevel() == l ? t : spawnOf(l);
   }

   /** куда ведёт выход после ивента: мир из настройки world2, иначе точка exit */
   private Location exitLoc() {
      Location e = loc("exit");
      Level l = levelByName(cs("world2"));
      if (l == null) return e;
      return e != null && e.getLevel() == l ? e : spawnOf(l);
   }

   private Level arena() {
      Location l = top();
      return l == null ? null : l.getLevel();
   }

   private int[] box() { return box("frame"); }

   private int[] box(String k) {
      List<Integer> b = c.getIntegerList(k + ".box");
      return b.size() == 6 ? b.stream().mapToInt(Integer::intValue).toArray() : null;
   }

   private boolean inBox(String k, Level l, double x, double y, double z) {
      int[] b = box(k);
      return b != null && l.getName().equals(c.getString(k + ".world")) && x >= b[0] && x < b[3] + 1 && y >= b[1] && y < b[4] + 1 && z >= b[2] && z < b[5] + 1;
   }

   /** внутри любой из двух рамок */
   private boolean inFrame(Level l, double x, double y, double z) {
      return inBox("frame", l, x, y, z) || inBox("frame2", l, x, y, z);
   }

   // ---------- области спавна ----------
   private String setZone(Player p, String k) {
      EventsPlugin.Sel s = pl.sels.get(p.getName());
      if (s == null || s.a == null || s.b == null) return "§cСначала выдели область: /event pos1 и /event pos2";
      List<Integer> b = new ArrayList<>();
      for (int i = 0; i < 3; i++) b.add(Math.min(s.a[i], s.b[i]));
      for (int i = 0; i < 3; i++) b.add(Math.max(s.a[i], s.b[i]));
      c.set(k + ".world", p.getLevel().getName());
      c.set(k + ".box", b);
      save();
      showZone(p.getLevel(), box(k), k.equals("mobzone") ? "minecraft:villager_happy" : "minecraft:basic_flame_particle", 16);
      return k.equals("mobzone") ? "§aОбласть обычных мобов сохранена" : "§aОбласть босса сохранена";
   }

   /** подсветка контура области частицами несколько секунд */
   private void showZone(Level l, int[] b, String particle, int times) {
      for (int x = b[0]; x <= b[3] + 1; x++)
         for (int z = b[2]; z <= b[5] + 1; z++)
            if (x == b[0] || x == b[3] + 1 || z == b[2] || z == b[5] + 1) {
               l.addParticleEffect(new Vector3(x, b[1] + 1.2, z), particle);
               l.addParticleEffect(new Vector3(x, b[4] + 1.0, z), particle);
            }
      if (times > 1) pl.getServer().getScheduler().scheduleDelayedTask(pl, () -> showZone(l, b, particle, times - 1), 10);
   }

   /** точка на полу внутри области (center = середина, иначе случайная) */
   private Location inZone(String k, boolean center) {
      int[] b = box(k);
      Level l = levelByName(c.getString(k + ".world"));
      if (b == null || l == null) return null;
      Random r = new Random();
      for (int t = 0; t < 12; t++) {
         int x = center && t == 0 ? (b[0] + b[3]) / 2 : b[0] + r.nextInt(b[3] - b[0] + 1);
         int z = center && t == 0 ? (b[2] + b[5]) / 2 : b[2] + r.nextInt(b[5] - b[2] + 1);
         if (!l.isChunkLoaded(x >> 4, z >> 4)) continue;
         for (int y = b[4]; y >= b[1] - 1; y--)
            if (l.getBlockIdAt(x, y, z) != 0 && l.getBlockIdAt(x, y + 1, z) == 0 && l.getBlockIdAt(x, y + 2, z) == 0)
               return new Location(x + 0.5, y + 1, z + 0.5, 0, 0, l);
      }
      return null;
   }

   // ---------- миры рамок ----------
   private void frameWorlds(Player p) {
      String[] keys = {"world", "world2"};
      String[] titles = {"Рамка входа (во время ивента)", "Рамка выхода (после ивента)"};
      List<String> buttons = new ArrayList<>();
      for (int i = 0; i < 2; i++) buttons.add(titles[i] + "\n§8→ " + (cs(keys[i]).isEmpty() ? "по точке" : cs(keys[i])));
      pl.gui.menu(p, "Куда телепортируют рамки", "Выбери рамку", buttons, i -> {
         List<String> worlds = new ArrayList<>();
         worlds.add("По точке");
         for (Level l : pl.getServer().getLevels().values()) worlds.add(l.getName());
         List<Element> els = new ArrayList<>();
         els.add(new cn.nukkit.form.element.ElementDropdown("Мир", worlds, Math.max(0, worlds.indexOf(cs(keys[i])))));
         pl.gui.custom(p, titles[i], els, r -> {
            String w = r.getDropdownResponse(0).getElementContent();
            c.set(keys[i], w.equals("По точке") ? "" : w);
            save();
            p.sendMessage(m("prefix") + "§a" + titles[i] + " → " + w);
         });
      });
   }

   // ---------- рамка ----------
   /** рамка как портал в ад: просто выделяешь область (pos1/pos2), обсидиан и портал строятся сами */
   private String buildFrame(Player p, String k) {
      EventsPlugin.Sel s = pl.sels.get(p.getName());
      if (s == null || s.a == null || s.b == null) return m("frame-select");
      int[] b = new int[6];
      for (int i = 0; i < 3; i++) { b[i] = Math.min(s.a[i], s.b[i]); b[i + 3] = Math.max(s.a[i], s.b[i]); }
      boolean flatX = b[0] == b[3], flatZ = b[2] == b[5];
      if (flatX == flatZ) return m("frame-flat");
      if (b[4] - b[1] < 3 || (flatX ? b[5] - b[2] : b[3] - b[0]) < 2 || (long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1) > 900) return m("frame-size");
      if (box(k) != null) return m("frame-exists");
      Level l = p.getLevel();
      List<String> old = new ArrayList<>();
      for (int x = b[0]; x <= b[3]; x++)
         for (int y = b[1]; y <= b[4]; y++)
            for (int z = b[2]; z <= b[5]; z++) {
               old.add(x + "," + y + "," + z + "," + l.getBlockIdAt(x, y, z) + "," + l.getBlockDataAt(x, y, z));
               boolean edge = y == b[1] || y == b[4] || (flatX ? z == b[2] || z == b[5] : x == b[0] || x == b[3]);
               l.setBlock(new Vector3(x, y, z), edge ? Block.get(49, 0) : Block.get(0), true, false);
            }
      c.set(k + ".world", l.getName());
      c.set(k + ".box", Arrays.asList(b[0], b[1], b[2], b[3], b[4], b[5]));
      c.set(k + ".old", old);
      save();
      film(k, true);
      return m(k.equals("frame") ? "frame-built" : "frame2-built");
   }

   private String removeFrame(String k) {
      if (box(k) == null) return m(k.equals("frame") ? "frame-none" : "frame2-none");
      Level l = levelByName(c.getString(k + ".world"));
      if (l == null) return m("frame-world");
      for (String s : c.getStringList(k + ".old")) {
         String[] a = s.split(",");
         l.setBlock(new Vector3(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])), Block.get(Integer.parseInt(a[3]), Integer.parseInt(a[4])), true, false);
      }
      c.set(k + ".box", new ArrayList<Integer>());
      c.set(k + ".old", new ArrayList<String>());
      save();
      return m(k.equals("frame") ? "frame-removed" : "frame2-removed");
   }

   /** адская плёнка внутри рамки (портал выглядит как настоящий портал в ад) */
   private void film(String k, boolean on) {
      int[] b = box(k);
      if (b == null) return;
      Level l = levelByName(c.getString(k + ".world"));
      if (l == null) return;
      boolean flatX = b[0] == b[3];
      for (int x = flatX ? b[0] : b[0] + 1; x <= (flatX ? b[3] : b[3] - 1); x++)
         for (int y = b[1] + 1; y < b[4]; y++)
            for (int z = flatX ? b[2] + 1 : b[2]; z <= (flatX ? b[5] - 1 : b[5]); z++) {
               int id = l.getBlockIdAt(x, y, z);
               int axis = flatX ? 2 : 1;
               if (on ? id != 90 || l.getBlockDataAt(x, y, z) != axis : id == 90) {
                  Block nb = Block.get(on ? 90 : 0);
                  if (on) nb.setDamage(axis);
                  l.setBlock(new Vector3(x, y, z), nb, true, false);
               }
            }
   }

   private void filmAll(boolean on) { film("frame", on); film("frame2", on); }

   private final Map<UUID, Long> portalMsg = new HashMap<>();

   /**
    * Порталы: первая рамка работает во время ивента (телепорт на арену), вторая - когда ивента нет (выход).
    * Закрытая рамка пишет игроку, что сейчас не работает.
    */
   private void portalTick() {
      if (ticks % 20 == 1) filmAll(true);
      long now = System.currentTimeMillis();
      for (String k : new String[]{"frame", "frame2"}) {
         if (box(k) == null) continue;
         Level fl = pl.getServer().getLevelByName(c.getString(k + ".world"));
         if (fl == null) continue;
         boolean first = k.equals("frame");
         boolean open = first == running;
         for (Player p : new ArrayList<>(fl.getPlayers().values())) {
            if (!inBox(k, fl, p.x, p.y, p.z)) continue;
            if (open) {
               Location dest = first ? top() : exitLoc();
               if (dest == null) continue;
               p.teleport(dest);
               p.sendTitle(m(first ? "sent-top-title" : "sent-exit-title"), m(first ? "sent-top-sub" : "sent-exit-sub"));
            } else if (now - portalMsg.getOrDefault(p.getUniqueId(), 0L) >= 2500) {
               portalMsg.put(p.getUniqueId(), now);
               p.sendTip(m(first ? "no-event" : "exit-closed"));
            }
         }
      }
   }

   @EventHandler
   public void onPortalEnter(cn.nukkit.event.entity.EntityPortalEnterEvent e) {
      cn.nukkit.entity.Entity en = e.getEntity();
      for (int dx = -1; dx <= 1; dx++)
         for (int dz = -1; dz <= 1; dz++)
            if (inFrame(en.getLevel(), en.x + dx, en.y, en.z + dz)) {
               e.setCancelled();
               return;
            }
   }

   /** обычный телепорт в ад из нашей рамки запрещён */
   @EventHandler
   public void onNetherTravel(PlayerTeleportEvent e) {
      Location f = e.getFrom();
      if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) return;
      for (int dx = -1; dx <= 1; dx++)
         for (int dz = -1; dz <= 1; dz++)
            if (inFrame(f.getLevel(), f.x + dx, f.y, f.z + dz)) {
               e.setCancelled();
               return;
            }
   }

   // ====================================================================
   //  Запуск / отсчёт / остановка
   // ====================================================================

   /** проверка, можно ли запускать; null = всё в порядке */
   private String check() {
      if (box("frame") == null) return m("err-no-frame");
      if (top() == null || exitLoc() == null || loc("boss") == null && box("bosszone") == null) return m("err-no-points");
      if (exitLoc().getLevel() == arena()) return m("err-exit-same-world");
      return null;
   }

   /** немедленный запуск (старый метод, оставлен для совместимости) */
   String start() {
      if (state != State.IDLE) return m("err-running");
      String err = check();
      if (err != null) return err;
      begin();
      return null;
   }

   private void begin() {
      state = State.RUNNING;
      running = true;
      filmAll(true);
      bossDead = false;
      rageShown = false;
      bossHp = ci("boss-hp");
      dmg.clear();
      names.clear();
      totalSec = Math.max(1, ci("duration-sec"));
      endAt = System.currentTimeMillis() + totalSec * 1000L;
      markAnnounced(totalSec);
      nextMobs = 0;
      nextAt = 0;
      lastShown = -1;
      clearBars();
      int[] b = box();
      Notify.all(pl, m("portal-open-title"), m("portal-open-sub", "x", b[0], "y", b[1], "z", b[2]));
   }

   private void beginCountdown(long seconds) {
      state = State.COUNTDOWN;
      countdownTotal = (int) Math.max(1, seconds);
      nextAt = System.currentTimeMillis() + seconds * 1000L;
      markAnnounced(seconds);
      lastShown = -1;
   }

   /** запуск по команде: сразу или с отсчётом; возвращает ошибку или null */
   private String startCommand(boolean now) {
      if (state != State.IDLE) return m("err-running");
      String err = check();
      if (err != null) return err;
      int cd = ci("countdown-before-sec");
      if (!now && cd > 0 && cb("countdown-on-manual-start")) {
         beginCountdown(cd);
         return m("countdown-started", "time", fmt(cd));
      }
      begin();
      return m("started");
   }

   /** тихая остановка при выключении плагина */
   void stop() { finish(Reason.SHUTDOWN); }

   private void cancelCountdown() {
      state = State.IDLE;
      clearBars();
      schedule();
   }

   private void finish(Reason r) {
      if (state == State.COUNTDOWN) {
         cancelCountdown();
         return;
      }
      if (state != State.RUNNING) return;
      state = State.IDLE;
      running = false;
      try { filmAll(true); } catch (Throwable t) { pl.getLogger().warning("Распад: не обновлена плёнка портала: " + t); }
      // награды: босс жив, а время вышло (или админ остановил и это разрешено)
      try {
         if (!bossDead && (r == Reason.TIMEOUT || r == Reason.ADMIN && cb("reward-on-admin-stop"))) {
            int pct = Math.max(0, Math.min(100, ci("timeout-reward-percent")));
            if (pct > 0) payPool(pct, false, null);
         }
      } catch (Throwable t) {
         pl.getLogger().warning("Распад: ошибка выдачи наград: " + t);
      }
      // вернуть игроков
      try {
         Location exit = exitLoc();
         Level a = arena();
         if (a != null && exit != null) {
            for (Player p : new ArrayList<>(a.getPlayers().values())) {
               p.teleport(exit);
               if (r != Reason.SHUTDOWN) p.sendMessage(m("returned"));
            }
         }
      } catch (Throwable t) {
         pl.getLogger().warning("Распад: ошибка возврата игроков: " + t);
      }
      // убрать мобов и босса
      for (Entity e : mobList) if (!e.closed) e.close();
      mobList.clear();
      mobs.clear();
      if (boss != null && !boss.closed) boss.close();
      boss = null;
      try {
         Level a = arena();
         if (a != null) for (Entity e : a.getEntities()) if (e instanceof NetherBoss && !e.closed) e.close();
      } catch (Throwable ignored) { }
      clearBars();
      schedule();
      if (r != Reason.SHUTDOWN) {
         Notify.all(pl, m("ended-title"), m(r == Reason.TIMEOUT ? "ended-timeout" : "ended-admin"));
      }
   }

   // ====================================================================
   //  Игровой цикл (каждые 10 тиков)
   // ====================================================================
   void tick() {
      long now = System.currentTimeMillis();
      ticks++;
      try { portalTick(); } catch (Throwable t) { pl.getLogger().warning("Распад: ошибка портала: " + t); }
      switch (state) {
         case IDLE -> idleTick(now);
         case COUNTDOWN -> countdownTick(now);
         case RUNNING -> runningTick(now);
      }
   }

   private void idleTick(long now) {
      if (!cb("timer-enabled")) { nextAt = 0; return; }
      if (nextAt <= 0) schedule();
      if (nextAt <= 0) return;
      long left = leftSec(nextAt);
      announce(left, "announce-start");
      if (now >= nextAt) {
         String err = check();
         if (err != null) { pl.getLogger().warning("Распад: " + strip(err)); schedule(); return; }
         begin();
         return;
      }
      int cd = ci("countdown-before-sec");
      if (cd > 0 && left <= cd) {
         String err = check();
         if (err != null) { pl.getLogger().warning("Распад: " + strip(err)); schedule(); return; }
         beginCountdown(left);
         countdownTotal = Math.max(countdownTotal, cd);
      }
   }

   private void countdownTick(long now) {
      long left = leftSec(nextAt);
      announce(left, "announce-start");
      if (now >= nextAt) {
         String err = check();
         if (err != null) { pl.getLogger().warning("Распад: " + strip(err)); cancelCountdown(); return; }
         begin();
         return;
      }
      String t = fmt(left);
      showBars(audience(true), m("bossbar-countdown", "time", t), m("actionbar-countdown", "time", t), (double) left / Math.max(1, countdownTotal));
      if (left <= 5 && left != lastShown) {
         lastShown = left;
         for (Player p : pl.getServer().getOnlinePlayers().values()) {
            p.sendTitle(m("countdown-title"), m("countdown-sub", "sec", left, "time", t), 0, 25, 5);
            p.getLevel().addSound(p, Sound.RANDOM_LEVELUP, 1f, 0.6f + 0.1f * (5 - left), p);
         }
      }
   }

   private void runningTick(long now) {
      if (now >= endAt) { finish(Reason.TIMEOUT); return; }
      long left = leftSec(endAt);
      announce(left, "announce-end");
      Level a = arena();
      String t = fmt(left);
      showBars(audience(false), m("bossbar-running", "time", t), m("actionbar-running", "time", t), (double) left / Math.max(totalSec, left));
      if (a == null || a.getPlayers().isEmpty()) return;
      mobList.removeIf(e -> e.closed || !e.isAlive());
      if (now >= nextMobs) {
         nextMobs = now + ci("mob-respawn-sec") * 1000L;
         List<String> spots = c.getStringList("mob-points");
         for (int i = mobList.size(); i < ci("mob-count") && (!spots.isEmpty() || box("mobzone") != null); i++) {
            Location s = box("mobzone") != null ? inZone("mobzone", false) : locOf(spots.get(new Random().nextInt(spots.size())));
            Entity e = s == null ? null : Entity.createEntity(cs("mob-type"), s);
            if (e == null) break;
            prepare(e, ci("mob-hp"));
            mobs.add(e.getId());
            mobList.add(e);
         }
      }
      if (!bossDead) {
         if (boss != null && !boss.isAlive()) {
            // босс уже мёртв, а событие смерти не дошло: засчитываем сами
            bossDown(boss, killerOf(boss));
         } else {
            if (boss == null || boss.closed) spawnBoss();
            if (boss != null && !boss.closed) {
               bossHp = boss.getHealth();
               boolean rage = boss instanceof NetherBoss nb && nb.isEnraged();
               boss.setNameTag(m(rage ? "boss-name-rage" : "boss-name", "hp", (int) Math.ceil(bossHp), "max", ci("boss-hp")));
               if (boss instanceof NetherBoss nb) {
                  nb.damage = ci("boss-damage");
                  if (nb.isEnraged() && !rageShown) {
                     rageShown = true;
                     for (Player p : a.getPlayers().values()) p.sendTitle(m("rage-title"), m("rage-sub"), 5, 40, 10);
                  }
               }
            }
         }
      }
   }

   private void prepare(Entity e, int hp) {
      e.setMaxHealth(Math.max(1, hp));
      e.setHealth(Math.max(1, hp));
      e.setCanBeSavedWithChunk(false);
      e.spawnToAll();
   }

   private void spawnBoss() {
      Location s = box("bosszone") != null ? inZone("bosszone", true) : loc("boss");
      if (s == null || !s.getLevel().isChunkLoaded(s.getFloorX() >> 4, s.getFloorZ() >> 4)) return;
      String type = cs("boss-type");
      if (type.equalsIgnoreCase("custom") && customOk) {
         NetherBoss nb = new NetherBoss(s.getChunk(), Entity.getDefaultNBT(s));
         nb.damage = ci("boss-damage");
         nb.zone = box("bosszone");
         boss = nb;
      } else {
         boss = Entity.createEntity(type.equalsIgnoreCase("custom") ? "WitherSkeleton" : type, s);
      }
      if (boss == null) return;
      rageShown = false;
      // никогда не возрождаем босса с хп меньше 1: иначе он тут же «умирал»
      float hp = Math.max(1f, bossHp);
      prepare(boss, ci("boss-hp"));
      boss.setHealth(hp);
      if (boss instanceof NetherBoss nb && hp < ci("boss-hp")) nb.skipIntro();
      boss.setNameTagVisible(true);
      boss.setNameTagAlwaysVisible(true);
   }

   // ====================================================================
   //  Награды
   // ====================================================================
   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBossDamage(EntityDamageByEntityEvent e) {
      if (!running || e.getEntity() != boss || !(e.getDamager() instanceof Player p)) return;
      double real = Math.min(e.getFinalDamage(), e.getEntity().getHealth());
      if (real <= 0) return;
      dmg.merge(p.getUniqueId(), real, Double::sum);
      names.put(p.getUniqueId(), p.getName());
   }

   private static Player killerOf(Entity en) {
      return en.getLastDamageCause() instanceof EntityDamageByEntityEvent d && d.getDamager() instanceof Player p ? p : null;
   }

   /**
    * Выплата из фонда damage-pool пропорционально урону.
    * death = true: сообщение о победе над боссом (со строкой «добил»), иначе сообщение «время вышло».
    */
   private void payPool(double percent, boolean death, Player killer) {
      boolean don = cb("don-currency");
      double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
      List<Map.Entry<UUID, Double>> top = new ArrayList<>(dmg.entrySet());
      top.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
      StringBuilder msg = new StringBuilder(death ? m("boss-killed") : m("timeout-rewards"));
      int place = 1;
      for (Map.Entry<UUID, Double> en : top) {
         long reward = total <= 0 ? 0 : (long) (ci("damage-pool") * percent / 100.0 * en.getValue() / total);
         String name = names.getOrDefault(en.getKey(), "?");
         if (reward > 0 && Eco.add(pl, en.getKey(), name, don, reward, death ? "decay boss damage" : "decay timeout damage")) {
            Player online = pl.getServer().getOnlinePlayers().get(en.getKey());
            if (online != null) online.sendMessage(m("reward-personal", "reward", reward));
         }
         if (place <= 3) {
            String line = m(death ? "boss-killed-line" : "timeout-rewards-line", "place", place, "player", name, "dmg", en.getValue().intValue(), "reward", reward);
            msg.append(death ? "" : "\n").append(line);
            place++;
         }
      }
      if (death && killer != null && Eco.add(pl, killer.getUniqueId(), killer.getName(), don, ci("kill-reward"), "decay boss kill"))
         msg.append(m("boss-killed-killer", "player", killer.getName(), "reward", ci("kill-reward")));
      if (death || !top.isEmpty()) pl.getServer().broadcastMessage(msg.toString());
   }

   @EventHandler
   public void onDeath(EntityDeathEvent e) {
      Entity en = e.getEntity();
      boolean don = cb("don-currency");
      Player killer = killerOf(en);
      if (mobs.remove(en.getId())) {
         e.setDrops(new Item[0]);
         if (killer == null) return;
         long coins = ci("mob-coins");
         if (Eco.add(pl, killer.getUniqueId(), killer.getName(), don, coins, "decay mob")) killer.sendTip(m("mob-coins", "n", coins));
         drop(en, "mob-loot", ci("mob-item-chance"));
      } else if (running && en == boss && !bossDead) {
         e.setDrops(new Item[0]);
         bossDown(en, killer);
      }
   }

   /** босс повержен: лут, награды, сокращение таймера. Вызывается ровно один раз */
   private void bossDown(Entity en, Player killer) {
      if (bossDead) return;
      bossDead = true;
      drop(en, "boss-loot", 100);
      payPool(100, true, killer);
      int after = ci("after-boss-kill-sec");
      if (after >= 0) {
         long limit = System.currentTimeMillis() + after * 1000L;
         if (limit < endAt) {
            endAt = limit;
            markAnnounced(Math.max(1, after));
         }
      }
   }

   private void drop(Entity at, String key, int chance) {
      for (String s : c.getStringList(key)) {
         if (new Random().nextInt(100) >= chance) continue;
         String[] a = s.split(":", 4);
         Item it = Item.get(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
         if (a.length > 3 && !a[3].isEmpty()) it.setCompoundTag(Base64.getDecoder().decode(a[3]));
         at.getLevel().dropItem(at, it);
      }
   }

   // ====================================================================
   //  Защита
   // ====================================================================
   @EventHandler(priority = EventPriority.LOW)
   public void onPvp(EntityDamageByEntityEvent e) {
      if (!(e.getEntity() instanceof Player v) || !(e.getDamager() instanceof Player d)) return;
      Level a = arena();
      int split = ci("split-y");
      if (a != null && v.getLevel() == a && (v.y >= split || d.y >= split)) {
         e.setCancelled();
         d.sendTip(m("pvp-off"));
      }
   }

   private boolean locked(Player p, Block b) {
      if (p.hasPermission("events.admin")) return false;
      return inFrame(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()) || cb("protect-arena") && b.getLevel() == arena();
   }

   @EventHandler public void onBreak(BlockBreakEvent e) { if (locked(e.getPlayer(), e.getBlock())) e.setCancelled(); }
   @EventHandler public void onPlace(BlockPlaceEvent e) { if (locked(e.getPlayer(), e.getBlock())) e.setCancelled(); }
   @EventHandler public void onExplode(EntityExplodeEvent e) {
      Level a = arena();
      e.getBlockList().removeIf(b -> b.getLevel() == a || inFrame(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()));
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      pl.getServer().getScheduler().scheduleDelayedTask(pl, new Task() {
         public void onRun(int t) {
            Location exit = exitLoc();
            if (!running && p.isOnline() && exit != null && p.getLevel() == arena() && !p.hasPermission("events.admin")) p.teleport(exit);
         }
      }, 40);
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent e) {
      Location exit = exitLoc();
      if (exit != null && e.getRespawnPosition().getLevel() == arena()) e.setRespawnPosition(exit);
   }

   // ====================================================================
   //  Команды и меню
   // ====================================================================

   private String setTime(String arg) {
      boolean rel = arg.startsWith("+") || arg.startsWith("-");
      int sign = arg.startsWith("-") ? -1 : 1;
      int v = EventsPlugin.parseTime(rel ? arg.substring(1) : arg);
      if (v <= 0) return m("time-bad");
      long now = System.currentTimeMillis();
      switch (state) {
         case RUNNING -> {
            long nw = Math.max(1, rel ? leftSec(endAt) + sign * (long) v : v);
            endAt = now + nw * 1000L;
            totalSec = (int) Math.max(totalSec, nw);
            markAnnounced(nw);
            return m("time-set-running", "time", fmt(nw));
         }
         case COUNTDOWN -> {
            long nw = Math.max(1, rel ? leftSec(nextAt) + sign * (long) v : v);
            nextAt = now + nw * 1000L;
            countdownTotal = (int) Math.max(countdownTotal, nw);
            markAnnounced(nw);
            return m("time-set-countdown", "time", fmt(nw));
         }
         default -> {
            if (!cb("timer-enabled") || nextAt <= 0) return m("time-nothing");
            long nw = Math.max(1, rel ? leftSec(nextAt) + sign * (long) v : v);
            nextAt = now + nw * 1000L;
            markAnnounced(nw);
            return m("time-set-wait", "time", fmt(nw));
         }
      }
   }

   private String status() {
      switch (state) {
         case RUNNING -> {
            String bs = bossDead ? m("boss-state-dead")
               : boss != null && !boss.closed ? m("boss-state-alive", "hp", (int) Math.ceil(boss.getHealth()), "max", ci("boss-hp"))
               : m("boss-state-none");
            return m("status-running", "time", fmt(leftSec(endAt)), "boss", bs);
         }
         case COUNTDOWN -> { return m("status-countdown", "time", fmt(leftSec(nextAt))); }
         default -> {
            return nextAt > 0 && cb("timer-enabled") ? m("status-idle", "time", fmt(leftSec(nextAt))) : m("status-idle-manual");
         }
      }
   }

   void command(CommandSender s, String[] a) {
      Player p = s instanceof Player pp ? pp : null;
      String sub = a.length > 1 ? a[1].toLowerCase() : "menu";
      String arg = a.length > 2 ? a[2].toLowerCase() : "";
      String msg = null;
      switch (sub) {
         case "start" -> msg = startCommand(arg.equals("now"));
         case "stop" -> {
            if (state == State.IDLE) msg = m("nothing-to-stop");
            else {
               boolean cd = state == State.COUNTDOWN;
               finish(Reason.ADMIN);
               msg = m(cd ? "countdown-cancelled" : "stopped");
            }
         }
         case "time" -> msg = arg.isEmpty() ? m("time-usage") : setTime(arg);
         case "reload" -> {
            try { reload(); msg = m("reloaded"); } catch (Exception ex) { msg = m("reload-failed", "error", String.valueOf(ex.getMessage())); }
         }
         case "status" -> msg = status();
         case "worlds" -> { if (p != null) frameWorlds(p); else msg = m("only-player"); }
         case "unframe" -> msg = running ? m("unframe-running") : removeFrame("frame");
         case "unframe2" -> msg = running ? m("unframe-running") : removeFrame("frame2");
         case "world", "world2" -> {
            String name = a.length > 2 ? a[2] : "";
            if (name.isEmpty()) msg = m("world-usage");
            else if (name.equals("-")) { c.set(sub, ""); save(); msg = m("world-cleared", "what", sub); }
            else {
               Level wl = levelByName(name);
               if (wl == null) msg = m("world-missing", "world", name);
               else { c.set(sub, wl.getName()); save(); msg = m("world-set", "what", sub, "world", wl.getName()); }
            }
         }
         case "frame", "frame2", "set", "clearmobs", "loot", "menu", "settings" -> {
            if (p == null) { msg = m("only-player"); break; }
            switch (sub) {
               case "frame" -> msg = buildFrame(p, "frame");
               case "frame2" -> msg = buildFrame(p, "frame2");
               case "set" -> {
                  if (arg.equals("top") || arg.equals("boss") || arg.equals("exit")) c.set(arg, pos(p));
                  else if (arg.equals("split")) c.set("split-y", p.getFloorY());
                  else if (arg.equals("mob")) { List<String> l = c.getStringList("mob-points"); l.add(pos(p)); c.set("mob-points", l); }
                  else if (arg.equals("mobzone") || arg.equals("bosszone")) { msg = setZone(p, arg); break; }
                  else { msg = m("set-usage"); break; }
                  save();
                  msg = m("set-saved", "what", arg);
               }
               case "clearmobs" -> { c.set("mob-points", new ArrayList<String>()); save(); msg = m("mobs-cleared"); }
               case "loot" -> loot(p, arg.equals("boss") ? "boss-loot" : "mob-loot");
               case "settings" -> settings(p);
               default -> menu(p);
            }
         }
         default -> { if (p != null) menu(p); else msg = m("usage"); }
      }
      if (msg != null) s.sendMessage(m("prefix") + msg);
   }

   private void loot(Player p, String key) {
      List<Item> pre = new ArrayList<>();
      for (String s : c.getStringList(key)) {
         String[] a = s.split(":", 4);
         Item it = Item.get(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
         if (a.length > 3 && !a[3].isEmpty()) it.setCompoundTag(Base64.getDecoder().decode(a[3]));
         pre.add(it);
      }
      LootEditor.open(pl, p, color(cs("gui.loot-title")), pre, (pp, items) -> {
         List<String> out = new ArrayList<>();
         for (Object o : (List<?>) items) {
            Item it = (Item) o;
            byte[] tag = it.getCompoundTag();
            out.add(it.getId() + ":" + it.getDamage() + ":" + it.getCount() + ":" + (tag == null ? "" : Base64.getEncoder().encodeToString(tag)));
         }
         c.set(key, out);
         save();
         ((Player) pp).sendMessage(m("loot-saved", "n", out.size()));
      });
   }

   void menu(Player p) {
      boolean on = state != State.IDLE;
      String[][] items = {
         {color(cs(on ? "gui.menu.stop" : "gui.menu.start")), on ? "stop" : "start", ""},
         {color(cs("gui.menu.frame")), "frame", ""}, {color(cs("gui.menu.unframe")), "unframe", ""},
         {color(cs("gui.menu.frame2")), "frame2", ""}, {color(cs("gui.menu.unframe2")), "unframe2", ""},
         {"Куда телепортируют рамки", "worlds", ""}, {"Область обычных мобов (pos1/pos2)", "set", "mobzone"}, {"Область босса (pos1/pos2)", "set", "bosszone"},
         {color(cs("gui.menu.set-top")), "set", "top"}, {color(cs("gui.menu.set-boss")), "set", "boss"}, {color(cs("gui.menu.set-exit")), "set", "exit"},
         {color(cs("gui.menu.set-split")), "set", "split"}, {color(cs("gui.menu.add-mob")), "set", "mob"}, {color(cs("gui.menu.clear-mobs")), "clearmobs", ""},
         {color(cs("gui.menu.loot-mob")), "loot", "mob"}, {color(cs("gui.menu.loot-boss")), "loot", "boss"}, {color(cs("gui.menu.settings")), "settings", ""}};
      List<String> b = new ArrayList<>();
      for (String[] i : items) b.add(i[0]);
      pl.gui.menu(p, color(cs("gui.menu-title")), color(cs("gui.menu-content")), b, i -> {
         if (items[i][1].equals("settings")) settings(p);
         else command(p, new String[]{"decay", items[i][1], items[i][2]});
      });
   }

   /** поле окна настроек: ключ и тип (i - целое, t - текст, b - переключатель) */
   private static final String[][] FIELDS = {
      {"world", "w"}, {"world2", "w"}, {"timer-enabled", "b"}, {"interval-min", "i"}, {"duration-sec", "i"}, {"countdown-before-sec", "i"},
      {"show-bossbar", "b"}, {"show-actionbar", "b"}, {"time-format", "t"},
      {"mob-type", "t"}, {"mob-count", "i"}, {"mob-hp", "i"}, {"mob-respawn-sec", "i"}, {"mob-coins", "i"}, {"mob-item-chance", "i"},
      {"boss-type", "t"}, {"boss-hp", "i"}, {"boss-damage", "i"}, {"kill-reward", "i"}, {"damage-pool", "i"}};

   private void settings(Player p) {
      List<Element> els = new ArrayList<>();
      for (String[] f : FIELDS) {
         String label = color(cs("gui.settings." + f[0]));
         if (f[1].equals("b")) els.add(new ElementToggle(label, cb(f[0])));
         else els.add(new ElementInput(label, "", cs(f[0])));
      }
      pl.gui.custom(p, color(cs("gui.settings-title")), els, r -> {
         for (int i = 0; i < FIELDS.length; i++) {
            String key = FIELDS[i][0], kind = FIELDS[i][1];
            String label = color(cs("gui.settings." + key));
            if (kind.equals("b")) { c.set(key, r.getToggleResponse(i)); continue; }
            String v = r.getInputResponse(i).trim();
            if (kind.equals("t")) { if (!v.isEmpty()) c.set(key, v); continue; }
            if (kind.equals("w")) {
               if (v.isEmpty() || v.equals("-")) { c.set(key, ""); continue; }
               Level wl = levelByName(v);
               if (wl == null) p.sendMessage(m("world-missing", "world", v)); else c.set(key, wl.getName());
               continue;
            }
            try { c.set(key, Math.max(0, Integer.parseInt(v))); } catch (Exception ex) { p.sendMessage(m("settings-bad-number", "label", label)); }
         }
         save();
         lastInterval = ci("interval-min");
         if (state == State.IDLE) schedule();
         p.sendMessage(m("settings-saved"));
      });
   }
}
