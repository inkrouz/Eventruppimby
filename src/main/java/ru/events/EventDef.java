package ru.events;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;

/** Настройки одного ивента (файл events/<имя>.yml). Всё редактируется из меню /event. */
final class EventDef {
   String name;
   String title;
   String place = "";
   String world = "";
   /** сколько секунд ивент открыт для лута */
   int duration = 300;
   /** сколько секунд до открытия после появления */
   int delay = 60;
   /** ценность мистика 1-100: чем выше, тем реже выпадает при накате */
   int rarity = 20;
   boolean announce = true;
   boolean hud = true;
   boolean auto = true;
   boolean finishWhenEmpty = true;
   int protectRadius = 10;
   boolean randomSpawn = true;
   boolean hasCenter;
   int randCx;
   int randCz;
   int randMin = 0;
   int randMax = 1000;
   int yOffset = 0;
   boolean hasOrigin;
   int ox;
   int oy;
   int oz;
   /** имя файла структуры в structures/ (пусто - один сундук) */
   String structure = "";
   List<String> times = new ArrayList<>();
   final List<LootSet> sets = new ArrayList<>();

   EventDef(String name) {
      this.name = name;
      this.title = "§l§d" + name;
   }

   String key() {
      return this.name.toLowerCase();
   }

   boolean hasLoot() {
      for (LootSet s : this.sets) {
         if (!s.items.isEmpty()) {
            return true;
         }
      }
      return false;
   }

   static EventDef load(File f) {
      YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
      String n = c.getString("name");
      if (n == null || n.isBlank()) {
         return null;
      }
      EventDef d = new EventDef(n);
      d.title = c.getString("title", d.title).replaceAll("§(?![0-9a-fk-orA-FK-OR])", "");
      d.place = c.getString("place", "");
      d.world = c.getString("world", "");
      d.duration = Math.max(10, c.getInt("duration", 300));
      d.delay = Math.max(0, c.getInt("delay", 60));
      d.rarity = Math.max(1, Math.min(100, c.getInt("rarity", 20)));
      d.announce = c.getBoolean("announce", true);
      d.hud = c.getBoolean("hud", true);
      d.auto = c.getBoolean("auto", true);
      d.finishWhenEmpty = c.getBoolean("finishWhenEmpty", true);
      d.protectRadius = Math.max(0, c.getInt("protectRadius", 10));
      d.randomSpawn = c.getBoolean("randomSpawn", true);
      d.hasCenter = c.getBoolean("hasCenter", false);
      d.randCx = c.getInt("randCx", 0);
      d.randCz = c.getInt("randCz", 0);
      d.randMin = Math.max(0, c.getInt("randMin", 0));
      d.randMax = Math.max(d.randMin + 1, c.getInt("randMax", 1000));
      d.yOffset = c.getInt("yOffset", 0);
      d.hasOrigin = c.getBoolean("hasOrigin", false);
      d.ox = c.getInt("ox", 0);
      d.oy = c.getInt("oy", 0);
      d.oz = c.getInt("oz", 0);
      d.structure = c.getString("structure", "");
      d.times = new ArrayList<>(c.getStringList("times"));
      for (Map<?, ?> sm : c.getMapList("sets")) {
         LootSet s = new LootSet();
         s.name = String.valueOf(sm.get("name") == null ? "Набор" : sm.get("name"));
         s.one = Boolean.parseBoolean(String.valueOf(sm.get("one")));
         Object r = sm.get("rolls");
         s.rolls = r instanceof Number nr ? Math.max(1, nr.intValue()) : 1;
         Object ch = sm.get("chance");
         s.chance = ch instanceof Number nc ? nc.doubleValue() : 100.0;
         Object items = sm.get("items");
         if (items instanceof List<?> li) {
            for (Object o : li) {
               if (o instanceof Map<?, ?> im) {
                  LootItem it = LootItem.de(im);
                  if (it != null) {
                     s.items.add(it);
                  }
               }
            }
         }
         d.sets.add(s);
      }
      return d;
   }

   void save(File f) throws IOException {
      YamlConfiguration c = new YamlConfiguration();
      c.set("name", this.name);
      c.set("title", this.title);
      c.set("place", this.place);
      c.set("world", this.world);
      c.set("duration", this.duration);
      c.set("delay", this.delay);
      c.set("rarity", this.rarity);
      c.set("announce", this.announce);
      c.set("hud", this.hud);
      c.set("auto", this.auto);
      c.set("finishWhenEmpty", this.finishWhenEmpty);
      c.set("protectRadius", this.protectRadius);
      c.set("randomSpawn", this.randomSpawn);
      c.set("hasCenter", this.hasCenter);
      c.set("randCx", this.randCx);
      c.set("randCz", this.randCz);
      c.set("randMin", this.randMin);
      c.set("randMax", this.randMax);
      c.set("yOffset", this.yOffset);
      c.set("hasOrigin", this.hasOrigin);
      c.set("ox", this.ox);
      c.set("oy", this.oy);
      c.set("oz", this.oz);
      c.set("structure", this.structure);
      c.set("times", this.times);
      List<Map<String, Object>> sl = new ArrayList<>();
      for (LootSet s : this.sets) {
         Map<String, Object> m = new java.util.LinkedHashMap<>();
         m.put("name", s.name);
         m.put("one", s.one);
         m.put("rolls", s.rolls);
         m.put("chance", s.chance);
         List<Map<String, Object>> items = new ArrayList<>();
         for (LootItem li : s.items) {
            items.add(li.ser());
         }
         m.put("items", items);
         sl.add(m);
      }
      c.set("sets", sl);
      c.save(f);
   }
}
