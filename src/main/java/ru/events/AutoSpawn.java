package ru.events;

import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.configuration.file.YamlConfiguration;

/** Накат: раз в заданное время сам запускает один ивент из пула; вес = 101 - ценность, лимиты на одновременные и редкие. */
final class AutoSpawn {
   private final EventsPlugin pl;
   boolean enabled;
   int interval = 3600;
   int maxNormal = 1;
   int rareFrom = 80;
   int rareMax = 1;
   String last = "";
   private int timer;
   private int lastMinute = -1;

   AutoSpawn(EventsPlugin pl) {
      this.pl = pl;
   }

   private File file() {
      return new File(this.pl.getDataFolder(), "auto.yml");
   }

   void load() {
      YamlConfiguration c = YamlConfiguration.loadConfiguration(this.file());
      this.enabled = c.getBoolean("enabled", false);
      this.interval = Math.max(30, c.getInt("interval", 3600));
      this.maxNormal = Math.max(1, c.getInt("maxNormal", 1));
      this.rareFrom = Math.max(1, Math.min(100, c.getInt("rareFrom", 80)));
      this.rareMax = Math.max(0, c.getInt("rareMax", 1));
      this.timer = this.enabled ? 60 : this.interval;
   }

   void save() {
      YamlConfiguration c = new YamlConfiguration();
      c.set("enabled", this.enabled);
      c.set("interval", this.interval);
      c.set("maxNormal", this.maxNormal);
      c.set("rareFrom", this.rareFrom);
      c.set("rareMax", this.rareMax);
      try {
         c.save(this.file());
      } catch (IOException e) {
         this.pl.getLogger().warning("auto.yml: " + e.getMessage());
      }
   }

   void setEnabled(boolean v) {
      this.enabled = v;
      this.timer = v ? 60 : this.interval;
      this.save();
   }

   int secondsLeft() {
      return this.timer;
   }

   void tick() {
      this.checkTimes();
      if (!this.enabled) {
         return;
      }
      if (--this.timer <= 0) {
         this.fire();
      }
   }

   /** Запуск по времени суток (поле times у ивента): если несколько на одно время - выбирается один по весу. */
   private void checkTimes() {
      LocalTime now = LocalTime.now();
      int minute = now.getHour() * 60 + now.getMinute();
      if (minute == this.lastMinute) {
         return;
      }
      this.lastMinute = minute;
      String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
      List<EventDef> list = new ArrayList<>();
      for (EventDef d : this.pl.events()) {
         if (d.times.contains(hm) && this.pl.canStart(d)) {
            list.add(d);
         }
      }
      EventDef pick = this.weighted(list);
      if (pick != null) {
         this.pl.startEvent(pick, -1, null);
      }
   }

   void fire() {
      this.timer = 30;
      int busy = this.pl.busyCount();
      if (busy >= this.maxNormal + this.rareMax) {
         return;
      }
      int rareBusy = 0;
      for (String n : this.pl.busyNames()) {
         EventDef d = this.pl.event(n);
         if (d != null && d.rarity >= this.rareFrom) {
            rareBusy++;
         }
      }
      int normalBusy = busy - rareBusy;
      List<EventDef> pool = new ArrayList<>();
      for (EventDef d : this.pl.events()) {
         if (!d.auto || !this.pl.canStart(d)) {
            continue;
         }
         boolean rare = d.rarity >= this.rareFrom;
         if (rare ? rareBusy >= this.rareMax : normalBusy >= this.maxNormal) {
            continue;
         }
         pool.add(d);
      }
      if (pool.size() > 1) {
         pool.removeIf(d -> d.name.equals(this.last));
      }
      EventDef pick = this.weighted(pool);
      if (pick == null) {
         return;
      }
      this.last = pick.name;
      if (this.pl.startEvent(pick, -1, null) == null) {
         this.timer = this.interval;
      }
   }

   private EventDef weighted(List<EventDef> list) {
      if (list.isEmpty()) {
         return null;
      }
      double sum = 0.0;
      for (EventDef d : list) {
         sum += 101 - d.rarity;
      }
      double t = ThreadLocalRandom.current().nextDouble() * sum;
      for (EventDef d : list) {
         t -= 101 - d.rarity;
         if (t <= 0.0) {
            return d;
         }
      }
      return list.get(list.size() - 1);
   }
}
