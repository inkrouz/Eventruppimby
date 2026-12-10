package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.bossbar.BossBarColor;
import cn.nukkit.bossbar.DummyBossBar;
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
import cn.nukkit.math.Vector3;
import cn.nukkit.scheduler.Task;
import cn.nukkit.utils.Config;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ивент «Распад»: портал, арена (верх без PvP, низ с PvP и боссом). Всё настраивается в decay.yml. */
public final class Decay implements Listener {
   private final EventsPlugin pl;
   private final Config c;
   private final boolean customOk;
   boolean running = false;
   /** endAt - конец ивента; startAt - момент старта (0 = старт не запланирован); nextMobs - доспавн мобов */
   private long endAt, startAt, nextMobs;
   /** старт назначен командой (а не таймером): настройки и reload его не сбрасывают */
   private boolean manualWait;
   /** сколько секунд всего длится текущий отсчёт (для полоски) и последняя показанная отметка (для объявлений) */
   private long runTotal, lastLeft = Long.MAX_VALUE;
   private Entity boss;
   private boolean bossDead, bossEnraged;
   private float bossHp;
   private final Set<Long> mobs = new HashSet<>();
   private final List<Entity> mobList = new ArrayList<>();
   private final Map<UUID, Double> dmg = new HashMap<>();
   private final Map<UUID, String> names = new HashMap<>();
   private final Map<UUID, DummyBossBar> bars = new HashMap<>();
   private int ticks;

   // ---------- настройки по умолчанию ----------
   private static final Map<String, Object> DEF = new LinkedHashMap<>();
   private static final Map<String, String> CM = new LinkedHashMap<>();
   private static final Map<String, String> MSG = new LinkedHashMap<>();

   private static void d(String k, Object v, String comment) {
      DEF.put(k, v);
      if (comment != null) CM.put(k, comment);
   }

   private static void m(String k, String v) { MSG.put(k, v); }

