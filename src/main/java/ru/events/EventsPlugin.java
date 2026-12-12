package ru.events;

import cn.nukkit.event.block.BlockPistonEvent;
import cn.nukkit.event.inventory.InventoryMoveItemEvent;
import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.impl.BlockEntityChest;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.inventory.InventoryCloseEvent;
import cn.nukkit.event.inventory.InventoryOpenEvent;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerInteractEvent.Action;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.scheduler.Task;
import java.io.File;
import java.net.URLEncoder;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EventsPlugin extends PluginBase implements Listener {
   static final String P = "§6[Event] §f";
   static final String WAND_NAME = "§6Event Wand";
   public final Map<String, ActiveEvent> active = new HashMap<>();
   public final Map<String, EventData> events = new LinkedHashMap<>();
   public final Map<String, String> picking = new HashMap<>();
   public final Map<Long, MobDef> mobIndex = new HashMap<>();
   final Map<String, EventsPlugin.Sel> sels = new HashMap<>();
   private final Map<String, Long> raidNext = new HashMap<>();
   private final Map<String, Long> raidWarn = new HashMap<>();
   private final Map<String, Long> useDebounce = new HashMap<>();
   private int instanceCounter = 0;
   public Gui gui;
   public TempBlocks temp;
   public Player bypass;
   private String lastMinute = "";

   Decay decay;
   Regen regen;
   AutoSpawn auto;
   final Hud hud = new Hud();

   public void onEnable() {
      FakeChest.init(this);
      this.saveDefaultConfig();
      this.ensureHudConfig();

      for (String d : new String[]{"events", "structures", "backups"}) {
         new File(this.getDataFolder(), d).mkdirs();
      }

      this.temp = new TempBlocks(this);
      this.gui = new Gui(this);
      this.auto = new AutoSpawn(this);
      this.loadEvents();
      this.recoverBackups();
      this.getServer().getPluginManager().registerEvents(this, this);
      this.decay = new Decay(this);
      this.getServer().getPluginManager().registerEvents(this.decay, this);
      this.regen = new Regen(this);
      this.getServer().getPluginManager().registerEvents(this.regen, this);
      this.getServer().getScheduler().scheduleRepeatingTask(this, new Task() {
         public void onRun(int t) {
            try {
               EventsPlugin.this.regen.tickFast();
            } catch (Throwable ex) {
               EventsPlugin.this.getLogger().warning("Regen: " + ex);
            }
         }
      }, 1);
      this.getServer().getScheduler().scheduleRepeatingTask(this, new Task() {
         public void onRun(int t) {
            EventsPlugin.this.decay.tick();
         }
      }, 10);
      this.getServer().getScheduler().scheduleRepeatingTask(this, new Task() {
         public void onRun(int t) {
            EventsPlugin.this.tick();
         }
      }, 20);
      this.getServer().getScheduler().scheduleRepeatingTask(this, new Task() {
         public void onRun(int t) {
            try {
               EventsPlugin.this.hudTick();
            } catch (Throwable ex) {
               EventsPlugin.this.getLogger().warning("HUD: " + ex);
            }
         }
      }, 10);

      for (EventData d : this.events.values()) {
         if (d.raid && !d.eternal && d.running) {
            this.raidNext.put(d.name, System.currentTimeMillis() + 60000L);
         }
      }

      this.getServer().getScheduler().scheduleDelayedTask(this, new Task() {
         public void onRun(int t) {
            int n = EventsPlugin.this.temp.restoreAll();
            if (n > 0) {
               EventsPlugin.this.getLogger().info("Убрано временных блоков: " + n);
            }
         }
      }, 40);
      this.getServer().getScheduler().scheduleDelayedTask(this, new Task() {
         public void onRun(int t) {
            for (EventData d : new ArrayList<>(EventsPlugin.this.events.values())) {
               if (d.eternal && d.running && !EventsPlugin.this.hasInstances(d)) {
                  String err = EventsPlugin.this.start(d, d.delay);
                  if (err != null) {
                     EventsPlugin.this.getLogger().warning("[" + d.name + "] " + err);
                  }
               }
            }
         }
      }, 60);
   }

   public void onDisable() {
      if (this.decay != null) {
         this.decay.stop();
      }

      for (ActiveEvent ev : new ArrayList<>(this.active.values())) {
         ev.finish(true);
      }

      if (this.regen != null) {
         this.regen.stopAll();
      }

      LootEditor.cleanupAll();
      FakeChest.restoreAll(this);
      this.hud.hideAllExcept(java.util.Collections.<Player>emptyList());
   }

   private static String fid(String n) {
      try {
         return URLEncoder.encode(n, "UTF-8");
      } catch (Exception var2) {
         return n;
      }
   }

   public File eventFile(String n) {
      return new File(this.getDataFolder(), "events/" + fid(n) + ".yml");
   }

   public File structFile(String n) {
      return new File(this.getDataFolder(), "structures/" + fid(n) + ".evs");
   }

   public File backupFile(String n) {
      return new File(this.getDataFolder(), "backups/" + fid(n) + ".evs");
   }

   void loadEvents() {
      File[] fs = new File(this.getDataFolder(), "events").listFiles();
      if (fs != null) {
         for (File f : fs) {
            if (f.getName().endsWith(".yml")) {
               try {
                  EventData d = EventData.load(f);
                  if (d != null) {
                     this.events.put(d.name, d);
                  }
               } catch (Exception var7) {
                  this.getLogger().error("Ошибка загрузки " + f.getName(), var7);
               }
            }
         }
      }
   }

   void recoverBackups() {
      File[] fs = new File(this.getDataFolder(), "backups").listFiles();
      if (fs != null) {
         for (File f : fs) {
            Structure s = Structure.load(f);
            if (s != null) {
               Level lv = this.getLevel(s.world);
               if (lv != null) {
                  s.placeNow(lv, s.ox, s.oy, s.oz);
                  f.delete();
                  this.getLogger().info("Территория восстановлена после сбоя: " + f.getName());
               }
            }
         }
      }
   }

   public Level getLevel(String w) {
      if (w != null && !w.isEmpty()) {
         Level l = this.getServer().getLevelByName(w);
         if (l == null) {
            this.getServer().loadLevel(w);
            l = this.getServer().getLevelByName(w);
         }

         return l;
      } else {
         return null;
      }
   }

   public boolean isTempInUse(Level lv, int x, int y, int z) {
      for (ActiveEvent ev : this.active.values()) {
         if (ev.slotAtPos(lv, x, y, z) != null) {
            return true;
         }
      }

      return LootEditor.inUse(lv, x, y, z);
   }

   public boolean hasInstances(EventData d) {
      for (ActiveEvent ev : this.active.values()) {
         if (ev.d == d) {
            return true;
         }
      }

      return false;
   }

   public int countInstances(EventData d) {
      int n = 0;

      for (ActiveEvent ev : this.active.values()) {
         if (ev.d == d) {
            n++;
         }
      }

      return n;
   }

   public List<ActiveEvent> instances(EventData d) {
      List<ActiveEvent> list = new ArrayList<>();

      for (ActiveEvent ev : this.active.values()) {
         if (ev.d == d) {
            list.add(ev);
         }
      }

      return list;
   }

   public boolean isRunning(EventData d) {
      return this.hasInstances(d) || (d.eternal || d.raid) && d.running;
   }

   public void stopAll(EventData d) {
      if (this.regen != null) {
         this.regen.stop(d, true);
      }

      for (ActiveEvent ev : new ArrayList<>(this.active.values())) {
         if (ev.d == d) {
            ev.finish(false);
         }
      }

      if (d.eternal || d.raid) {
         d.running = false;
         d.save(this.eventFile(d.name));
      }

      this.raidNext.remove(d.name);
   }

   public void stopEvent(ActiveEvent ev) {
      this.stopAll(ev.d);
   }

   public Item makeKey(EventData d, int count) {
      Item it = Item.get(this.getConfig().getInt("key.item-id", 131), 0, Math.max(1, count));
      it.setNamedTag(new CompoundTag().putString("EvKey", d.keyId));
      it.setCustomName(this.getConfig().getString("key.name", "§6§lСекретный ключ"));
      it.setLore(new String[]{this.getConfig().getString("key.lore", "§7Открывает контейнеры в постройках")});
      return it;
   }

   public boolean isKey(Item it, EventData d) {
      return it != null && !it.isNull() && it.hasCompoundTag() && d.keyId.equals(it.getNamedTag().getString("EvKey"));
   }

   /** Добавляет блок hud: в config.yml текстом (чтобы не потерять комментарии), если его там ещё нет. */
   private void ensureHudConfig() {
      try {
         File f = new File(this.getDataFolder(), "config.yml");
         String cur = f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "";
         if (cur.matches("(?s).*(^|\\n)hud:.*")) {
            return;
         }
         java.io.InputStream in = this.getResource("hud_config.yml");
         if (in == null) {
            return;
         }
         String block = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
         in.close();
         if (!cur.isEmpty() && !cur.endsWith("\n")) {
            cur += "\n";
         }
         java.nio.file.Files.write(f.toPath(), (cur + block).getBytes(java.nio.charset.StandardCharsets.UTF_8));
         this.reloadConfig();
      } catch (Exception ex) {
         this.getLogger().warning("Не удалось добавить блок hud в config.yml: " + ex);
      }
   }

   private static String hudColor(String s) {
      return s == null ? "" : s.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
   }

   /** Цвет из config.yml для табло: «&a» -> «§a». */
   String hudCode(String path, String def) {
      return hudColor(this.getConfig().getString(path, def));
   }

   /** Строки табло для ивента: {заголовок, вторая строка} или null, если для этого состояния табло выключено. */
   String[] hudLines(ActiveEvent ev, String stateKey, String time) {
      cn.nukkit.utils.Config c = this.getConfig();
      time = "";
      String ep = "hud.events." + ev.d.name + ".";
      if (!c.getBoolean(ep + "enabled", true)) {
         return null;
      }
      String sp = "hud.states." + stateKey + ".";
      String own = ep + stateKey + ".";
      boolean show = c.exists(own + "show") ? c.getBoolean(own + "show", true) : c.getBoolean(sp + "show", true);
      if (!show) {
         return null;
      }
      String l1 = c.exists(own + "line1") ? c.getString(own + "line1", "") : c.getString(sp + "line1", "{title}");
      String l2 = c.exists(own + "line2") ? c.getString(own + "line2", "") : c.getString(sp + "line2", "§7{x} {y} {z}");
      String st = c.exists(ep + "status." + stateKey) ? c.getString(ep + "status." + stateKey, "") : c.getString("hud.status." + stateKey, defStatus(stateKey));
      String[] out = new String[]{l1, l2, st};
      // стандартный цвет названия (его плагин ставит сам при создании) не считается «своим»
      String raw = ev.d.title;
      boolean standard = !raw.contains("§") || raw.matches("§l§[d6b][^§]*");
      boolean chosen = !ev.d.hudColor.isEmpty() || !ev.d.hudRarityColor.isEmpty() || !ev.d.hudWords.isEmpty();
      if (chosen) {
         // цвета выбраны в настройках ивента: красим по словам, свои коды из названия не нужны
         String plain = raw.replaceAll("§.", "");
         String line = this.fill(out[0].replace("{title}", plain), ev, time).replaceAll("[§&][0-9a-fk-orA-FK-OR]", "").trim();
         String main = ev.d.hudColor.isEmpty() ? hudColor(this.titleColor(ev)).replace("§", "") : ev.d.hudColor;
         String rar = ev.d.hudRarityColor.isEmpty() ? hudColor(this.getConfig().getString("hud.rarity-color", "&6")).replace("§", "") : ev.d.hudRarityColor;
         out[0] = line.isEmpty() ? line : Hud.colorize(line, ev.d.hudWords, main, rar);
      } else if (standard) {
         String plain = raw.replaceAll("§.", "");
         String line = this.fill(out[0].replace("{title}", plain), ev, time).trim();
         out[0] = line.isEmpty() || line.contains("§") || line.contains("&") ? line : this.paint(line, this.titleColor(ev));
      }
      for (int i = 0; i < 3; i++) {
         out[i] = hudColor(this.fill(out[i], ev, time))
            .replace("{opened}", String.valueOf(ev.openedCount()))
            .replace("{total}", String.valueOf(ev.slotCount()))
            .replace("{left}", String.valueOf(ev.hudBlocksLeft()));
         out[i] = Hud.clean(out[i]);
      }
      // секунды дописываются к координатам на плашке: до открытия - до открытия, после - до конца ивента
      if (ev.state == ActiveEvent.State.COUNTDOWN) {
         out[1] += Hud.SECS + ActiveEvent.secondsTo(ev.openAt);
      } else {
         long end = ev.hudEndAt();
         if (end > 0L) {
            out[1] += Hud.LEFT + ActiveEvent.secondsTo(end);
         }
      }
      return out;
   }

   private static String defStatus(String k) {
      switch (k) {
         case "countdown":
            return "§eскоро откроется";
         case "open":
            return "§aоткрыт";
         case "raid":
            return "§cнужен ключ §7{opened}/{total}";
         case "raid-closing":
            return "§6скоро исчезнет";
         case "blocks":
            return "§f{left}§7/§f{total}";
         default:
            return "";
      }
   }

   private int hudFrame = 0;

   /** Цвета, из которых плагин сам выбирает цвет названия для каждого ивента. */
   private static final String[] AUTO_COLORS = {"&5", "&c", "&b", "&a", "&d", "&9", "&e", "&3", "&4", "&2"};
   private cn.nukkit.utils.Config hudColors;

   private String paint(String title, String color) {
      String rarity = hudColor(this.getConfig().getString("hud.rarity-color", "&6"));
      return hudColor(color) + title.replaceFirst("\\(([^()]*)\\)$", "§f(" + rarity + "$1§f)");
   }

   /**
    * Цвет названия ивента: из hud.events.<имя>.title-color, затем общий hud.title-color.
    * При «auto» новый ивент получает самый редко занятый цвет, выбор запоминается в hud_colors.yml.
    */
   private String titleColor(ActiveEvent ev) {
      String color = this.getConfig().getString("hud.events." + ev.d.name + ".title-color",
         this.getConfig().getString("hud.title-color", "auto"));
      if (!"auto".equalsIgnoreCase(color)) {
         return color;
      }
      if (this.hudColors == null) {
         this.hudColors = new cn.nukkit.utils.Config(new File(this.getDataFolder(), "hud_colors.yml"), cn.nukkit.utils.Config.YAML);
      }
      String key = ev.d.name.replace('.', '_');
      String saved = this.hudColors.getString(key, "");
      if (!saved.isEmpty()) {
         return saved;
      }
      java.util.Collection<Object> used = this.hudColors.getAll().values();
      String best = AUTO_COLORS[0];
      for (String c : AUTO_COLORS) {
         if (java.util.Collections.frequency(used, c) < java.util.Collections.frequency(used, best)) {
            best = c;
         }
      }
      this.hudColors.set(key, best);
      this.hudColors.save();
      return best;
   }

   /** Раз в секунду собирает табло для каждого игрока. */
   private void hudTick() {
      java.util.Collection<Player> online = this.getServer().getOnlinePlayers().values();
      if (!this.getConfig().getBoolean("hud.enabled", true)) {
         this.hud.hideAllExcept(java.util.Collections.<Player>emptyList());
         return;
      }
      // пак рисует две плашки (название, координаты) - блок всегда один, ближайший ивент
      int max = 1;
      boolean worldOnly = "world".equalsIgnoreCase(this.getConfig().getString("hud.audience", "all"));

      this.hudFrame++;
      List<ActiveEvent> evs = new ArrayList<>();
      java.util.Map<ActiveEvent, String[]> lines = new java.util.HashMap<>();
      for (ActiveEvent ev : new ArrayList<>(this.active.values())) {
         String[] l = ev.hudLinesNow();
         if (l != null) {
            evs.add(ev);
            lines.put(ev, l);
         }
      }
      List<Player> shown = new ArrayList<>();
      for (Player p : online) {
         if (!p.isOnline()) {
            continue;
         }
         List<String> out = new ArrayList<>();
         int n = 0;
         String[] dl = this.decay == null ? null : this.decay.hudFor(p);
         if (dl != null) {
            this.addHud(out, dl);
            n++;
         }
         List<ActiveEvent> mine = new ArrayList<>();
         for (ActiveEvent ev : evs) {
            if (!worldOnly || ev.level == p.getLevel()) {
               mine.add(ev);
            }
         }
         mine.sort((a, b) -> Double.compare(this.hudDist(p, a), this.hudDist(p, b)));
         for (ActiveEvent ev : mine) {
            if (n >= max) {
               break;
            }
            this.addHud(out, lines.get(ev));
            n++;
         }
         if (out.isEmpty()) {
            this.hud.hide(p);
         } else {
            this.hud.show(p, String.join("\n", out));
            shown.add(p);
         }
      }
      this.hud.hideAllExcept(shown);
   }

   /** Палитры для переливающегося заголовка (в т.ч. цвета Bedrock: §u аметист, §p золото, §s алмаз, §q изумруд, §m редстоун). */
   private static final Map<String, String[]> PALETTES = new HashMap<>();

   static {
      PALETTES.put("purple", new String[]{"§5", "§u", "§d", "§f", "§d", "§u"});
      PALETTES.put("gold", new String[]{"§6", "§p", "§g", "§e", "§g", "§p"});
      PALETTES.put("aqua", new String[]{"§3", "§s", "§b", "§f", "§b", "§s"});
      PALETTES.put("red", new String[]{"§4", "§m", "§c", "§6", "§c", "§m"});
      PALETTES.put("green", new String[]{"§2", "§q", "§a", "§f", "§a", "§q"});
   }

   /** Заголовок с градиентом по буквам (как «NEVERTIME»), с переливом раз в секунду. */
   private String gradientTitle(String title) {
      cn.nukkit.utils.Config c = this.getConfig();
      String plain = title.replaceAll("§[0-9a-zA-Z]", "").trim();
      if (plain.isEmpty() || !c.getBoolean("hud.title-gradient", true)) {
         return title;
      }
      if (c.getBoolean("hud.title-upper", true)) {
         plain = plain.toUpperCase();
      }
      String[] pal = PALETTES.getOrDefault(c.getString("hud.title-palette", "purple").toLowerCase(), PALETTES.get("purple"));
      int shift = c.getBoolean("hud.title-animate", true) ? this.hudFrame : 0;
      StringBuilder sb = new StringBuilder();
      int i = 0;
      for (int cp : plain.codePoints().toArray()) {
         if (cp == ' ') {
            sb.append(' ');
            continue;
         }
         sb.append(pal[Math.floorMod(i - shift, pal.length)]).append("§l").appendCodePoint(cp);
         i++;
      }
      return sb.toString();
   }

   /**
    * Блок табло в стиле «NeverTime»: одна тёмная панель (рисует пак RuppimHud),
    * сверху переливающееся название, ниже строки «подпись: значение».
    * hud.style: classic - старый вид (две строки: название и координаты).
    */
   private void addHud(List<String> out, String[] l) {
      if (l[0].isEmpty() && l[1].isEmpty()) {
         return;
      }
      if (!"classic".equalsIgnoreCase(this.getConfig().getString("hud.style", "panel"))) {
         // название и координаты X, Z; цвета берутся из config.yml, свои цвета в тексте не трогаются
         String title = l[0].trim();
         if (!title.isEmpty() && !title.contains("§")) {
            String color = this.getConfig().getString("hud.title-color", "auto");
            title = this.paint(title, "auto".equalsIgnoreCase(color) ? "&5" : color);
         }
         // старый вид «X: 1 Y: 2 Z: 3» превращается в «1, 3», любая другая строка line2 выводится как написана
         String line2 = l[1];
         String secs = "";
         int cut = line2.indexOf(Hud.SECS);
         boolean opened = cut < 0;
         if (opened) {
            cut = line2.indexOf(Hud.LEFT);
         }
         if (cut >= 0) {
            secs = line2.substring(cut + 1).trim();
            line2 = line2.substring(0, cut);
         }
         String coords = line2.replaceFirst("^(?:§.)*X: (?:§.)*(-?\\d+)\\s+(?:§.)*Y: (?:§.)*(-?\\d+)\\s+(?:§.)*Z: (?:§.)*(-?\\d+)",
            "$1 $2 $3").trim().replaceAll("§.", "");
         // координаты всегда одним ярким цветом, цвет таймера их не трогает:
         // фиолетовый до открытия, красный после
         if (!coords.isEmpty()) {
            coords = this.hudCode("hud.xyz-color", "&a") + coords;
            if (!secs.isEmpty()) {
               coords += ": " + (opened ? this.hudCode("hud.open-color", "&c") : this.hudCode("hud.timer-color", "&u")) + secs;
            }
         }
         out.add(title);
         out.add(coords);
         return;
      }
      // пробел по краям - отступ текста от края плашки (плашка по ширине текста)
      l[1] = l[1].replaceAll("[" + Hud.SECS + Hud.LEFT + "]\\d*", "");
      out.add(" " + (l[0].isEmpty() ? " " : l[0]) + " ");
      // старый серый вид координат («§7x y z») превращаем в белый «X: x  Y: y  Z: z»
      String c = l[1].replaceFirst("^§7(-?\\d+) (-?\\d+) (-?\\d+)$", "§fX: $1  Y: $2  Z: $3");
      out.add(" " + (c.isEmpty() ? " " : c.replaceAll("§.", "")) + " ");
   }

   private double hudDist(Player p, ActiveEvent ev) {
      if (p.getLevel() != ev.level) {
         return 1.0E12;
      }
      double dx = p.getX() - ev.cx;
      double dz = p.getZ() - ev.cz;
      return dx * dx + dz * dz;
   }

   public String fill(String s, ActiveEvent ev, String time) {
      if (s == null) {
         return "";
      } else {
         String place = ev.d.place.isEmpty() ? ev.level.getName() : ev.d.place;
         return s.replace("{title}", ev.d.title)
            .replace("{name}", ev.d.name)
            .replace("{time}", time)
            .replace("{place}", place)
            .replace("{world}", ev.level.getName())
            .replace("{x}", String.valueOf(ev.cx))
            .replace("{y}", String.valueOf(ev.cy))
            .replace("{z}", String.valueOf(ev.cz));
      }
   }

   private static boolean badGround(int id) {
      return id == 8 || id == 9 || id == 10 || id == 11 || id == 17 || id == 18 || id == 161 || id == 162;
   }

   private boolean ensureGenerated(Level lv, int x1, int z1, int x2, int z2) {
      boolean ok = true;

      for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) {
         for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
            if (!lv.isChunkLoaded(cx, cz)) {
               lv.loadChunk(cx, cz, false);
            }

            BaseFullChunk ch = lv.getChunk(cx, cz, false);
            if (ch == null || !ch.isGenerated()) {
               lv.generateChunk(cx, cz);
               ok = false;
            }
         }
      }

      return ok;
   }

   private boolean overlaps(Level lv, int ox, int oz, Structure st) {
      for (ActiveEvent ev : this.active.values()) {
         if (ev.level == lv && ev.st != null && ox < ev.ox + ev.st.sx + 8 && ox + st.sx + 8 > ev.ox && oz < ev.oz + ev.st.sz + 8 && oz + st.sz + 8 > ev.oz) {
            return true;
         }
      }

      return false;
   }

   private int[] randomOrigin(EventData d, Level lv, Structure st) {
      int cx;
      int cz;
      if (d.hasRandCenter) {
         cx = d.randCx;
         cz = d.randCz;
      } else {
         cx = lv.getSpawnLocation().getFloorX();
         cz = lv.getSpawnLocation().getFloorZ();
      }

      int min = Math.max(0, d.randMin);
      int max = Math.max(min + 1, d.randMax);
      int sx = st != null ? st.sx : 1;
      int sz = st != null ? st.sz : 1;
      ThreadLocalRandom r = ThreadLocalRandom.current();

      for (int i = 0; i < 12; i++) {
         double ang = r.nextDouble() * Math.PI * 2.0;
         double dist = (double)min + r.nextDouble() * (double)(max - min);
         int x = cx + (int)Math.round(Math.cos(ang) * dist);
         int z = cz + (int)Math.round(Math.sin(ang) * dist);
         int x0 = st != null ? x - sx / 2 : x;
         int z0 = st != null ? z - sz / 2 : z;
         if (this.ensureGenerated(lv, x0 - 1, z0 - 1, x0 + sx, z0 + sz)) {
            int gy = lv.getHighestBlockAt(x, z);
            if (gy > 0 && !badGround(lv.getBlockIdAt(x, gy, z)) && (st == null || !this.overlaps(lv, x0, z0, st))) {
               return new int[]{x0, gy + 1 + d.yOffset, z0};
            }
         }
      }

      return null;
   }

   private String resolveWorld(EventData d) {
      if (!d.randWorld.isEmpty()) {
         return d.randWorld;
      } else if (!d.world.isEmpty()) {
         return d.world;
      } else {
         return this.getServer().getDefaultLevel() != null ? this.getServer().getDefaultLevel().getName() : "";
      }
   }

   private static boolean hasLoot(EventData d) {
      for (LootSet s : d.sets) {
         if (!s.items.isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private String startRaid(EventData d, Player tester) {
      boolean test = tester != null;
      if (!d.hasStructure) {
         return "Нужна постройка: сохрани её из выделения";
      } else if (d.points.isEmpty()) {
         return "В постройке не найдено сундуков, бочек, шалкеров и эндер-сундуков";
      } else if (!hasLoot(d)) {
         return "Нет лута: добавь набор и положи в него предметы";
      } else {
         if (!test && !d.running) {
            d.running = true;
            d.save(this.eventFile(d.name));
            this.raidNext.put(d.name, System.currentTimeMillis());
         }

         if (!test) {
            if (d.unique && d.uniqueDone) {
               return "Уникальная постройка уже появлялась (сбрось в настройках постройки)";
            }

            if (this.countInstances(d) >= Math.max(1, d.raidMax)) {
               return "Достигнут лимит построек: " + d.raidMax;
            }
         }

         Structure st = Structure.load(this.structFile(d.name));
         if (st == null) {
            return "Не удалось прочитать структуру";
         } else {
            Level lv;
            int ox;
            int oy;
            int oz;
            if (test) {
               lv = tester.getLevel();
               BlockFace dir = tester.getDirection();
               int half = Math.max(st.sx, st.sz) / 2 + 3;
               int cx = tester.getFloorX() + dir.getXOffset() * half;
               int cz = tester.getFloorZ() + dir.getZOffset() * half;
               ox = cx - st.sx / 2;
               oz = cz - st.sz / 2;
               oy = tester.getFloorY() + d.yOffset;
               if (this.overlaps(lv, ox, oz, st)) {
                  return "Здесь уже стоит постройка";
               }
            } else if (d.randomSpawn) {
               lv = this.getLevel(this.resolveWorld(d));
               if (lv == null) {
                  return "Мир не найден: " + this.resolveWorld(d);
               }

               int[] o = this.randomOrigin(d, lv, st);
               if (o == null) {
                  return "Пока нет места (местность генерируется, вода или деревья). Цикл включён, пробую снова каждые 15 секунд";
               }

               ox = o[0];
               oy = o[1];
               oz = o[2];
            } else {
               if (!d.hasOrigin) {
                  return "Не задано место ивента";
               }

               lv = this.getLevel(d.world);
               if (lv == null) {
                  return "Мир не найден: " + d.world;
               }

               ox = d.ox;
               oy = d.oy;
               oz = d.oz;
               if (this.overlaps(lv, ox, oz, st)) {
                  return "Здесь уже стоит постройка";
               }
            }

            ActiveEvent ev = new ActiveEvent(this, d, lv, st, ox, oy, oz);
            ev.instKey = d.name + "#" + ++this.instanceCounter;
            if (test) {
               ev.testLifeMs = (long)Math.max(30, this.getConfig().getInt("raid-test-life", 600)) * 1000L;
            }

            Structure bk = Structure.captureBackup(lv, ox, oy, oz, st);

            try {
               bk.save(this.backupFile(ev.instKey));
            } catch (Exception var13) {
               return "Не удалось сохранить бэкап: " + var13.getMessage();
            }

            ev.backup = bk;
            this.active.put(ev.instKey, ev);
            if (!test) {
               if (d.unique) {
                  d.uniqueDone = true;
               }

               d.save(this.eventFile(d.name));
               this.raidNext.put(d.name, System.currentTimeMillis() + (long)Math.max(30, d.raidInterval) * 1000L);
            }

            st.placeAsync(this, lv, ox, oy, oz, this.getConfig().getInt("blocks-per-tick", 4000),
               () -> ev.state == ActiveEvent.State.PLACING, () -> {
               try {
                  ev.onPlaced(0);
               } catch (Exception var4x) {
                  this.getLogger().error("[" + d.name + "] не удалось поставить постройку", var4x);
                  ev.finish(false);
               }
            });
            return null;
         }
      }
   }

   public String startRaidTest(EventData d, Player p) {
      return this.startRaid(d, p);
   }

   /** Вечная структура: регенерация области + (если в ней есть сундуки и лут) вечные сундуки. */
   private String startRegen(EventData d, int delaySec) {
      String err = this.regen.start(d);
      if (err != null) {
         return err;
      }

      if (!d.running) {
         d.running = true;
         d.save(this.eventFile(d.name));
      }

      if (!d.points.isEmpty() && hasLoot(d) && !this.hasInstances(d)) {
         Level lv = this.getLevel(d.world);
         if (lv != null) {
            ActiveEvent ev = new ActiveEvent(this, d, lv, null, d.ox, d.oy, d.oz);
            this.active.put(ev.instKey, ev);
            ev.onPlaced(delaySec);
         }
      }

      return null;
   }

   public String start(EventData d, int delaySec) {
      if (d.isRegen()) {
         return this.startRegen(d, delaySec);
      } else if (d.raid && !d.eternal) {
         return this.startRaid(d, null);
      } else if (this.hasInstances(d)) {
         return "Ивент уже запущен";
      } else if (d.points.isEmpty()) {
         return "Нет точек ивента (добавь блок)";
      } else if (!hasLoot(d)) {
         return "Нет лута: добавь набор и положи в него предметы";
      } else if (d.eternal) {
         if (!d.hasOrigin) {
            return "Не задано место: добавь блок в точках";
         } else {
            Level lv = this.getLevel(d.world);
            if (lv == null) {
               return "Мир не найден: " + d.world;
            } else {
               ActiveEvent ev = new ActiveEvent(this, d, lv, null, d.ox, d.oy, d.oz);
               this.active.put(ev.instKey, ev);
               if (!d.running) {
                  d.running = true;
                  d.save(this.eventFile(d.name));
               }

               ev.onPlaced(delaySec);
               return null;
            }
         }
      } else {
         Structure st = null;
         if (d.hasStructure) {
            st = Structure.load(this.structFile(d.name));
            if (st == null) {
               return "Не удалось прочитать структуру";
            }
         }

         Level lv;
         int ox;
         int oy;
         int oz;
         if (d.randomSpawn) {
            lv = this.getLevel(this.resolveWorld(d));
            if (lv == null) {
               return "Мир не найден: " + this.resolveWorld(d);
            }

            int[] o = this.randomOrigin(d, lv, st);
            if (o == null) {
               return "Не нашёл подходящее место (местность генерируется, вода или деревья), запусти ещё раз";
            }

            ox = o[0];
            oy = o[1];
            oz = o[2];
         } else {
            if (!d.hasOrigin) {
               return "Не задано место ивента";
            }

            lv = this.getLevel(d.world);
            if (lv == null) {
               return "Мир не найден: " + d.world;
            }

            ox = d.ox;
            oy = d.oy;
            oz = d.oz;
         }

         ActiveEvent ev = new ActiveEvent(this, d, lv, st, ox, oy, oz);
         if (st == null) {
            this.active.put(ev.instKey, ev);
            ev.onPlaced(delaySec);
            return null;
         } else {
            Structure bk = Structure.captureBackup(lv, ox, oy, oz, st);

            try {
               bk.save(this.backupFile(ev.instKey));
            } catch (Exception var11) {
               return "Не удалось сохранить бэкап: " + var11.getMessage();
            }

            ev.backup = bk;
            this.active.put(ev.instKey, ev);
            st.placeAsync(this, lv, ox, oy, oz, this.getConfig().getInt("blocks-per-tick", 4000),
               () -> ev.state == ActiveEvent.State.PLACING, () -> {
               try {
                  ev.onPlaced(delaySec);
               } catch (Exception var5x) {
                  this.getLogger().error("[" + d.name + "] не удалось поставить ивент", var5x);
                  ev.finish(false);
               }
            });
            return null;
         }
      }
   }

   void tick() {
      LootEditor.sweep(this);
      if (this.regen != null) {
         try {
            this.regen.tickSecond();
         } catch (Exception ex) {
            this.getLogger().error("regen", ex);
         }
      }

      FakeChest.sweep(this);
      if (this.auto != null) {
         try {
            this.auto.tick();
         } catch (Exception ex) {
            this.getLogger().error("auto", ex);
         }
      }

      for (ActiveEvent ev : new ArrayList<>(this.active.values())) {
         try {
            ev.tick();
         } catch (Exception var8) {
            this.getLogger().error("tick", var8);
         }
      }

      long nowMs = System.currentTimeMillis();

      for (EventData d : new ArrayList<>(this.events.values())) {
         if (d.raid && !d.eternal && d.running && nowMs >= this.raidNext.getOrDefault(d.name, 0L)) {
            if (this.countInstances(d) < Math.max(1, d.raidMax) && (!d.unique || !d.uniqueDone)) {
               String err = this.startRaid(d, null);
               if (err != null) {
                  this.raidNext.put(d.name, nowMs + 15000L);
                  if (nowMs - this.raidWarn.getOrDefault(d.name, 0L) > 120000L) {
                     this.raidWarn.put(d.name, nowMs);
                     this.getLogger().info("[" + d.name + "] " + err);
                  }
               }
            } else {
               this.raidNext.put(d.name, nowMs + 30000L);
            }
         }
      }

      LocalTime t = LocalTime.now();
      String key = String.format("%02d:%02d", t.getHour(), t.getMinute());
      if (!key.equals(this.lastMinute)) {
         this.lastMinute = key;

         List<EventData> mystics = new ArrayList<>();
         for (EventData d : this.events.values()) {
            if (d.eternal || !d.times.contains(key)) {
               continue;
            }
            if (d.raid) {
               String err = this.start(d, d.delay);
               if (err != null) {
                  this.getLogger().warning(d.name + ": " + err);
               }
            } else if (!this.hasInstances(d) && !d.points.isEmpty() && hasLoot(d)) {
               mystics.add(d);
            }
         }
         // Для одного времени запуска выбираем ровно один доступный мистик по весу.
         while (!mystics.isEmpty()) {
            int total = 0;
            for (EventData d : mystics) {
               total += 101 - d.rarity;
            }
            int roll = ThreadLocalRandom.current().nextInt(total);
            int i = 0;
            while ((roll -= 101 - mystics.get(i).rarity) >= 0) {
               i++;
            }
            EventData d = mystics.remove(i);
            String error = this.start(d, d.delay);
            if (error == null) {
               break;
            }
            this.getLogger().warning(d.name + ": " + error);
         }
      }
   }

   boolean protectedAt(Level l, int x, int y, int z) {
      for (ActiveEvent ev : this.active.values()) {
         if (ev.protects(l, x, y, z)) {
            return true;
         }
      }

      return false;
   }

   private final Map<java.util.UUID, Long> hintAt = new HashMap<>();

   /** короткое сообщение игроку в чат, не чаще раза в 1.5 секунды */
   void hint(Player p, String text) {
      long now = System.currentTimeMillis();
      if (now - this.hintAt.getOrDefault(p.getUniqueId(), 0L) >= 1500L) {
         this.hintAt.put(p.getUniqueId(), now);
         p.sendMessage(text);
      }
   }

   private void denied(Player p) {
      this.hint(p, this.getConfig().getString("messages.protected", "§cЭту область защищает ивент"));
   }

   public String clean(Player p, int radius) {
      int r = Math.max(4, Math.min(64, radius));
      Level lv = p.getLevel();
      int cx = p.getFloorX();
      int cy = p.getFloorY();
      int cz = p.getFloorZ();
      int restored = this.temp.restoreAll();
      int y1 = Math.max(-64, cy - 40);
      int y2 = Math.min(319, cy + 40);
      int removed = 0;

      for (int x = cx - r; x <= cx + r; x++) {
         for (int z = cz - r; z <= cz + r; z++) {
            for (int y = y1; y <= y2; y++) {
               int id = lv.getBlockIdAt(x, y, z);
               int k = EventPoint.kindOf(id);
               if (k != 0
                  && k != 3
                  && id != 458
                  && lv.getBlockEntity(new Vector3((double)x, (double)y, (double)z)) == null
                  && !this.isTempInUse(lv, x, y, z)
                  && !this.protectedAt(lv, x, y, z)) {
                  lv.setBlock(new Vector3((double)x, (double)y, (double)z), Block.get(0), true, true);
                  removed++;
               }
            }
         }
      }

      int rr = Math.min(r, 8);
      List<Vector3> list = new ArrayList<>();

      for (int x = cx - rr; x <= cx + rr; x++) {
         for (int yx = cy - rr; yx <= cy + rr; yx++) {
            for (int z = cz - rr; z <= cz + rr; z++) {
               list.add(new Vector3((double)x, (double)yx, (double)z));
            }
         }
      }

      lv.sendBlocks(new Player[]{p}, list.toArray(new Vector3[0]));
      return "Невидимых блоков удалено: §e" + removed + "§f, временных вернул на место: §e" + restored + "§f. Блоки рядом обновлены.";
   }

   public int kindFor(Block b) {
      int k = EventPoint.kindOf(b.getId());
      if (k == 0) {
         BlockEntity be = b.getLevel().getBlockEntity(b);
         if (be instanceof BlockEntityChest) {
            k = 1;
         } else if (be != null) {
            String t = be.namedTag.getString("id");
            if ("Barrel".equals(t) || "ShulkerBox".equals(t)) {
               k = 2;
            } else if ("EnderChest".equals(t)) {
               k = 3;
            }
         }
      }

      return k;
   }

   private static int facingOf(Level lv, int x, int y, int z) {
      BlockEntity be = lv.getBlockEntity(new Vector3((double)x, (double)y, (double)z));
      return be != null && be.namedTag.contains("facing") ? be.namedTag.getByte("facing") : -1;
   }

   public String addPoint(EventData d, String world, int x, int y, int z, int id, int meta, int kind) {
      if (!d.hasOrigin) {
         d.world = world;
         d.hasOrigin = true;
         d.ox = x;
         d.oy = y;
         d.oz = z;
      } else if (!d.world.equals(world)) {
         return "Ивент находится в мире " + d.world;
      }

      int rx = x - d.ox;
      int ry = y - d.oy;
      int rz = z - d.oz;

      for (EventPoint e : d.points) {
         if (e.x == rx && e.y == ry && e.z == rz) {
            return "Здесь уже есть точка";
         }
      }

      EventPoint pt = new EventPoint(rx, ry, rz, id, meta, kind);
      if (EventPoint.isShulker(id)) {
         Level lv = this.getLevel(world);
         if (lv != null) {
            pt.extra = facingOf(lv, x, y, z);
         }
      }

      d.points.add(pt);
      d.save(this.eventFile(d.name));
      return null;
   }

   public String selStatus(Player p) {
      EventsPlugin.Sel s = this.sels.get(p.getName());
      if (s == null || (s.a == null && s.b == null && s.parts.isEmpty())) {
         return "не выделена";
      }
      return "частей: " + s.parts.size() + "; точка 1: " + posText(s.a) + ", точка 2: " + posText(s.b);
   }

   private static String posText(int[] pos) {
      return pos == null ? "-" : pos[0] + " " + pos[1] + " " + pos[2];
   }

   public String addSelectionPart(Player p, boolean cave) {
      Sel s = this.sels.get(p.getName());
      if (s == null || s.a == null || s.b == null || !p.getLevel().getName().equals(s.world)) {
         return "§cОтметь обе точки части в текущем мире";
      }
      int[] seed = cave ? new int[]{p.getFloorX(), p.getFloorY(), p.getFloorZ()} : null;
      s.parts.add(new SelectionPart(s.box(), seed));
      s.a = null;
      s.b = null;
      return cave ? "§aЗона пещеры добавлена. Сохрани структуру — контур определится автоматически."
         : "§aПрямоугольная часть добавлена, всего: " + s.parts.size() + ".";
   }

   public void clearSelection(Player p) {
      this.sels.remove(p.getName());
   }

   public String setHoloHere(Player p, EventData d) {
      if (!d.hasOrigin) {
         return "§cСначала добавь точки или сохрани постройку";
      } else if (!d.world.isEmpty() && !d.world.equals(p.getLevel().getName())) {
         return "§cИвент находится в мире " + d.world;
      } else {
         d.holoRX = p.x - (double)d.ox;
         d.holoRY = p.y - (double)d.oy + 1.5;
         d.holoRZ = p.z - (double)d.oz;
         d.hasHolo = true;
         d.save(this.eventFile(d.name));
         return "§aГолограмма ивента теперь там, где ты стоишь";
      }
   }

   public void resetHolo(EventData d) {
      d.hasHolo = false;
      d.save(this.eventFile(d.name));
   }

   public String saveStructure(Player p, EventData d) {
      Sel sel = this.sels.get(p.getName());
      if (sel == null || (sel.a == null && sel.parts.isEmpty()) || (sel.a == null) != (sel.b == null)) {
         return "§cОтметь обе точки топором или /event pos1 и /event pos2; части добавляются через /event seladd";
      }
      if (!p.getLevel().getName().equals(sel.world)) {
         return "§cТы в другом мире, чем выделение";
      }
      if (this.isRunning(d)) {
         return "§cСначала останови ивент, потом сохрани новое выделение";
      }

      List<SelectionPart> parts = new ArrayList<>(sel.parts);
      if (sel.a != null) {
         parts.add(new SelectionPart(sel.box(), null));
      }
      boolean hasCave = parts.stream().anyMatch(part -> part.seed() != null);
      boolean masked = hasCave || parts.size() > 1;
      int[] bounds = parts.get(0).box().clone();
      for (SelectionPart part : parts) {
         int[] b = part.box();
         for (int i = 0; i < 3; i++) {
            bounds[i] = Math.min(bounds[i], b[i]);
            bounds[i + 3] = Math.max(bounds[i + 3], b[i + 3]);
         }
      }
      int x1 = bounds[0], y1 = bounds[1], z1 = bounds[2];
      int x2 = bounds[3], y2 = bounds[4], z2 = bounds[5];
      long sx = (long)x2 - x1 + 1, sy = (long)y2 - y1 + 1, sz = (long)z2 - z1 + 1;
      if (sx > Integer.MAX_VALUE / sy / sz) {
         return "§cГабариты снимка слишком велики. Уменьши выделение или сблизь его части.";
      }
      int vol = (int)(sx * sy * sz);
      Runtime rt = Runtime.getRuntime();
      long freeMem = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
      if (vol * (hasCave ? 10L : 8L) + (masked ? (vol + 7L) / 8 : 0) > freeMem / 2) {
         return "§cСерверу не хватит памяти на снимок с такими габаритами.";
      }

      BitSet mask = masked ? new BitSet(vol) : null;
      if (masked) {
         for (SelectionPart part : parts) {
            if (part.seed() != null) {
               continue;
            }
            int[] b = part.box();
            for (int y = b[1]; y <= b[4]; y++) {
               for (int x = b[0]; x <= b[3]; x++) {
                  int start = ((y - y1) * (int)sx + (x - x1)) * (int)sz;
                  mask.set(start + (b[2] - z1), start + (b[5] - z1) + 1);
               }
            }
         }
      }
      Structure st = Structure.capture(p.getLevel(), x1, y1, z1, x2, y2, z2, hasCave ? null : mask);
      if (hasCave) {
         for (SelectionPart part : parts) {
            if (part.seed() != null && !st.addCave(mask, part.box(), part.seed())) {
               return "§cНе нашёл пещеру. Очисти выделение, отметь две точки и введи /event seladd, стоя внутри пещеры.";
            }
         }
         st.applyMask(mask);
      }
      try {
         st.save(this.structFile(d.name));
      } catch (Exception ex) {
         return "§cОшибка записи: " + ex.getMessage();
      }

      double hAbsX = 0.0;
      double hAbsY = 0.0;
      double hAbsZ = 0.0;
      boolean keepHolo = d.hasHolo && d.hasOrigin;
      if (keepHolo) {
         hAbsX = (double)d.ox + d.holoRX;
         hAbsY = (double)d.oy + d.holoRY;
         hAbsZ = (double)d.oz + d.holoRZ;
      }

      d.world = sel.world;
      d.hasOrigin = true;
      d.hasStructure = true;
      d.ox = x1;
      d.oy = y1;
      d.oz = z1;
      if (keepHolo) {
         d.holoRX = hAbsX - (double)x1;
         d.holoRY = hAbsY - (double)y1;
         d.holoRZ = hAbsZ - (double)z1;
      }

      d.points.clear();
      d.points.addAll(ChestScanner.scan(st));

      for (EventPoint e : d.points) {
         if (EventPoint.isShulker(e.id)) {
            e.extra = facingOf(p.getLevel(), x1 + e.x, y1 + e.y, z1 + e.z);
         }
      }

      d.save(this.eventFile(d.name));
      int chests = 0;
      int barrels = 0;
      int shulkers = 0;
      int enders = 0;

      for (EventPoint ex : d.points) {
         if (ex.kind == 1) {
            chests++;
         } else if (ex.kind == 3) {
            enders++;
         } else if (ex.id == 458) {
            barrels++;
         } else if (EventPoint.isShulker(ex.id)) {
            shulkers++;
         }
      }

      return "§aПостройка сохранена: "
         + st.sx
         + "x"
         + st.sy
         + "x"
         + st.sz
         + " ("
         + st.solidCount()
         + " без воздуха, " + st.selectedCount() + " при выгрузке с воздухом). Найдено контейнеров: §e"
         + d.points.size()
         + " §f(сундуков "
         + chests
         + ", бочек "
         + barrels
         + ", шалкеров "
         + shulkers
         + ", эндер-сундуков "
         + enders
         + ")";
   }

   public void giveWand(Player p) {
      Item w = Item.get(286);
      w.setCustomName("§6Event Wand");
      p.getInventory().addItem(new Item[]{w});
      p.sendMessage("§6[Event] §fЛКМ по блоку - точка 1, ПКМ - точка 2");
   }

   boolean isWand(Item it) {
      return it != null && it.getId() == 286 && it.hasCustomName() && "§6Event Wand".equals(it.getCustomName());
   }

   void setPos(Player p, int idx, Level lv, int x, int y, int z) {
      EventsPlugin.Sel s = this.sels.computeIfAbsent(p.getName(), k -> new EventsPlugin.Sel());
      if (s.world != null && !s.world.equals(lv.getName())) {
         s.a = null;
         s.b = null;
         s.parts.clear();
      }

      s.world = lv.getName();
      if (idx == 0) {
         s.a = new int[]{x, y, z};
      } else {
         s.b = new int[]{x, y, z};
      }

      p.sendMessage("§6[Event] §fТочка " + (idx + 1) + ": §e" + x + " " + y + " " + z);
   }

   @EventHandler
   public void onForm(PlayerFormRespondedEvent e) {
      this.gui.handle(e);
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.gui.clear(e.getPlayer());
      this.hud.forget(e.getPlayer());
      this.picking.remove(e.getPlayer().getName());
      this.sels.remove(e.getPlayer().getName());
      this.useDebounce.remove(e.getPlayer().getName());
   }

   @EventHandler
   public void onClose(InventoryCloseEvent e) {
      LootEditor.handleClose(this, e.getInventory(), e.getPlayer());
   }

   @EventHandler
   public void onDeath(EntityDeathEvent e) {
      MobDef m = this.mobIndex.remove(e.getEntity().getId());
      if (m != null && !m.drops) {
         e.setDrops(new Item[0]);
      }
   }

   @EventHandler
   public void onBreak(BlockBreakEvent e) {
      Player p = e.getPlayer();
      if (p.hasPermission("events.admin") && this.isWand(e.getItem())) {
         e.setCancelled();
         this.setPos(p, 0, e.getBlock().getLevel(), e.getBlock().getFloorX(), e.getBlock().getFloorY(), e.getBlock().getFloorZ());
      } else {
         Block b = e.getBlock();

         for (ActiveEvent ev : this.active.values()) {
            if (!ev.isBlockMode() && ev.slotAt(b) != null) {
               e.setCancelled();
               return;
            }
         }

         for (ActiveEvent ev : this.active.values()) {
            if (ev.isBlockMode()) {
               ActiveEvent.Slot s = ev.slotAt(b);
               if (s != null) {
                  if (p.hasPermission("events.admin") && p.isSneaking()) {
                     e.setDrops(new Item[0]);
                     return;
                  }

                  e.setCancelled();
                  ev.hit(p, s);
                  return;
               }
            }
         }

         if (this.getConfig().getBoolean("protect-region", true)
            && !p.hasPermission("events.admin")
            && this.protectedAt(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ())) {
            e.setCancelled();
            this.denied(p);
         }
      }
   }

   @EventHandler
   public void onPlace(BlockPlaceEvent e) {
      Player p = e.getPlayer();
      if (this.getConfig().getBoolean("protect-region", true) && !p.hasPermission("events.admin")) {
         Block b = e.getBlock();
         if (this.protectedAt(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ())) {
            e.setCancelled();
            this.denied(p);
         }
      }
   }

   @EventHandler
   public void onHopper(InventoryMoveItemEvent e) {
      for (Object inv : new Object[]{e.getInventory(), e.getTargetInventory()}) {
         if (inv instanceof cn.nukkit.inventory.Inventory i && i.getHolder() instanceof cn.nukkit.level.Position p && !(p instanceof cn.nukkit.entity.Entity)
               && this.protectedAt(p.getLevel(), p.getFloorX(), p.getFloorY(), p.getFloorZ())) {
            e.setCancelled();
         }
      }
   }

   private boolean protectedBlock(Block b) {
      return this.protectedAt(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ());
   }

   @EventHandler
   public void onPiston(BlockPistonEvent e) {
      // проверяем не только сам поршень, но и всё, что он двигает/ломает, и куда двигает (дюп блоков ивента)
      cn.nukkit.math.BlockFace dir = e.isExtending() ? e.getDirection() : e.getDirection().getOpposite();
      boolean deny = this.protectedBlock(e.getBlock()) || this.protectedBlock(e.getBlock().getSide(e.getDirection()));
      for (Block b : e.getBlocks()) {
         deny |= this.protectedBlock(b) || this.protectedBlock(b.getSide(dir));
      }
      for (Block b : e.getDestroyedBlocks()) {
         deny |= this.protectedBlock(b);
      }
      if (deny) {
         e.setCancelled();
      }
   }

   @EventHandler
   public void onBucketEmpty(cn.nukkit.event.player.PlayerBucketEmptyEvent e) {
      this.guardBucket(e.getPlayer(), e.getBlockClicked(), e.getBlockFace(), e);
   }

   @EventHandler
   public void onBucketFill(cn.nukkit.event.player.PlayerBucketFillEvent e) {
      this.guardBucket(e.getPlayer(), e.getBlockClicked(), e.getBlockFace(), e);
   }

   private void guardBucket(Player p, Block b, cn.nukkit.math.BlockFace face, cn.nukkit.event.Cancellable e) {
      if (this.getConfig().getBoolean("protect-region", true) && !p.hasPermission("events.admin")
            && (this.protectedBlock(b) || face != null && this.protectedBlock(b.getSide(face)))) {
         e.setCancelled(true);
         this.denied(p);
      }
   }

   @EventHandler
   public void onFlow(cn.nukkit.event.block.LiquidFlowEvent e) {
      // вода и лава снаружи не затекают в постройку
      if (this.protectedBlock(e.getTo()) && !this.protectedBlock(e.getSource())) {
         e.setCancelled();
      }
   }

   @EventHandler
   public void onExplode(EntityExplodeEvent e) {
      e.getBlockList().removeIf(b -> this.protectedAt(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ()));
   }

   private void handleUse(final ActiveEvent ev, final ActiveEvent.Slot s, final Player p) {
      if (ev.state == ActiveEvent.State.OPEN) {
         this.getServer().getScheduler().scheduleDelayedTask(this, new Task() {
            public void onRun(int t) {
               if (p.isOnline()) {
                  ev.openMenu(p, s);
               }
            }
         }, 1);
      } else {
         if (ev.state == ActiveEvent.State.COUNTDOWN) {
            long sec = (ev.openAt - System.currentTimeMillis() + 999L) / 1000L;
            p.sendMessage(this.fill(this.getConfig().getString("messages.locked", ""), ev, ActiveEvent.fmt(sec)));
         }

         ev.touch(p, s);
      }
   }

   @EventHandler
   public void onOpen(InventoryOpenEvent e) {
      if (e.getPlayer() != this.bypass) {
         Object h = e.getInventory().getHolder();
         if (!(h instanceof Entity) && h instanceof Position pos) {
            for (ActiveEvent ev : this.active.values()) {
               if (!ev.isBlockMode()) {
                  ActiveEvent.Slot s = ev.slotAtPos(pos.getLevel(), pos.getFloorX(), pos.getFloorY(), pos.getFloorZ());
                  if (s != null) {
                     if (ev.isRaid()) {
                        if (!ev.tryOpen(e.getPlayer(), s)) {
                           e.setCancelled();
                        }

                        return;
                     }

                     e.setCancelled();
                     this.handleUse(ev, s, e.getPlayer());
                     return;
                  }
               }
            }
         }
      }
   }

   @EventHandler
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
         Player p = e.getPlayer();
         if (p.hasPermission("events.admin") && this.isWand(e.getItem())) {
            e.setCancelled();
            this.setPos(p, 1, e.getBlock().getLevel(), e.getBlock().getFloorX(), e.getBlock().getFloorY(), e.getBlock().getFloorZ());
         } else {
            String pick = this.picking.get(p.getName());
            if (pick != null) {
               this.picking.remove(p.getName());
               e.setCancelled();
               EventData d = this.events.get(pick);
               if (d != null) {
                  Block b = e.getBlock();
                  String err = this.addPoint(d, b.getLevel().getName(), b.getFloorX(), b.getFloorY(), b.getFloorZ(), b.getId(), b.getDamage(), this.kindFor(b));
                  p.sendMessage("§6[Event] §f" + (err == null ? "Блок добавлен в ивент §e" + d.name : "§c" + err));
                  this.gui.points(p, d);
               }
            } else {
               for (ActiveEvent ev : this.active.values()) {
                  if (!ev.isBlockMode()) {
                     ActiveEvent.Slot s = ev.slotAt(e.getBlock());
                     if (s != null) {
                        if (s.p.isEnder()) {
                           e.setCancelled();
                           long now = System.currentTimeMillis();
                           Long last = this.useDebounce.get(p.getName());
                           if (last == null || now - last > 300L) {
                              this.useDebounce.put(p.getName(), now);
                              if (ev.isRaid()) {
                                 ev.openEnder(p, s);
                              } else {
                                 this.handleUse(ev, s, p);
                              }
                           }

                           ev.touch(p, s);
                           return;
                        }

                        if (!s.p.isContainer()) {
                           e.setCancelled();
                           this.handleUse(ev, s, p);
                           return;
                        }

                        Block up = e.getBlock().up();
                        boolean needsTop = s.p.isChest() || EventPoint.isShulker(s.p.id);
                        if (needsTop && up.getId() != 0 && !up.isTransparent()) {
                           e.setCancelled();
                           if (ev.isRaid()) {
                              if (ev.tryOpen(p, s)) {
                                 ev.openReal(p, s);
                              }

                              ev.touch(p, s);
                           } else {
                              this.handleUse(ev, s, p);
                           }
                        }

                        return;
                     }
                  }
               }
            }
         }
      }
   }

   public static int parseTime(String s) {
      s = s.toLowerCase().trim();
      if (s.matches("\\d+")) {
         return Integer.parseInt(s);
      } else {
         Matcher m = Pattern.compile("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?").matcher(s);
         if (!s.isEmpty() && m.matches()) {
            int h = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
            int mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            int se = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            int t = h * 3600 + mi * 60 + se;
            return t > 0 ? t : -1;
         } else {
            return -1;
         }
      }
   }

   public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
      if (!cmd.getName().equalsIgnoreCase("event")) {
         return false;
      } else if (!s.hasPermission("events.admin")) {
         s.sendMessage("§cНет прав");
         return true;
      } else {
         Player p = s instanceof Player ? (Player)s : null;
         int[] end = new int[]{a.length};
         if (a.length != 0 && !a[0].equalsIgnoreCase("menu")) {
            String var6 = a[0].toLowerCase();
            switch (var6) {
               case "decay":
                  this.decay.command(s, a);
                  return true;
               case "wand":
                  if (p != null) {
                     this.giveWand(p);
                  }

                  return true;
               case "pos1":
               case "pos2":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  }

                  this.setPos(p, a[0].equalsIgnoreCase("pos1") ? 0 : 1, p.getLevel(), p.getFloorX(), p.getFloorY(), p.getFloorZ());
                  return true;
               case "seladd":
               case "selclear":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                  } else if (var6.equals("seladd")) {
                     if (a.length == 1 || (a.length == 2 && "box".equalsIgnoreCase(a[1]))) {
                        s.sendMessage(P + this.addSelectionPart(p, a.length == 1));
                     } else {
                        s.sendMessage(P + "§c/event seladd [box] — пещера или прямоугольная часть");
                     }
                  } else {
                     this.clearSelection(p);
                     s.sendMessage(P + "Выделение очищено");
                  }
                  return true;
               case "save":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  } else {
                     EventData dx = this.byArgs(a, 1, end);
                     if (dx == null) {
                        s.sendMessage("§6[Event] §f§c/event save <имя> - сохранить постройку из выделения");
                        return true;
                     }

                     s.sendMessage("§6[Event] §f" + this.saveStructure(p, dx));
                     return true;
                  }
               case "holo":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  } else {
                     EventData dx = this.byArgs(a, 1, end);
                     if (dx == null) {
                        s.sendMessage("§6[Event] §f§c/event holo <имя> [reset]");
                        return true;
                     } else {
                        if (end[0] < a.length && a[end[0]].equalsIgnoreCase("reset")) {
                           this.resetHolo(dx);
                           s.sendMessage("§6[Event] §fГолограмма вернулась на место по умолчанию");
                        } else {
                           s.sendMessage("§6[Event] §f" + this.setHoloHere(p, dx));
                        }

                        return true;
                     }
                  }
               case "clean":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  }

                  int r = a.length > 1 ? parseIntSafe(a[1], 20) : 20;
                  p.sendMessage("§6[Event] §f" + this.clean(p, r));
                  return true;
               case "key":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  } else {
                     EventData dx = this.byArgs(a, 1, end);
                     if (dx == null) {
                        s.sendMessage("§6[Event] §f§c/event key <имя> [кол-во]");
                        return true;
                     }

                     int n = end[0] < a.length ? Math.max(1, Math.min(64, parseIntSafe(a[end[0]], 1))) : 1;

                     for (Item left : p.getInventory().addItem(new Item[]{this.makeKey(dx, n)})) {
                        p.getLevel().dropItem(p, left);
                     }

                     s.sendMessage("§6[Event] §fВыдано ключей: §e" + n + " §f(ID ключа: §e" + dx.keyId + "§f)");
                     return true;
                  }
               case "where":
                  boolean any = false;

                  for (ActiveEvent ev : this.active.values()) {
                     if (ev.isRaid()) {
                        any = true;
                        s.sendMessage(
                           "§e"
                              + ev.d.name
                              + " §7- "
                              + ev.level.getName()
                              + " §f"
                              + ev.cx
                              + " "
                              + ev.cy
                              + " "
                              + ev.cz
                              + " §7(открыто "
                              + ev.openedCount()
                              + " из "
                              + ev.slotCount()
                              + ")"
                        );
                     }
                  }

                  if (!any) {
                     s.sendMessage("§6[Event] §fПостроек сейчас нет");
                  }

                  return true;
               case "tp":
                  if (p == null) {
                     s.sendMessage("Только в игре");
                     return true;
                  } else {
                     EventData dx = this.byArgs(a, 1, end);
                     ActiveEvent target = null;

                     for (ActiveEvent evx : this.active.values()) {
                        if (dx == null ? evx.isRaid() : evx.d == dx) {
                           target = evx;
                           break;
                        }
                     }

                     if (target == null) {
                        s.sendMessage("§6[Event] §f§cПостроек сейчас нет");
                        return true;
                     }

                     p.teleport(new Position((double)target.cx + 0.5, (double)(target.cy + 1), (double)target.cz + 0.5, target.level));
                     s.sendMessage("§6[Event] §fТелепорт к постройке §e" + target.d.name);
                     return true;
                  }
               case "list":
                  if (this.events.isEmpty()) {
                     s.sendMessage("§6[Event] §fИвентов нет");
                  }

                  for (EventData dx : this.events.values()) {
                     String tag = Gui.tag(dx);
                     s.sendMessage("§e" + dx.name + " §7- " + dx.title + tag + (this.isRunning(dx) ? " §a[идёт]" : ""));
                  }

                  return true;
               case "start":
                  EventData d = this.byArgs(a, 1, end);
                  if (d == null) {
                     s.sendMessage("§6[Event] §f§c/event start <имя> [время]");
                     return true;
                  } else {
                     int delay = end[0] < a.length ? parseTime(a[end[0]]) : d.delay;
                     if (delay <= 0) {
                        s.sendMessage("§6[Event] §f§cФормат времени: 90, 5m, 1h30m");
                        return true;
                     }

                     String err = this.start(d, delay);
                     s.sendMessage("§6[Event] §f" + (err == null ? "Ивент запускается..." : "§c" + err));
                     return true;
                  }
               case "stop":
                  EventData d9 = this.byArgs(a, 1, end);
                  if (d9 != null && this.isRunning(d9)) {
                     this.stopAll(d9);
                     s.sendMessage("§6[Event] §fИвент останавливается");
                     return true;
                  }

                  s.sendMessage("§6[Event] §f§cИвент не запущен");
                  return true;
               case "regen":
                  EventData dr = this.byArgs(a, 1, end);
                  if (dr == null || !dr.isRegen()) {
                     s.sendMessage("§6[Event] §f§c/event regen <имя> - восстановить зону регенерации прямо сейчас");
                     return true;
                  }

                  String er = this.regen.now(dr);
                  s.sendMessage("§6[Event] §f" + (er == null ? "Регенерация запущена" : "§c" + er));
                  return true;
               case "auto":
                  String sub = a.length > 1 ? a[1].toLowerCase() : "";
                  if (sub.equals("start")) {
                     if (this.auto.readyCount() == 0) {
                        s.sendMessage("§6[Event] §f§cНет подходящих ивентов: нужны обычный ивент с точкой и лутом, включённый в накат");
                     } else {
                        this.auto.start(true);
                        s.sendMessage("§6[Event] §fНакат запущен, дальше каждые §e" + ActiveEvent.fmt((long)this.auto.interval));
                     }
                  } else if (sub.equals("stop")) {
                     this.auto.stop();
                     s.sendMessage("§6[Event] §fНакат остановлен");
                  } else if (sub.equals("now")) {
                     String res = this.auto.spawnOne();
                     s.sendMessage("§6[Event] §f" + (res == null ? "Ивент запущен" : "§c" + res));
                  } else {
                     s.sendMessage("§6[Event] §fНакат: " + (this.auto.running ? "§aвключён §f(след. через " + ActiveEvent.fmt(this.auto.secondsLeft()) + ")" : "§cвыключен")
                        + "§f. /event auto start|stop|now");
                  }
                  return true;
               case "reload":
                  this.reloadConfig();
                  this.events.clear();
                  this.loadEvents();
                  s.sendMessage("§6[Event] §fПерезагружено. Ивентов: " + this.events.size());
                  return true;
               default:
                  s.sendMessage(
                     "§6[Event] §f/event - меню, /event pos1, /event pos2, /event seladd [box], /event selclear, /event save <имя>, /event holo <имя> [reset], /event start|stop <имя> [время], /event key <имя> [кол-во], /event where, /event tp [имя], /event regen <имя>, /event auto [start|stop|now], /event list, /event wand, /event clean [радиус], /event reload"
                  );
                  return true;
            }
         } else {
            if (p == null) {
               s.sendMessage("Меню доступно только в игре");
            } else {
               this.gui.main(p);
            }

            return true;
         }
      }
   }

   /** Имя ивента из аргументов: имена могут быть с пробелами, берётся самое длинное совпадение. end[0] - индекс первого аргумента после имени. */
   EventData byArgs(String[] a, int from, int[] end) {
      for (int e = a.length; e > from; e--) {
         String nm = String.join(" ", java.util.Arrays.copyOfRange(a, from, e)).toLowerCase();
         EventData d = this.events.get(nm);
         if (d != null) {
            if (end != null) {
               end[0] = e;
            }

            return d;
         }
      }

      if (end != null) {
         end[0] = Math.min(a.length, from + 1);
      }

      return null;
   }

   private static int parseIntSafe(String s, int def) {
      try {
         return Integer.parseInt(s);
      } catch (Exception var3) {
         return def;
      }
   }

   private record SelectionPart(int[] box, int[] seed) {}

   static class Sel {
      String world;
      int[] a;
      int[] b;
      final List<SelectionPart> parts = new ArrayList<>();

      int[] box() {
         int[] result = new int[6];
         for (int i = 0; i < 3; i++) {
            result[i] = Math.min(a[i], b[i]);
            result[i + 3] = Math.max(a[i], b[i]);
         }
         return result;
      }
   }
}
