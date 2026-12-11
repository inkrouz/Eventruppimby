package ru.events;

import cn.nukkit.utils.Config;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * «Накат» ивентов: пока включён, раз в interval секунд сам запускает один обычный ивент из пула.
 * В пул входят обычные ивенты (не вечные и не постройки) с включённым флагом auto, точкой и лутом.
 * Редкость: вес = 101 - ценность мистика, плюс лимиты - сколько ивентов идёт одновременно
 * и сколько из них «редких» (ценность от rareFrom), чтобы лучшие мистики не шли пачкой.
 */
public final class AutoSpawn {
   private final EventsPlugin pl;
   private final File file;
   public boolean running;
   public int interval = 600;
   public int maxActive = 3;
   public int maxRare = 1;
   public int rareFrom = 70;
   private long nextAt;
   private String last = "";

   public AutoSpawn(EventsPlugin pl) {
      this.pl = pl;
      this.file = new File(pl.getDataFolder(), "auto.yml");
      Config c = new Config(this.file, Config.YAML);
      this.running = c.getBoolean("running", false);
      this.interval = Math.max(10, c.getInt("interval", 600));
      this.maxActive = Math.max(1, c.getInt("maxActive", 3));
      this.maxRare = Math.max(0, c.getInt("maxRare", 1));
      this.rareFrom = EventData.clampRarity(c.getInt("rareFrom", 70));
      if (this.running) {
         this.nextAt = System.currentTimeMillis() + 60000L;
      }
   }

   public void save() {
      Config c = new Config(this.file, Config.YAML);
      c.set("running", this.running);
      c.set("interval", this.interval);
      c.set("maxActive", this.maxActive);
      c.set("maxRare", this.maxRare);
      c.set("rareFrom", this.rareFrom);
      c.save();
   }

   static boolean poolType(EventData d) {
      return !d.eternal && !d.raid;
   }

   private static boolean hasLoot(EventData d) {
      for (LootSet s : d.sets) {
         if (!s.items.isEmpty()) {
            return true;
         }
      }
      return false;
   }

   /** ивент входит в накат и может запуститься */
   private boolean ready(EventData d) {
      return poolType(d) && d.auto && !this.pl.hasInstances(d) && !d.points.isEmpty() && hasLoot(d);
   }

   public int readyCount() {
      int n = 0;
      for (EventData d : this.pl.events.values()) {
         if (poolType(d) && d.auto && !d.points.isEmpty() && hasLoot(d)) {
            n++;
         }
      }
      return n;
   }

   private static int weight(EventData d) {
      return Math.max(1, 101 - d.rarity);
   }

   public void start(boolean immediate) {
      this.running = true;
      this.nextAt = System.currentTimeMillis() + (immediate ? 0L : this.interval * 1000L);
      this.save();
   }

   public void stop() {
      this.running = false;
      this.save();
   }

   /** изменили настройки: пересчитать время следующего запуска */
   public void applied() {
      if (this.running) {
         this.nextAt = System.currentTimeMillis() + this.interval * 1000L;
      }
      this.save();
   }

   public long secondsLeft() {
      return this.running ? Math.max(0L, (this.nextAt - System.currentTimeMillis() + 999L) / 1000L) : -1L;
   }

   /** раз в секунду */
   public void tick() {
      if (!this.running) {
         return;
      }
      long now = System.currentTimeMillis();
      if (now < this.nextAt) {
         return;
      }
      String res = this.spawnOne();
      // запустили - ждём интервал, упёрлись в лимиты или некого запускать - пробуем снова через 30 секунд
      this.nextAt = now + (res == null ? this.interval : 30) * 1000L;
   }

   /** запустить один ивент из пула; null - запущен, иначе причина отказа */
   public String spawnOne() {
      int act = 0;
      int rare = 0;
      for (ActiveEvent ev : new ArrayList<>(this.pl.active.values())) {
         if (poolType(ev.d)) {
            act++;
            if (ev.d.rarity >= this.rareFrom) {
               rare++;
            }
         }
      }
      if (act >= this.maxActive) {
         return "Сейчас уже идёт ивентов: " + act + " (лимит " + this.maxActive + ")";
      }
      List<EventData> list = new ArrayList<>();
      for (EventData d : this.pl.events.values()) {
         if (this.ready(d) && !(d.rarity >= this.rareFrom && rare >= this.maxRare)) {
            list.add(d);
         }
      }
      if (list.size() > 1) {
         list.removeIf(d -> d.name.equals(this.last));
      }
      if (list.isEmpty()) {
         return "Нет подходящих ивентов: включи их в списке, нужны точка и лут (лимит редких: " + this.maxRare + ")";
      }
      while (!list.isEmpty()) {
         int total = 0;
         for (EventData d : list) {
            total += weight(d);
         }
         int roll = ThreadLocalRandom.current().nextInt(total);
         int i = 0;
         while ((roll -= weight(list.get(i))) >= 0) {
            i++;
         }
         EventData d = list.remove(i);
         String err = this.pl.start(d, d.delay);
         if (err == null) {
            this.last = d.name;
            return null;
         }
         this.pl.getLogger().warning("[накат] " + d.name + ": " + err);
      }
      return "Ни один ивент не смог запуститься (причина в консоли)";
   }
}