   static {
      CM.put("#header", "Ивент «Распад». Файл можно править руками, потом /event decay reload.\nЦвета в сообщениях: &c, &a, &5 и т.д. Подстановки: {time}, {player} и другие (у каждого сообщения свои).");
      d("interval-min", 0, "=== ТАЙМЕР ===\nИнтервал между автозапусками, минут. 0 = автозапуска нет, только вручную");
      d("duration-sec", 900, "Длительность ивента, сек");
      d("split-y", 64, "=== АРЕНА ===\nВысота границы PvP: выше - PvP выключено (задаётся /event decay set split)");
      d("mob-type", "Blaze", "Моб на верхнем уровне арены (Blaze, Zombie...)");
      d("mob-count", 10, "Сколько мобов держать одновременно");
      d("mob-hp", 20, "HP моба");
      d("mob-respawn-sec", 20, "Через сколько секунд доспавнивать мобов");
      d("mob-coins", 50, "Монеты за убийство моба");
      d("mob-item-chance", 40, "Шанс выпадения предмета из mob-loot, %");
      d("boss-type", "custom", "=== БОСС ===\ncustom = свой босс с анимациями (нужен ресурспак RuppimBoss), либо имя обычного моба");
      d("boss-hp", 600, "HP босса");
      d("boss-damage", 8, "Базовый урон своего босса (умения умножают его на damage-mult)");
      d("kill-reward", 2000, "=== НАГРАДЫ ===\nНаграда тому, кто добил босса");
      d("damage-pool", 5000, "Фонд за урон по боссу: делится между игроками пропорционально урону");
      d("don-currency", false, "true = выплаты в донатной валюте");
      d("protect-arena", true, "Запретить ломать и ставить блоки на арене (не касается events.admin)");
      d("timer-enabled", true, "=== ВРЕМЯ ИВЕНТА ===\nВключён ли таймер автозапуска. false = ивент запускается только командой /event decay start");
      d("countdown-before-sec", 10, "Отсчёт до старта, сек: за столько секунд до открытия портала показывается обратный отсчёт.\nТо же ожидание и после /event decay start (чтобы пропустить: /event decay start now). 0 = без отсчёта");
      d("announce-times", new ArrayList<>(Arrays.asList(300, 60, 30, 10, 5)), "Когда объявлять в чат, сколько осталось (в секундах): и до старта, и до конца ивента");
      d("show-bossbar", true, "Показывать оставшееся время полоской босса");
      d("show-actionbar", true, "Показывать оставшееся время над хотбаром");
      d("show-scope", "arena", "Кому показывать время во время ивента: arena = игрокам на арене, all = всем на сервере");
      d("bossbar-color", "PURPLE", "Цвет полоски: PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE");
      d("time-format", "mm:ss", "Формат времени. HH/H - часы, mm/m - минуты, ss/s - секунды (HH:mm:ss, mm:ss, m мин s сек).\nНе пишите в формате латинские H, m, s как обычные буквы. auto = автоматически (мм:сс или ч:мм:сс)");
      d("timeout-pool-percent", 50, "Если время вышло, а босс жив: какая часть damage-pool (в %) делится между игроками по нанесённому урону. 0 = без награды");
      for (Map.Entry<String, Object> e : NetherBoss.DEFAULTS.entrySet()) DEF.put(e.getKey(), e.getValue());
      CM.putAll(NetherBoss.COMMENTS);

      m("prefix", "&5[Распад] ");
      m("title", "&5&lРАСПАД");
      m("portal-open", "&7Портал открыт: &f{x} {y} {z}");
      m("ended", "&cИвент окончен");
      m("announce-start", "&5[Распад] &7До начала ивента: &e{time}");
      m("announce-end", "&5[Распад] &7До конца ивента: &e{time}");
      m("countdown-bar", "&5Распад &7| старт через &e{time}");
      m("running-bar", "&5Распад &7| осталось &e{time}");
      m("enter-title", "&5Распад");
      m("enter-sub", "&7Сверху мир, снизу PvP и босс");
      m("boss-name", "&4&lСтраж Распада\\n&c❤ {hp}&7/&c{maxhp}");
      m("boss-rage", "&4&lСтраж Распада впал в ярость!");
      m("boss-dead", "&4&lСтраж Распада повержен!");
      m("boss-top", "\\n&e{place}. &f{player} &7урон {damage} &6+{reward}");
      m("boss-kill", "\\n&7Добил: &f{player} &6+{reward}");
      m("timeout", "&5[Распад] &eВремя вышло, босс не побеждён!");
      m("mob-coins", "&6+{coins} монет");
      m("pvp-off", "&aНаверху PvP выключено");
      m("cmd-usage", "&c/event decay start [now] | stop | time <сек> | reload | timer | frame | unframe | set | clearmobs | loot");
      m("cmd-player-only", "&cЭта команда только для игрока");
      m("cmd-already", "&cУже идёт");
      m("cmd-no-frame", "&cНет рамки портала");
      m("cmd-no-points", "&cЗадай точки top, boss и exit");
      m("cmd-exit-world", "&cТочка exit должна быть в другом мире");
      m("cmd-started", "&aЗапущен");
      m("cmd-countdown", "&aЗапуск через {time}");
      m("cmd-countdown-cancel", "&eОтсчёт до старта отменён");
      m("cmd-stopped", "&eОстановлен");
      m("cmd-not-running", "&cИвент не запущен и не ожидает старта");
      m("cmd-time-usage", "&c/event decay time <сек>");
      m("cmd-time-running", "&aДо конца ивента: {time}");
      m("cmd-time-waiting", "&aДо старта ивента: {time}");
      m("cmd-time-none", "&cНет ни идущего ивента, ни запланированного старта");
      m("cmd-reloaded", "&adecay.yml перезагружен");
      m("cmd-saved", "&aСохранено: {what}");
      m("cmd-set-usage", "&c/event decay set top|boss|exit|split|mob");
      m("cmd-mobs-cleared", "&aТочки мобов очищены");
      m("cmd-unframe-running", "&cСначала останови ивент");
      m("settings-saved", "&aНастройки сохранены");
      m("settings-nan", "&cНе число: {name}");
      m("frame-select", "&cСначала выдели область: /event pos1 и /event pos2");
      m("frame-hand", "&cВозьми в руку блок для рамки");
      m("frame-flat", "&cОбласть должна быть плоской стеной (толщина 1 блок)");
      m("frame-size", "&cРазмер: минимум 3x4, максимум 900 блоков");
      m("frame-exists", "&cСначала убери старую рамку: /event decay unframe");
      m("frame-built", "&aРамка построена. Портал заработает во время ивента");
      m("frame-none", "&cРамки нет");
      m("frame-noworld", "&cМир рамки не загружен");
      m("frame-removed", "&aРамка убрана");
      CM.put("messages", "=== СООБЩЕНИЯ ===\nВсе тексты ивента. Цвета через &, подстановки в {скобках}; \\n = новая строка.");
   }

   Decay(EventsPlugin pl) {
      this.pl = pl;
      this.c = new Config(new File(pl.getDataFolder(), "decay.yml"), Config.YAML);
      fillDefaults();
      save();
      customOk = NetherBoss.register(pl);
      schedule();
      film(false); // на случай, если сервер упал во время ивента
   }

   private void fillDefaults() {
      for (Map.Entry<String, Object> e : DEF.entrySet()) if (!c.exists(e.getKey())) c.set(e.getKey(), e.getValue());
      for (Map.Entry<String, String> e : MSG.entrySet()) if (!c.exists("messages." + e.getKey())) c.set("messages." + e.getKey(), e.getValue());
   }

   /** Сохраняет decay.yml и возвращает в него комментарии (сам Config комментарии не хранит). */
   private void save() {
      c.save();
      try {
         annotate(new File(pl.getDataFolder(), "decay.yml"), CM);
      } catch (Exception ex) {
         pl.getLogger().warning("Не удалось добавить комментарии в decay.yml: " + ex);
      }
   }

