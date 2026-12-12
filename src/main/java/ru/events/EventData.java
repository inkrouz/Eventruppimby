package ru.events;

import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class EventData {
   public String name;
   public String title;
   public String place = "";
   public String world = "";
   public int duration = 300;
   public int rarity = 20;
   /** цвета названия на табло: коды 0-9a-f; пусто = автоматически */
   public String hudColor = "";
   public String hudRarityColor = "";
   public String hudWords = "";
   public int delay = 60;
   public boolean hasOrigin;
   public boolean hasStructure;
   public boolean finishWhenEmpty = true;
   public boolean announce = true;
   public int ox;
   public int oy;
   public int oz;
   public double holoHeight = 2.0;
   public boolean hasHolo = false;
   public double holoRX;
   public double holoRY;
   public double holoRZ;
   public int protectRadius = 10;
   public boolean eternal = false;
   public boolean hud = true;
   /** входит в «накат» ивентов (меню «Запуск ивентов») */
   public boolean auto = true;
   public boolean running = false;
   public int mode = 0;
   public int hits = 5;
   public int respawn = 60;
   public int replaceId = 7;
   public boolean raid = false;
   public String keyId = "secret";
   public boolean keyConsume = true;
   public int closeAfter = 900;
   public int maxLife = 0;
   public int raidInterval = 1800;
   public int raidMax = 2;
   public boolean unique = false;
   public boolean uniqueDone = false;
   public boolean randomSpawn = true;
   public String randWorld = "";
   public boolean hasRandCenter;
   public int randCx;
   public int randCz;
   public int randMin = 0;
   public int randMax = 1000;
   public int yOffset = 0;
   /** вечная структура (mode 2): раз во сколько секунд откат */
   public int regenEvery = 300;
   /** за сколько секунд предупредить игроков рядом */
   public int regenWarn = 10;
   public List<String> times = new ArrayList<>();
   public List<LootSet> sets = new ArrayList<>();
   public List<EventPoint> points = new ArrayList<>();
   public List<MobDef> mobs = new ArrayList<>();

   public EventData(String name) {
      this.name = name;
      this.title = "§l§d" + name;
   }

   /** вечная структура с регенерацией */
   public boolean isRegen() {
      return this.eternal && this.mode == 2;
   }

   static int clampRarity(int rarity) {
      return Math.max(1, Math.min(100, rarity));
   }

   public static EventData load(File f) {
      Config c = new Config(f, 2);
      String n = c.getString("name", null);
      if (n == null) {
         return null;
      } else {
         EventData d = new EventData(n);
         d.title = cleanTitle(c.getString("title", d.title));
         d.place = c.getString("place", "");
         d.world = c.getString("world", "");
         d.duration = c.getInt("duration", 300);
         d.rarity = clampRarity(c.getInt("rarity", 20));
         d.hudColor = c.getString("hudColor", "");
         d.hudRarityColor = c.getString("hudRarityColor", "");
         d.hudWords = c.getString("hudWords", "");
         d.delay = c.getInt("delay", 60);
         d.hasOrigin = c.getBoolean("hasOrigin", false);
         d.hasStructure = c.getBoolean("hasStructure", false);
         d.finishWhenEmpty = c.getBoolean("finishWhenEmpty", true);
         d.announce = c.getBoolean("announce", true);
         d.eternal = c.getBoolean("eternal", false);
         d.hud = c.getBoolean("hud", true);
         d.auto = c.getBoolean("auto", true);
         d.running = c.getBoolean("running", false);
         d.mode = c.getInt("mode", 0);
         d.hits = c.getInt("hits", 5);
         d.respawn = c.getInt("respawn", 60);
         d.replaceId = c.getInt("replaceId", 7);
         d.raid = c.getBoolean("raid", false);
         d.keyId = c.getString("keyId", "secret");
         d.keyConsume = c.getBoolean("keyConsume", true);
         d.closeAfter = c.getInt("closeAfter", 900);
         d.maxLife = c.getInt("maxLife", 0);
         d.raidInterval = c.getInt("raidInterval", 1800);
         d.raidMax = c.getInt("raidMax", 2);
         d.unique = c.getBoolean("unique", false);
         d.uniqueDone = c.getBoolean("uniqueDone", false);
         d.ox = c.getInt("ox", 0);
         d.oy = c.getInt("oy", 0);
         d.oz = c.getInt("oz", 0);
         d.holoHeight = c.getDouble("holoHeight", 2.0);
         d.hasHolo = c.getBoolean("hasHolo", false);
         d.holoRX = c.getDouble("holoRX", 0.0);
         d.holoRY = c.getDouble("holoRY", 0.0);
         d.holoRZ = c.getDouble("holoRZ", 0.0);
         d.protectRadius = c.getInt("protectRadius", 10);
         d.randomSpawn = c.getBoolean("randomSpawn", true);
         d.randWorld = c.getString("randWorld", "");
         d.hasRandCenter = c.getBoolean("hasRandCenter", false);
         d.randCx = c.getInt("randCx", 0);
         d.randCz = c.getInt("randCz", 0);
         d.randMin = c.getInt("randMin", 0);
         d.randMax = c.getInt("randMax", 1000);
         d.yOffset = c.getInt("yOffset", 0);
         d.regenEvery = c.getInt("regenEvery", 300);
         d.regenWarn = c.getInt("regenWarn", 10);
         d.times = new ArrayList<>(c.getStringList("times"));
         ConfigSection ls = c.getSection("lootsets");

         for (String k : ls.getKeys(false)) {
            ConfigSection m = ls.getSection(k);
            LootSet s = new LootSet();
            s.name = m.getString("name", "Набор");
            s.one = m.getBoolean("one", false);
            s.rolls = m.getInt("rolls", 1);
            s.chance = m.getDouble("chance", 100.0);

            for (String it : m.getStringList("items")) {
               LootEntry e = LootEntry.parse(it);
               if (e != null) {
                  s.items.add(e);
               }
            }

            d.sets.add(s);
         }

         if (d.sets.isEmpty()) {
            List<String> old = c.getStringList("loot");
            if (!old.isEmpty()) {
               LootSet s = new LootSet();
               s.name = "Набор 1";

               for (String itx : old) {
                  LootEntry e = LootEntry.parse(itx);
                  if (e != null) {
                     s.items.add(e);
                  }
               }

               d.sets.add(s);
            }
         }

         for (String s : c.getStringList("points")) {
            EventPoint e = EventPoint.parse(s);
            if (e != null) {
               d.points.add(e);
            }
         }

         ConfigSection sec = c.getSection("mobs");

         for (String k : sec.getKeys(false)) {
            ConfigSection m = sec.getSection(k);
            MobDef md = new MobDef();
            md.type = m.getString("type", "Zombie");
            md.name = m.getString("name", "§cСтраж");
            md.hp = m.getDouble("hp", 40.0);
            md.radius = m.getDouble("radius", 5.0);
            md.scale = m.getDouble("scale", 1.0);
            md.count = m.getInt("count", 3);
            md.drops = m.getBoolean("drops", true);
            md.onOpen = m.getBoolean("onOpen", false);
            d.mobs.add(md);
         }

         return d;
      }
   }

   public void save(File f) {
      f.delete();
      Config c = new Config(f, 2);
      c.set("name", this.name);
      c.set("title", this.title);
      c.set("hud", this.hud);
      c.set("auto", this.auto);
      c.set("place", this.place);
      c.set("world", this.world);
      c.set("duration", this.duration);
      c.set("rarity", this.rarity);
      c.set("hudColor", this.hudColor);
      c.set("hudRarityColor", this.hudRarityColor);
      c.set("hudWords", this.hudWords);
      c.set("delay", this.delay);
      c.set("hasOrigin", this.hasOrigin);
      c.set("hasStructure", this.hasStructure);
      c.set("finishWhenEmpty", this.finishWhenEmpty);
      c.set("announce", this.announce);
      c.set("eternal", this.eternal);
      c.set("running", this.running);
      c.set("mode", this.mode);
      c.set("hits", this.hits);
      c.set("respawn", this.respawn);
      c.set("replaceId", this.replaceId);
      c.set("raid", this.raid);
      c.set("keyId", this.keyId);
      c.set("keyConsume", this.keyConsume);
      c.set("closeAfter", this.closeAfter);
      c.set("maxLife", this.maxLife);
      c.set("raidInterval", this.raidInterval);
      c.set("raidMax", this.raidMax);
      c.set("unique", this.unique);
      c.set("uniqueDone", this.uniqueDone);
      c.set("ox", this.ox);
      c.set("oy", this.oy);
      c.set("oz", this.oz);
      c.set("holoHeight", this.holoHeight);
      c.set("hasHolo", this.hasHolo);
      c.set("holoRX", this.holoRX);
      c.set("holoRY", this.holoRY);
      c.set("holoRZ", this.holoRZ);
      c.set("protectRadius", this.protectRadius);
      c.set("randomSpawn", this.randomSpawn);
      c.set("randWorld", this.randWorld);
      c.set("hasRandCenter", this.hasRandCenter);
      c.set("randCx", this.randCx);
      c.set("randCz", this.randCz);
      c.set("randMin", this.randMin);
      c.set("randMax", this.randMax);
      c.set("yOffset", this.yOffset);
      c.set("regenEvery", this.regenEvery);
      c.set("regenWarn", this.regenWarn);
      c.set("times", this.times);

      for (int i = 0; i < this.sets.size(); i++) {
         LootSet s = this.sets.get(i);
         String k = "lootsets.s" + i + ".";
         c.set(k + "name", s.name);
         c.set(k + "one", s.one);
         c.set(k + "rolls", s.rolls);
         c.set(k + "chance", s.chance);
         List<String> items = new ArrayList<>();

         for (LootEntry e : s.items) {
            items.add(e.toString());
         }

         c.set(k + "items", items);
      }

      List<String> pts = new ArrayList<>();

      for (EventPoint e : this.points) {
         pts.add(e.toString());
      }

      c.set("points", pts);

      for (int i = 0; i < this.mobs.size(); i++) {
         MobDef m = this.mobs.get(i);
         String k = "mobs.m" + i + ".";
         c.set(k + "type", m.type);
         c.set(k + "name", m.name);
         c.set(k + "hp", m.hp);
         c.set(k + "radius", m.radius);
         c.set(k + "scale", m.scale);
         c.set(k + "count", m.count);
         c.set(k + "drops", m.drops);
         c.set(k + "onOpen", m.onOpen);
      }

      c.save();
   }

   /** Убирает «§», за которым нет кода цвета: иначе игра съедает следующую букву названия. */
   static String cleanTitle(String title) {
      return title == null ? "" : title.replaceAll("§(?![0-9a-vA-V])", "");
   }
}