   private static final Pattern KEY = Pattern.compile("^(\\s*)([A-Za-z0-9_\\-]+):(\\s.*)?$");

   /** Вставляет комментарии над ключами. Ключ = путь через точку (например boss-skills.spin.enabled). */
   static void annotate(File f, Map<String, String> comments) throws java.io.IOException {
      List<String> out = new ArrayList<>();
      String head = comments.get("#header");
      if (head != null) {
         for (String s : head.split("\n")) out.add("# " + s);
         out.add("");
      }
      List<String> keys = new ArrayList<>();
      List<Integer> inds = new ArrayList<>();
      for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
         String t = line.strip();
         if (t.isEmpty() || t.startsWith("#")) continue;
         Matcher mt = KEY.matcher(line);
         if (mt.matches()) {
            int ind = mt.group(1).length();
            while (!inds.isEmpty() && inds.get(inds.size() - 1) >= ind) {
               inds.remove(inds.size() - 1);
               keys.remove(keys.size() - 1);
            }
            keys.add(mt.group(2));
            inds.add(ind);
            String cm = comments.get(String.join(".", keys));
            if (cm != null) {
               if (cm.startsWith("===") && !out.isEmpty() && !out.get(out.size() - 1).isEmpty()) out.add("");
               String pad = " ".repeat(ind);
               for (String s : cm.split("\n")) out.add(pad + "# " + s);
            }
         }
         out.add(line);
      }
      Files.write(f.toPath(), out, StandardCharsets.UTF_8);
   }

   // ---------- сообщения и время ----------
   private static String col(String s) { return s.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1"); }

   private String msg(String key, Object... kv) {
      String s = c.getString("messages." + key, MSG.getOrDefault(key, key)).replace("\\n", "\n");
      for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
      return col(s);
   }

   /** Время по формату из time-format. */
   String fmt(long sec) {
      if (sec < 0) sec = 0;
      String f = c.getString("time-format", "mm:ss");
      if (f.equalsIgnoreCase("auto") || f.isEmpty()) return ActiveEvent.fmt(sec);
      boolean hours = f.contains("H");
      long h = sec / 3600, mi = hours ? sec % 3600 / 60 : sec / 60, s = sec % 60;
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < f.length(); ) {
         if (f.startsWith("HH", i)) { b.append(String.format("%02d", h)); i += 2; }
         else if (f.startsWith("H", i)) { b.append(h); i++; }
         else if (f.startsWith("mm", i)) { b.append(String.format("%02d", mi)); i += 2; }
         else if (f.startsWith("m", i)) { b.append(mi); i++; }
         else if (f.startsWith("ss", i)) { b.append(String.format("%02d", s)); i += 2; }
         else if (f.startsWith("s", i)) { b.append(s); i++; }
         else b.append(f.charAt(i++));
      }
      return b.toString();
   }

   private static long secLeft(long at, long now) { return Math.max(0, (at - now + 999) / 1000); }

   /** Объявление в чат при пересечении отметок из announce-times. */
   private void announce(long left, String key) {
      for (int t : c.getIntegerList("announce-times")) {
         if (t > 0 && left <= t && lastLeft > t) pl.getServer().broadcastMessage(msg(key, "time", fmt(left)));
      }
      lastLeft = left;
   }

   /** Планирует следующий автозапуск по таймеру (или отключает его). */
   private void schedule() {
      if (manualWait) return;
      int mn = c.getInt("interval-min", 0);
      if (c.getBoolean("timer-enabled", true) && mn > 0) {
         startAt = System.currentTimeMillis() + mn * 60000L;
         lastLeft = mn * 60L;
      } else {
         startAt = 0;
      }
   }

   private void cancelWait() {
      startAt = 0;
      manualWait = false;
      clearBars();
      schedule();
   }

   // ---------- полоска и надпись времени ----------
   private BossBarColor barColor() {
      try {
         return BossBarColor.valueOf(c.getString("bossbar-color", "PURPLE").toUpperCase());
      } catch (Exception e) {
         return BossBarColor.PURPLE;
      }
   }

   private void showTime(Collection<Player> who, String text, double pct) {
      boolean bb = c.getBoolean("show-bossbar", true), ab = c.getBoolean("show-actionbar", true);
      float len = (float) Math.max(0, Math.min(100, pct));
      Set<UUID> keep = new HashSet<>();
      for (Player p : new ArrayList<>(who)) {
         if (!p.isOnline()) continue;
         keep.add(p.getUniqueId());
         if (ab) p.sendActionBar(text);
         if (!bb) continue;
         DummyBossBar bar = bars.get(p.getUniqueId());
         if (bar == null) {
            bar = new DummyBossBar.Builder(p).text(text).length(len).color(barColor()).build();
            p.createBossBar(bar);
            bars.put(p.getUniqueId(), bar);
         } else {
            bar.setText(text);
            bar.setLength(len);
         }
      }
      for (Iterator<Map.Entry<UUID, DummyBossBar>> it = bars.entrySet().iterator(); it.hasNext(); ) {
         Map.Entry<UUID, DummyBossBar> e = it.next();
         if (bb && keep.contains(e.getKey())) continue;
         try {
            Player bp = e.getValue().getPlayer();
            if (bp != null && bp.isOnline()) bp.removeBossBar(e.getValue().getBossBarId());
         } catch (Throwable ignored) {
         }
         it.remove();
      }
   }

   private void clearBars() {
      if (!bars.isEmpty()) showTime(Collections.emptyList(), "", 0);
   }

   // ---------- координаты и рамка ----------
   private String pos(Player p) {
      return p.getLevel().getName() + ";" + p.x + ";" + p.y + ";" + p.z + ";" + p.yaw + ";" + p.pitch;
   }

   private Location loc(String key) {
      String[] a = c.getString(key, "").split(";");
      if (a.length < 6) return null;
      pl.getServer().loadLevel(a[0]);
      Level l = pl.getServer().getLevelByName(a[0]);
      if (l == null) return null;
      return new Location(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5]), l);
   }

   private Level arena() {
      Location l = loc("top");
      return l == null ? null : l.getLevel();
   }

   private int[] box() {
      List<Integer> b = c.getIntegerList("frame.box");
      return b.size() == 6 ? b.stream().mapToInt(Integer::intValue).toArray() : null;
   }

   private boolean inFrame(Level l, double x, double y, double z) {
      int[] b = box();
      return b != null && l.getName().equals(c.getString("frame.world")) && x >= b[0] && x < b[3] + 1 && y >= b[1] && y < b[4] + 1 && z >= b[2] && z < b[5] + 1;
   }

   private String buildFrame(Player p) {
      EventsPlugin.Sel s = pl.sels.get(p.getName());
      if (s == null || s.a == null || s.b == null) return msg("frame-select");
      Item hand = p.getInventory().getItemInHand();
      Block mat = hand.getBlock();
      if (hand.isNull() || mat == null || mat.getId() == 0) return msg("frame-hand");
      int[] b = new int[6];
      for (int i = 0; i < 3; i++) { b[i] = Math.min(s.a[i], s.b[i]); b[i + 3] = Math.max(s.a[i], s.b[i]); }
      boolean flatX = b[0] == b[3], flatZ = b[2] == b[5];
      if (flatX == flatZ) return msg("frame-flat");
      if (b[4] - b[1] < 3 || (flatX ? b[5] - b[2] : b[3] - b[0]) < 2 || (long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1) > 900) return msg("frame-size");
      if (box() != null) return msg("frame-exists");
      Level l = p.getLevel();
      List<String> old = new ArrayList<>();
      for (int x = b[0]; x <= b[3]; x++)
         for (int y = b[1]; y <= b[4]; y++)
            for (int z = b[2]; z <= b[5]; z++) {
               old.add(x + "," + y + "," + z + "," + l.getBlockIdAt(x, y, z) + "," + l.getBlockDataAt(x, y, z));
               boolean edge = y == b[1] || y == b[4] || (flatX ? z == b[2] || z == b[5] : x == b[0] || x == b[3]);
               l.setBlock(new Vector3(x, y, z), edge ? Block.get(mat.getId(), mat.getDamage()) : Block.get(0), true, false);
            }
      c.set("frame.world", l.getName());
      c.set("frame.box", Arrays.asList(b[0], b[1], b[2], b[3], b[4], b[5]));
      c.set("frame.old", old);
      save();
      return msg("frame-built");
   }

   private String removeFrame() {
      if (box() == null) return msg("frame-none");
      pl.getServer().loadLevel(c.getString("frame.world"));
      Level l = pl.getServer().getLevelByName(c.getString("frame.world"));
      if (l == null) return msg("frame-noworld");
      for (String s : c.getStringList("frame.old")) {
         String[] a = s.split(",");
         l.setBlock(new Vector3(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])), Block.get(Integer.parseInt(a[3]), Integer.parseInt(a[4])), true, false);
      }
      c.set("frame.box", new ArrayList<Integer>());
      c.set("frame.old", new ArrayList<String>());
      save();
      return msg("frame-removed");
   }

   /** адская плёнка внутри рамки: on = поставить, иначе убрать */
   private void film(boolean on) {
      int[] b = box();
      if (b == null) return;
      pl.getServer().loadLevel(c.getString("frame.world"));
      Level l = pl.getServer().getLevelByName(c.getString("frame.world"));
      if (l == null) return;
      boolean flatX = b[0] == b[3];
      for (int x = flatX ? b[0] : b[0] + 1; x <= (flatX ? b[3] : b[3] - 1); x++)
         for (int y = b[1] + 1; y < b[4]; y++)
            for (int z = flatX ? b[2] + 1 : b[2]; z <= (flatX ? b[5] - 1 : b[5]); z++) {
               int id = l.getBlockIdAt(x, y, z);
               if (on ? id != 90 : id == 90) l.setBlock(new Vector3(x, y, z), on ? Block.get(90, flatX ? 2 : 1) : Block.get(0), true, false);
            }
   }

   @EventHandler
   public void onPortalEnter(cn.nukkit.event.entity.EntityPortalEnterEvent e) {
      Entity en = e.getEntity();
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

   // ---------- запуск / стоп ----------
   /** Проверка, что ивент настроен. null = всё готово, иначе текст ошибки. */
   private String check() {
      if (running) return msg("cmd-already");
      if (box() == null) return msg("cmd-no-frame");
      if (loc("top") == null || loc("exit") == null || loc("boss") == null) return msg("cmd-no-points");
      if (loc("exit").getLevel() == arena()) return msg("cmd-exit-world");
      return null;
   }

   /** Немедленный запуск (без отсчёта). null = запущен, иначе текст ошибки. */
   String start() {
      String err = check();
      if (err != null) return err;
      begin();
      return null;
   }

   private void begin() {
      running = true;
      startAt = 0;
      manualWait = false;
      clearBars();
      film(true);
      bossDead = false;
      bossEnraged = false;
      bossHp = c.getInt("boss-hp");
      dmg.clear();
      names.clear();
      runTotal = Math.max(1, c.getInt("duration-sec"));
      endAt = System.currentTimeMillis() + runTotal * 1000L;
      lastLeft = runTotal;
      nextMobs = 0;
      int[] b = box();
      Notify.all(pl, msg("title"), msg("portal-open", "x", b[0], "y", b[1], "z", b[2]));
   }

   /** Остановка: конец ивента без наград за время (или отмена отсчёта до старта). */
   void stop() {
      if (running) finish(false);
      else if (startAt > 0 && manualWait) cancelWait();
   }

   /**
    * Конец ивента. timeout = вышло время: если босс жив, делим часть фонда по урону.
    * Всегда: игроки возвращаются на выход, босс и мобы убираются, портал закрывается.
    */
   private void finish(boolean timeout) {
      if (!running) return;
      running = false;
      film(false);
      if (timeout && !bossDead) {
         pl.getServer().broadcastMessage(msg("timeout"));
         int pct = c.getInt("timeout-pool-percent", 50);
         if (pct > 0 && !dmg.isEmpty()) payout(c.getInt("damage-pool") * pct / 100.0, "", null);
      }
      clearBars();
      Location exit = loc("exit");
      Level a = arena();
      if (a != null && exit != null) for (Player p : new ArrayList<>(a.getPlayers().values())) p.teleport(exit);
      for (Entity e : mobList) if (!e.closed) e.close();
      mobList.clear();
      mobs.clear();
      if (boss != null && !boss.closed && !bossDead) boss.close();
      boss = null;
      dmg.clear();
      names.clear();
      schedule();
      Notify.all(pl, msg("title"), msg("ended"));
   }

   /** вызывается каждые 10 тиков */
   void tick() {
      long now = System.currentTimeMillis();
      ticks++;
      if (!running) {
         if (startAt <= 0) { clearBars(); return; }
         long left = secLeft(startAt, now);
         announce(left, "announce-start");
         int cd = c.getInt("countdown-before-sec", 10);
         if (cd > 0 && left <= cd) showTime(pl.getServer().getOnlinePlayers().values(), msg("countdown-bar", "time", fmt(left)), 100.0 * left / cd);
         else clearBars();
         if (now >= startAt) {
            startAt = 0;
            manualWait = false;
            String err = start();
            if (err != null) {
               pl.getLogger().warning("Распад: " + err.replaceAll("§.", ""));
               schedule();
            }
         }
         return;
      }
      if (now >= endAt) { finish(true); return; }
      long left = secLeft(endAt, now);
      announce(left, "announce-end");
      Level a = arena();
      boolean all = c.getString("show-scope", "arena").equalsIgnoreCase("all");
      Collection<Player> viewers = all ? pl.getServer().getOnlinePlayers().values() : a == null ? Collections.<Player>emptyList() : a.getPlayers().values();
      showTime(viewers, msg("running-bar", "time", fmt(left)), 100.0 * left / Math.max(1, runTotal));
      int[] b = box();
      Level fl = pl.getServer().getLevelByName(c.getString("frame.world"));
      Location top = loc("top");
      if (fl != null && b != null) {
         film(true);
         if (top != null) for (Player p : new ArrayList<>(fl.getPlayers().values()))
            if (inFrame(fl, p.x, p.y, p.z)) {
               p.teleport(top);
               p.sendTitle(msg("enter-title"), msg("enter-sub"));
            }
      }
      if (a == null || a.getPlayers().isEmpty()) return;
      mobList.removeIf(e -> e.closed || !e.isAlive());
      if (now >= nextMobs) {
         nextMobs = now + c.getInt("mob-respawn-sec") * 1000L;
         List<String> spots = c.getStringList("mob-points");
         for (int i = mobList.size(); i < c.getInt("mob-count") && !spots.isEmpty(); i++) {
            c.set("tmp", spots.get(new Random().nextInt(spots.size())));
            Location s = loc("tmp");
            c.remove("tmp");
            Entity e = s == null ? null : Entity.createEntity(c.getString("mob-type"), s);
            if (e == null) break;
            prepare(e, c.getInt("mob-hp"));
            mobs.add(e.getId());
            mobList.add(e);
         }
      }
      if (!bossDead) {
         if (boss == null || boss.closed) spawnBoss();
         if (boss != null && !boss.closed) {
            bossHp = boss.getHealth();
            if (boss instanceof NetherBoss nb) bossEnraged = nb.enraged;
            boss.setNameTag(msg("boss-name", "hp", (int) Math.ceil(bossHp), "maxhp", c.getInt("boss-hp")));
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
      Location s = loc("boss");
      if (s == null || !s.getLevel().isChunkLoaded(s.getFloorX() >> 4, s.getFloorZ() >> 4)) return;
      String type = c.getString("boss-type");
      if (type.equalsIgnoreCase("custom") && customOk) {
         NetherBoss nb = new NetherBoss(s.getChunk(), Entity.getDefaultNBT(s));
         nb.damage = c.getInt("boss-damage");
         nb.cfg = c;
         nb.enraged = bossEnraged;
         nb.onRage = () -> {
            bossEnraged = true;
            pl.getServer().broadcastMessage(msg("boss-rage"));
         };
         boss = nb;
      } else {
         boss = Entity.createEntity(type.equalsIgnoreCase("custom") ? "WitherSkeleton" : type, s);
      }
      if (boss == null) return;
      float hp = bossHp;
      prepare(boss, c.getInt("boss-hp"));
      boss.setHealth(hp);
      boss.setNameTagVisible(true);
      boss.setNameTagAlwaysVisible(true);
   }

   // ---------- награды ----------
   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBossDamage(EntityDamageByEntityEvent e) {
      if (!running || e.getEntity() != boss || !(e.getDamager() instanceof Player p)) return;
      double real = Math.min(e.getFinalDamage(), e.getEntity().getHealth());
      if (real <= 0) return;
      dmg.merge(p.getUniqueId(), real, Double::sum);
      names.put(p.getUniqueId(), p.getName());
   }

   /** Делит pool между игроками по урону, пишет топ-3 в чат. killer != null = ещё и награда за добивание. */
   private void payout(double pool, String header, Player killer) {
      boolean don = c.getBoolean("don-currency");
      double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
      List<Map.Entry<UUID, Double>> top = new ArrayList<>(dmg.entrySet());
      top.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
      StringBuilder out = new StringBuilder(header);
      int place = 0;
      for (Map.Entry<UUID, Double> en : top) {
         long reward = total > 0 ? (long) (pool * en.getValue() / total) : 0;
         Eco.add(pl, en.getKey(), names.get(en.getKey()), don, reward, "decay boss damage");
         if (++place <= 3)
            out.append(msg("boss-top", "place", place, "player", names.get(en.getKey()), "damage", en.getValue().intValue(), "reward", reward));
      }
      if (killer != null && Eco.add(pl, killer.getUniqueId(), killer.getName(), don, c.getInt("kill-reward"), "decay boss kill"))
         out.append(msg("boss-kill", "player", killer.getName(), "reward", c.getInt("kill-reward")));
      pl.getServer().broadcastMessage(header.isEmpty() ? out.toString().stripLeading() : out.toString());
   }

   @EventHandler
   public void onDeath(EntityDeathEvent e) {
      Entity en = e.getEntity();
      boolean don = c.getBoolean("don-currency");
      Player killer = en.getLastDamageCause() instanceof EntityDamageByEntityEvent d && d.getDamager() instanceof Player p ? p : null;
      if (mobs.remove(en.getId())) {
         e.setDrops(new Item[0]);
         if (killer == null) return;
         long coins = c.getInt("mob-coins");
         if (Eco.add(pl, killer.getUniqueId(), killer.getName(), don, coins, "decay mob")) killer.sendTip(msg("mob-coins", "coins", coins));
         drop(en, "mob-loot", c.getInt("mob-item-chance"));
      } else if (running && en == boss && !bossDead) {
         bossDead = true;
         e.setDrops(new Item[0]);
         drop(en, "boss-loot", 100);
         payout(c.getInt("damage-pool"), msg("boss-dead"), killer);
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

   // ---------- защита ----------
   @EventHandler(priority = EventPriority.LOW)
   public void onPvp(EntityDamageByEntityEvent e) {
      if (!(e.getEntity() instanceof Player v) || !(e.getDamager() instanceof Player d)) return;
      Level a = arena();
      int split = c.getInt("split-y");
      if (a != null && v.getLevel() == a && (v.y >= split || d.y >= split)) {
         e.setCancelled();
         d.sendTip(msg("pvp-off"));
      }
   }

   private boolean locked(Player p, Block b) {
      if (p.hasPermission("events.admin")) return false;
      return inFrame(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()) || c.getBoolean("protect-arena") && b.getLevel() == arena();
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
            Location exit = loc("exit");
            if (!running && p.isOnline() && exit != null && p.getLevel() == arena() && !p.hasPermission("events.admin")) p.teleport(exit);
         }
      }, 40);
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent e) {
      Location exit = loc("exit");
      if (exit != null && e.getRespawnPosition().getLevel() == arena()) e.setRespawnPosition(exit);
   }

   // ---------- команды ----------
   private String startCmd(boolean now) {
      String err = check();
      if (err != null) return err;
      int cd = now ? 0 : c.getInt("countdown-before-sec", 10);
      if (cd <= 0) {
         begin();
         return msg("cmd-started");
      }
      startAt = System.currentTimeMillis() + cd * 1000L;
      manualWait = true;
      lastLeft = cd;
      return msg("cmd-countdown", "time", fmt(cd));
   }

   private String stopCmd() {
      if (running) { finish(false); return msg("cmd-stopped"); }
      if (startAt > 0) {
         boolean wasManual = manualWait;
         manualWait = false;
         cancelWait();
         return wasManual ? msg("cmd-countdown-cancel") : msg("cmd-stopped");
      }
      return msg("cmd-not-running");
   }

   /** /event decay time <сек>: изменить оставшееся время (до конца ивента или до старта) */
   private String timeCmd(String arg) {
      long sec;
      try {
         sec = Long.parseLong(arg.trim());
      } catch (Exception ex) {
         return msg("cmd-time-usage");
      }
      if (sec < 0 || sec > 7 * 86400L) return msg("cmd-time-usage");
      long now = System.currentTimeMillis();
      if (running) {
         endAt = now + sec * 1000L;
         runTotal = Math.max(runTotal, sec);
         lastLeft = sec;
         return msg("cmd-time-running", "time", fmt(sec));
      }
      if (startAt > 0) {
         startAt = now + sec * 1000L;
         lastLeft = sec;
         return msg("cmd-time-waiting", "time", fmt(sec));
      }
      return msg("cmd-time-none");
   }

   private String reload() {
      c.reload();
      fillDefaults();
      save();
      if (!running) schedule();
      return msg("cmd-reloaded");
   }

   void command(CommandSender s, String[] a) {
      Player p = s instanceof Player ? (Player) s : null;
      String sub = a.length > 1 ? a[1].toLowerCase() : "menu";
      String arg = a.length > 2 ? a[2].toLowerCase() : "";
      String msg = null;
      switch (sub) {
         case "start" -> msg = startCmd(arg.equals("now"));
         case "stop" -> msg = stopCmd();
         case "time" -> msg = timeCmd(arg);
         case "reload" -> msg = reload();
         case "clearmobs" -> {
            c.set("mob-points", new ArrayList<String>());
            save();
            msg = msg("cmd-mobs-cleared");
         }
         case "frame", "unframe", "set", "loot", "timer", "menu" -> {
            if (p == null) msg = msg("cmd-player-only");
            else msg = playerCmd(p, sub, arg);
         }
         default -> msg = p == null ? msg("cmd-usage") : playerCmd(p, "menu", "");
      }
      if (msg != null) s.sendMessage(msg("prefix") + msg);
   }

   private String playerCmd(Player p, String sub, String arg) {
      switch (sub) {
         case "frame": return buildFrame(p);
         case "unframe": return running ? msg("cmd-unframe-running") : removeFrame();
         case "set":
            if (arg.equals("top") || arg.equals("boss") || arg.equals("exit")) c.set(arg, pos(p));
            else if (arg.equals("split")) c.set("split-y", p.getFloorY());
            else if (arg.equals("mob")) { List<String> l = c.getStringList("mob-points"); l.add(pos(p)); c.set("mob-points", l); }
            else return msg("cmd-set-usage");
            save();
            return msg("cmd-saved", "what", arg);
         case "loot":
            loot(p, arg.equals("boss") ? "boss-loot" : "mob-loot");
            return null;
         case "timer":
            timerSettings(p);
            return null;
         default:
            menu(p);
            return null;
      }
   }

   private void loot(Player p, String key) {
      List<Item> pre = new ArrayList<>();
      for (String s : c.getStringList(key)) {
         String[] a = s.split(":", 4);
         Item it = Item.get(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
         if (a.length > 3 && !a[3].isEmpty()) it.setCompoundTag(Base64.getDecoder().decode(a[3]));
         pre.add(it);
      }
      LootEditor.open(pl, p, "§5Лут: клади предметы", pre, (pp, items) -> {
         List<String> out = new ArrayList<>();
         for (Object o : (List<?>) items) {
            Item it = (Item) o;
            byte[] tag = it.getCompoundTag();
            out.add(it.getId() + ":" + it.getDamage() + ":" + it.getCount() + ":" + (tag == null ? "" : Base64.getEncoder().encodeToString(tag)));
         }
         c.set(key, out);
         save();
         ((Player) pp).sendMessage("§aСохранено предметов: " + out.size());
      });
   }

   void menu(Player p) {
      String[][] items = {
         {running ? "§cОстановить" : "§aЗапустить", running ? "stop" : "start", ""},
         {"Построить рамку (блок в руке)", "frame", ""}, {"Убрать рамку", "unframe", ""},
         {"Точка входа (верх) здесь", "set", "top"}, {"Точка босса здесь", "set", "boss"}, {"Точка выхода здесь", "set", "exit"},
         {"Граница PvP = моя высота", "set", "split"}, {"Добавить точку мобов", "set", "mob"}, {"Очистить точки мобов", "clearmobs", ""},
         {"Лут мобов", "loot", "mob"}, {"Лут босса", "loot", "boss"}, {"Настройки", "settings", ""},
         {"Таймер и время", "timer", ""}, {"Перезагрузить decay.yml", "reload", ""}};
      List<String> b = new ArrayList<>();
      for (String[] i : items) b.add(i[0]);
      pl.gui.menu(p, "§5Распад", "Выделение рамки: /event pos1, /event pos2", b, i -> {
         if (items[i][1].equals("settings")) settings(p);
         else command(p, new String[]{"decay", items[i][1], items[i][2]});
      });
   }

   private void settings(Player p) {
      String[][] f = {{"interval-min", "Автозапуск каждые N минут (0 = выкл)"}, {"duration-sec", "Длительность, сек"},
         {"mob-type", "Моб сверху (Blaze, Zombie...)"}, {"mob-count", "Сколько мобов"}, {"mob-hp", "HP моба"}, {"mob-respawn-sec", "Доспавн мобов, сек"},
         {"mob-coins", "Монеты за моба"}, {"mob-item-chance", "Шанс предмета с моба, %"},
         {"boss-type", "Босс: custom или имя моба"}, {"boss-hp", "HP босса"}, {"boss-damage", "Урон своего босса"},
         {"kill-reward", "Награда за добивание"}, {"damage-pool", "Фонд за урон (делится по урону)"}};
      List<Element> els = new ArrayList<>();
      for (String[] x : f) els.add(new ElementInput(x[1], "", c.getString(x[0])));
      pl.gui.custom(p, "Настройки Распада", els, r -> {
         for (int i = 0; i < f.length; i++) {
            String v = r.getInputResponse(i).trim();
            if (f[i][0].endsWith("type")) { if (!v.isEmpty()) c.set(f[i][0], v); continue; }
            try { c.set(f[i][0], Math.max(0, Integer.parseInt(v))); } catch (Exception ex) { p.sendMessage(msg("settings-nan", "name", f[i][1])); }
         }
         save();
         if (!running) schedule();
         p.sendMessage(msg("settings-saved"));
      });
   }

   /** Форма: таймер, объявления, показ времени. */
   private void timerSettings(Player p) {
      List<Element> els = new ArrayList<>();
      els.add(new ElementToggle("Таймер автозапуска включён", c.getBoolean("timer-enabled", true)));
      els.add(new ElementToggle("Полоска босса со временем", c.getBoolean("show-bossbar", true)));
      els.add(new ElementToggle("Время над хотбаром", c.getBoolean("show-actionbar", true)));
      els.add(new ElementInput("Интервал автозапуска, мин (0 = нет)", "", c.getString("interval-min")));
      els.add(new ElementInput("Длительность ивента, сек", "", c.getString("duration-sec")));
      els.add(new ElementInput("Отсчёт до старта, сек", "", c.getString("countdown-before-sec")));
      StringBuilder at = new StringBuilder();
      for (int t : c.getIntegerList("announce-times")) at.append(at.length() > 0 ? ", " : "").append(t);
      els.add(new ElementInput("Объявления в чат, сек через запятую", "300, 60, 30, 10, 5", at.toString()));
      els.add(new ElementInput("Формат времени (HH:mm:ss, mm:ss, auto)", "mm:ss", c.getString("time-format", "mm:ss")));
      pl.gui.custom(p, "Таймер Распада", els, r -> {
         c.set("timer-enabled", r.getToggleResponse(0));
         c.set("show-bossbar", r.getToggleResponse(1));
         c.set("show-actionbar", r.getToggleResponse(2));
         String[][] nums = {{"interval-min", "Интервал автозапуска"}, {"duration-sec", "Длительность"}, {"countdown-before-sec", "Отсчёт до старта"}};
         for (int i = 0; i < nums.length; i++) {
            try { c.set(nums[i][0], Math.max(0, Integer.parseInt(r.getInputResponse(3 + i).trim()))); }
            catch (Exception ex) { p.sendMessage(msg("settings-nan", "name", nums[i][1])); }
         }
         List<Integer> times = new ArrayList<>();
         for (String s : r.getInputResponse(6).split("[,; ]+")) {
            try { int v = Integer.parseInt(s.trim()); if (v > 0) times.add(v); } catch (Exception ignored) { }
         }
         times.sort(Collections.reverseOrder());
         c.set("announce-times", times);
         String fm = r.getInputResponse(7).trim();
         if (!fm.isEmpty()) c.set("time-format", fm);
         save();
         if (!running) schedule();
         p.sendMessage(msg("settings-saved"));
      });
   }
}
