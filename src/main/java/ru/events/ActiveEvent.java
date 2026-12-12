package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.impl.BlockEntityChest;
import cn.nukkit.blockentity.BlockEntitySpawnable;
import cn.nukkit.entity.Entity;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.InventoryHolder;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.level.particle.FloatingTextParticle;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.scheduler.Task;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class ActiveEvent {
   static final int[][] DIRS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
   final EventsPlugin plugin;
   final EventData d;
   final Level level;
   final Structure st;
   final int ox;
   final int oy;
   final int oz;
   final int cx;
   final int cy;
   final int cz;
   String instKey;
   Structure backup;
   ActiveEvent.State state = ActiveEvent.State.PLACING;
   long openAt;
   long endAt;
   long bornAt = System.currentTimeMillis();
   long testLifeMs = 0L;
   long closeAt = 0L;
   int tickCount = 0;
   final List<ActiveEvent.Slot> slots = new ArrayList<>();
   final Map<String, ActiveEvent.Slot> cellMap = new HashMap<>();
   final List<int[]> saved = new ArrayList<>();
   final List<BlockEntity> created = new ArrayList<>();
   final List<Entity> mobs = new ArrayList<>();
   FloatingTextParticle mainHolo;
   final Map<String, Long> lastMenuOpen = new HashMap<>();

   public ActiveEvent(EventsPlugin pl, EventData d, Level lv, Structure st, int ox, int oy, int oz) {
      this.plugin = pl;
      this.d = d;
      this.level = lv;
      this.st = st;
      this.ox = ox;
      this.oy = oy;
      this.oz = oz;
      this.instKey = d.name;
      EventPoint f = d.points.get(0);
      this.cx = ox + f.x;
      this.cy = oy + f.y;
      this.cz = oz + f.z;
   }

   static String key(int x, int y, int z) {
      return x + ":" + y + ":" + z;
   }

   public static String fmt(long sec) {
      if (sec < 0L) {
         sec = 0L;
      }

      long h = sec / 3600L;
      long m = sec % 3600L / 60L;
      long s = sec % 60L;
      return h > 0L ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
   }

   private String cfg(String k) {
      return this.plugin.getConfig().getString(k, "");
   }

   private String cfgd(String k, String def) {
      return this.plugin.getConfig().getString(k, def);
   }

   public boolean isBlockMode() {
      return this.d.eternal && this.d.mode == 1;
   }

   public boolean isRaid() {
      return this.d.raid && !this.d.eternal;
   }

   public int openedCount() {
      int n = 0;

      for (ActiveEvent.Slot s : this.slots) {
         if (s.done) {
            n++;
         }
      }

      return n;
   }

   public int slotCount() {
      return this.slots.size();
   }

   private static String typeOf(int id) {
      if (id == 130) {
         return "EnderChest";
      } else if (EventPoint.kindOf(id) == 1) {
         return "Chest";
      } else {
         return id == 458 ? "Barrel" : "ShulkerBox";
      }
   }

   public boolean inside(Level l, int x, int y, int z) {
      return this.st != null
         && l == this.level
         && this.st.contains(x - this.ox, y - this.oy, z - this.oz);
   }

   public boolean protects(Level l, int x, int y, int z) {
      if (l != this.level) {
         return false;
      } else if (!this.inside(l, x, y, z) && !this.cellMap.containsKey(key(x, y, z))) {
         int r = this.d.protectRadius;
         if (r <= 0) {
            return false;
         } else {
            long rr = (long)r * (long)r;
            long dx = (long)(x - this.cx);
            long dy = (long)(y - this.cy);
            long dz = (long)(z - this.cz);
            if (dx * dx + dy * dy + dz * dz <= rr) {
               return true;
            } else {
               for (ActiveEvent.Slot s : this.slots) {
                  dx = (long)(x - s.x);
                  dy = (long)(y - s.y);
                  dz = (long)(z - s.z);
                  if (dx * dx + dy * dy + dz * dz <= rr) {
                     return true;
                  }
               }

               return false;
            }
         }
      } else {
         return true;
      }
   }

   public ActiveEvent.Slot slotAt(Block b) {
      return this.slotAtPos(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ());
   }

   public ActiveEvent.Slot slotAtPos(Level l, int x, int y, int z) {
      return l != this.level ? null : this.cellMap.get(key(x, y, z));
   }

   private void announce(String path, String time) {
      if (this.d.announce && !this.d.eternal) {
         List<String> lines = this.plugin.getConfig().getStringList(path);
         List<String> out = new ArrayList<>();
         if (lines.isEmpty()) {
            String one = this.cfg(path);
            if (one.isEmpty()) {
               one = "§6§lИВЕНТ §r{title} §7координаты: §f{x} {y} {z} §7(§e{time}§7)";
            }

            out.add(this.plugin.fill(one, this, time));
         } else {
            for (String l : lines) {
               out.add(this.plugin.fill(l, this, time));
            }
         }

         this.plugin.getServer().broadcastMessage(String.join("\n", out));
      }
   }

   private void announceRaid(String path, String[] defaults) {
      if (this.d.announce) {
         List<String> lines = this.plugin.getConfig().getStringList(path);
         List<String> src = lines.isEmpty() ? Arrays.asList(defaults) : lines;
         List<String> out = new ArrayList<>();

         for (String l : src) {
            out.add(this.plugin.fill(l, this, "00:00"));
         }

         this.plugin.getServer().broadcastMessage(String.join("\n", out));
      }
   }

   public void onPlaced(int delaySec) {
      try {
         this.arm();
      } catch (Throwable t) {
         this.plugin.getLogger().error("[" + this.d.name + "] ошибка расстановки", t);
      }
      if (this.isBlockMode()) {
         this.state = ActiveEvent.State.OPEN;
         this.tick();
      } else if (this.isRaid()) {
         this.state = ActiveEvent.State.OPEN;
         this.spawnMobs(false);
         this.announceRaid(
            "messages.raid-spawn",
            new String[]{
               "",
               "§8§l▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
               "  §6§lПОСТРОЙКА §r{title}",
               "",
               "  §7Координаты: §f{x} {y} {z}",
               "  §7Нужен секретный ключ",
               "§8§l▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
               ""
            }
         );
         this.tick();
      } else {
         this.openAt = System.currentTimeMillis() + (long)delaySec * 1000L;
         this.state = ActiveEvent.State.COUNTDOWN;
         this.spawnMobs(false);
         this.announce("messages.start", fmt((long)delaySec));
         this.tick();
      }
   }

   private void save(int x, int y, int z) {
      this.saved.add(new int[]{x, y, z, this.level.getBlockIdAt(x, y, z), this.level.getBlockDataAt(x, y, z)});
   }

   private BlockEntity ensureBE(String type, int facing, int x, int y, int z) {
      BlockEntity be = this.level.getBlockEntity(new Vector3((double)x, (double)y, (double)z));
      if (be != null) {
         return be;
      } else {
         CompoundTag nbt = new CompoundTag().putList(new ListTag("Items")).putString("id", type).putInt("x", x).putInt("y", y).putInt("z", z);
         if ("ShulkerBox".equals(type)) {
            int f = facing >= 1 && facing <= 5 ? facing : 1;
            nbt.putByte("facing", f);
         }

         be = BlockEntity.createBlockEntity(type, this.level.getChunk(x >> 4, z >> 4), nbt);
         if (be != null) {
            this.created.add(be);
         }

         return be;
      }
   }

   private void clearAbove(int x, int y, int z, Set<String> used) {
      if (!used.contains(key(x, y + 1, z))) {
         Block up = this.level.getBlock(new Vector3((double)x, (double)(y + 1), (double)z));
         if (up.getId() != 0 && !up.isTransparent()) {
            this.save(x, y + 1, z);
            this.level.setBlock(new Vector3((double)x, (double)(y + 1), (double)z), Block.get(0), true, false);
         }
      }
   }

   private void armBlocks() {
      for (EventPoint p : this.d.points) {
         ActiveEvent.Slot s = new ActiveEvent.Slot();
         s.p = p;
         s.x = this.ox + p.x;
         s.y = this.oy + p.y;
         s.z = this.oz + p.z;
         s.hits = Math.max(1, this.d.hits);
         this.cellMap.put(key(s.x, s.y, s.z), s);
         this.slots.add(s);
         if (this.level.getBlockIdAt(s.x, s.y, s.z) != p.id || this.level.getBlockDataAt(s.x, s.y, s.z) != p.meta) {
            this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(p.id, p.meta), true, false);
         }
      }
   }

   private void armRaid() {
      Set<String> used = new HashSet<>();

      for (EventPoint p : this.d.points) {
         used.add(key(this.ox + p.x, this.oy + p.y, this.oz + p.z));
      }

      for (EventPoint p : this.d.points) {
         if (p.hasBE()) {
            ActiveEvent.Slot s = new ActiveEvent.Slot();
            s.p = p;
            s.x = this.ox + p.x;
            s.y = this.oy + p.y;
            s.z = this.oz + p.z;
            this.cellMap.put(key(s.x, s.y, s.z), s);
            this.slots.add(s);
            if (this.level.getBlockIdAt(s.x, s.y, s.z) != p.id || this.level.getBlockDataAt(s.x, s.y, s.z) != p.meta) {
               this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(p.id, p.meta), true, false);
            }

            s.be = this.ensureBE(typeOf(p.id), p.extra, s.x, s.y, s.z);
            if (p.isChest()) {
               for (int[] dd : DIRS) {
                  int nx = s.x + dd[0];
                  int nz = s.z + dd[1];
                  if (!used.contains(key(nx, s.y, nz)) && this.level.getBlockIdAt(nx, s.y, nz) == p.id) {
                     used.add(key(nx, s.y, nz));
                     this.cellMap.put(key(nx, s.y, nz), s);
                     s.px = nx;
                     s.pz = nz;
                     s.has = true;
                     s.be2 = this.ensureBE("Chest", -1, nx, s.y, nz);
                     if (s.be instanceof BlockEntityChest && s.be2 instanceof BlockEntityChest) {
                        ((BlockEntityChest)s.be).pairWith((BlockEntityChest)s.be2);
                     }
                     break;
                  }
               }
            }

            if (p.isContainer()) {
               this.fillReal(s);
            }
         }
      }

      this.respawnAll();
      this.later(2);
      this.later(10);
      this.later(40);
   }

   private void fillReal(ActiveEvent.Slot s) {
      BlockEntity be = this.level.getBlockEntity(new Vector3((double)s.x, (double)s.y, (double)s.z));
      if (be instanceof InventoryHolder) {
         Inventory inv = ((InventoryHolder)be).getInventory();
         inv.clearAll();
         int size = inv.getSize();
         List<Integer> idx = new ArrayList<>();

         for (int i = 0; i < size; i++) {
            idx.add(i);
         }

         Collections.shuffle(idx);
         List<Item> items = this.roll(size);

         for (int i = 0; i < items.size(); i++) {
            inv.setItem(idx.get(i), items.get(i));
         }
      }
   }

   private void arm() {
      if (this.isBlockMode()) {
         this.armBlocks();
      } else if (this.isRaid()) {
         this.armRaid();
      } else {
         Set<String> used = new HashSet<>();

         for (EventPoint p : this.d.points) {
            used.add(key(this.ox + p.x, this.oy + p.y, this.oz + p.z));
         }

         for (EventPoint p : this.d.points) {
            ActiveEvent.Slot s = new ActiveEvent.Slot();
            s.p = p;
            s.x = this.ox + p.x;
            s.y = this.oy + p.y;
            s.z = this.oz + p.z;
            this.save(s.x, s.y, s.z);
            this.cellMap.put(key(s.x, s.y, s.z), s);
            this.slots.add(s);
            if (this.level.getBlockIdAt(s.x, s.y, s.z) != p.id || this.level.getBlockDataAt(s.x, s.y, s.z) != p.meta) {
               this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(p.id, p.meta), true, false);
            }

            if (p.hasBE()) {
               s.be = this.ensureBE(typeOf(p.id), p.extra, s.x, s.y, s.z);
               if (!this.d.eternal && (p.isChest() || EventPoint.isShulker(p.id))) {
                  this.clearAbove(s.x, s.y, s.z, used);
               }

               if (p.isChest()) {
                  for (int[] dd : DIRS) {
                     int nx = s.x + dd[0];
                     int nz = s.z + dd[1];
                     if (!used.contains(key(nx, s.y, nz)) && this.level.getBlockIdAt(nx, s.y, nz) == p.id) {
                        used.add(key(nx, s.y, nz));
                        this.cellMap.put(key(nx, s.y, nz), s);
                        s.px = nx;
                        s.pz = nz;
                        s.has = true;
                        s.be2 = this.ensureBE("Chest", -1, nx, s.y, nz);
                        if (!this.d.eternal) {
                           this.clearAbove(nx, s.y, nz, used);
                        }

                        if (s.be instanceof BlockEntityChest && s.be2 instanceof BlockEntityChest) {
                           ((BlockEntityChest)s.be).pairWith((BlockEntityChest)s.be2);
                        }
                        break;
                     }
                  }
               }
            }
         }

         this.respawnAll();
         this.later(2);
         this.later(10);
         this.later(40);
      }
   }

   private void later(int ticks) {
      this.plugin.getServer().getScheduler().scheduleDelayedTask(this.plugin, new Task() {
         public void onRun(int t) {
            if (ActiveEvent.this.state != ActiveEvent.State.RESTORING) {
               ActiveEvent.this.respawnAll();
            }
         }
      }, ticks);
   }

   private static void spawnAll(BlockEntity be) {
      if (be instanceof BlockEntitySpawnable && !be.closed) {
         ((BlockEntitySpawnable)be).spawnToAll();
      }
   }

   private static void spawnTo(BlockEntity be, Player p) {
      if (be instanceof BlockEntitySpawnable && !be.closed) {
         ((BlockEntitySpawnable)be).spawnTo(p);
      }
   }

   private void respawnAll() {
      for (ActiveEvent.Slot s : this.slots) {
         spawnAll(s.be);
         spawnAll(s.be2);
      }
   }

   private void sendTo(Player p, ActiveEvent.Slot s) {
      spawnTo(s.be, p);
      spawnTo(s.be2, p);
   }

   public void touch(final Player p, final ActiveEvent.Slot s) {
      this.sendTo(p, s);

      for (int t : new int[]{2, 10}) {
         this.plugin.getServer().getScheduler().scheduleDelayedTask(this.plugin, new Task() {
            public void onRun(int tick) {
               if (ActiveEvent.this.state != ActiveEvent.State.RESTORING && p.isOnline()) {
                  ActiveEvent.this.sendTo(p, s);
               }
            }
         }, t);
      }
   }

   public void openMenu(Player p, ActiveEvent.Slot s) {
      if (this.state == ActiveEvent.State.OPEN) {
         FakeChest m = s.menu;
         if (m == null) {
            p.sendMessage("§6[Event] §f§cОкно сейчас недоступно");
         } else {
            long now = System.currentTimeMillis();
            Long last = this.lastMenuOpen.get(p.getName());
            if (last == null || now - last >= 1500L) {
               this.lastMenuOpen.put(p.getName(), now);
               if (m.isShownTo(p)) {
                  m.forceClose(p);
               }

               this.plugin.bypass = p;

               try {
                  m.show(p);
               } finally {
                  this.plugin.bypass = null;
               }
            }
         }
      }
   }

   public boolean tryOpen(Player p, ActiveEvent.Slot s) {
      if (s.done) {
         return true;
      } else {
         Item hand = p.getInventory().getItemInHand();
         if (!this.plugin.isKey(hand, this.d)) {
            this.plugin.hint(p, this.cfgd("messages.raid-need-key", "§cНужен секретный ключ (возьми его в руку)"));
            return false;
         } else {
            if (this.d.keyConsume) {
               hand.setCount(hand.getCount() - 1);
               p.getInventory().setItemInHand(hand.getCount() > 0 ? hand : Item.get(0));
            }

            s.done = true;
            this.plugin.hint(p, this.cfgd("messages.raid-opened", "§aЗамок открыт!"));
            return true;
         }
      }
   }

   public void openEnder(Player p, ActiveEvent.Slot s) {
      if (s.done) {
         this.plugin.hint(p, this.cfgd("messages.raid-empty", "§7Уже открыто"));
      } else if (this.tryOpen(p, s)) {
         Vector3 drop = new Vector3((double)s.x + 0.5, (double)s.y + 1.0, (double)s.z + 0.5);

         for (Item it : this.roll(54)) {
            this.level.dropItem(drop, it);
         }
      }
   }

   public void openReal(Player p, ActiveEvent.Slot s) {
      BlockEntity be = this.level.getBlockEntity(new Vector3((double)s.x, (double)s.y, (double)s.z));
      if (be instanceof InventoryHolder) {
         this.plugin.bypass = p;

         try {
            p.addWindow(((InventoryHolder)be).getInventory());
         } finally {
            this.plugin.bypass = null;
         }
      }
   }

   private void tickRaid() {
      long now = System.currentTimeMillis();
      boolean all = !this.slots.isEmpty();

      for (ActiveEvent.Slot s : this.slots) {
         if (!s.done) {
            all = false;
         }
      }

      if (all && this.closeAt == 0L) {
         this.closeAt = now + (long)Math.max(1, this.d.closeAfter) * 1000L;
      }

      if (this.closeAt > 0L && now >= this.closeAt) {
         this.finish(false);
      } else if (this.d.maxLife > 0 && now >= this.bornAt + (long)this.d.maxLife * 1000L) {
         this.finish(false);
      } else if (this.testLifeMs > 0L && now >= this.bornAt + this.testLifeMs) {
         this.finish(false);
      } else {
         String title = this.plugin.fill(this.cfgd("hologram.raid-title", "{title}"), this, "00:00");
         String text;
         if (this.closeAt > 0L) {
            text = this.cfgd("hologram.raid-closing", "§7Постройка исчезнет через: §e{time}").replace("{time}", fmt((this.closeAt - now + 999L) / 1000L));
         } else {
            text = this.cfgd("hologram.raid-locked", "§cЗакрыто §7- нужен ключ") + " §7(" + this.openedCount() + "/" + this.slotCount() + ")";
         }

         this.holoMain("raid", title, text);
         this.updateMobs();
      }
   }

   private void updateBlockHolo(ActiveEvent.Slot s, long now) {
      if (s.broken) {
         if (this.plugin.getConfig().getBoolean("hologram.block-show-timer", false)) {
            String title = this.plugin.fill(this.cfgd("hologram.block-title", "{title}"), this, "00:00");
            String text = this.cfgd("hologram.block-respawn-text", "§7Появится через: §e{time}").replace("{time}", fmt((s.respawnAt - now + 999L) / 1000L));
            this.holo("respawn", s, title, text);
         } else {
            this.removeHolo(s);
         }
      } else {
         String title = this.plugin.fill(this.cfgd("hologram.block-title", "{title}"), this, "00:00");
         String text = this.cfgd("hologram.block-hits-text", "§7Осталось сломать: §e{hits}").replace("{hits}", String.valueOf(s.hits));
         this.holo("block", s, title, text);
      }
   }

   private void laterBlockHolo(final ActiveEvent.Slot s) {
      for (int t : new int[]{3, 12}) {
         this.plugin.getServer().getScheduler().scheduleDelayedTask(this.plugin, new Task() {
            public void onRun(int tick) {
               if (ActiveEvent.this.state != ActiveEvent.State.RESTORING) {
                  ActiveEvent.this.updateBlockHolo(s, System.currentTimeMillis());
               }
            }
         }, t);
      }
   }

   private void respawnBlock(ActiveEvent.Slot s) {
      s.broken = false;
      s.hits = Math.max(1, this.d.hits);
      s.lastHit.clear();
      this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(s.p.id, s.p.meta), true, false);
      this.updateBlockHolo(s, System.currentTimeMillis());
      this.laterBlockHolo(s);
   }

   private void tickBlocks() {
      long now = System.currentTimeMillis();

      for (ActiveEvent.Slot s : this.slots) {
         try {
            if (s.broken && now >= s.respawnAt) {
               this.respawnBlock(s);
            }

            this.updateBlockHolo(s, now);
         } catch (Exception var6) {
            this.plugin.getLogger().error("[" + this.d.name + "] блок: " + var6, var6);
         }
      }
   }

   private void healBlocks() {
      for (ActiveEvent.Slot s : this.slots) {
         if (this.level.isChunkLoaded(s.x >> 4, s.z >> 4)) {
            int id = this.level.getBlockIdAt(s.x, s.y, s.z);
            if (s.broken) {
               if (id != this.d.replaceId) {
                  this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(this.d.replaceId, 0), true, false);
               }
            } else if (id != s.p.id) {
               this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(s.p.id, s.p.meta), true, false);
            }
         }
      }
   }

   public void hit(Player p, ActiveEvent.Slot s) {
      if (this.isBlockMode() && !s.broken && this.state == ActiveEvent.State.OPEN) {
         long now = System.currentTimeMillis();
         long cd = (long)this.plugin.getConfig().getInt("hit-cooldown-ms", 250);
         Long last = s.lastHit.get(p.getName());
         if (last == null || now - last >= cd) {
            s.lastHit.put(p.getName(), now);
            s.hits--;
            if (s.hits > 0) {
               this.plugin.hint(p, this.cfgd("messages.block-hit", "§7Осталось ударов: §e{hits}").replace("{hits}", String.valueOf(s.hits)));
               this.updateBlockHolo(s, now);
            } else {
               s.broken = true;
               s.respawnAt = now + (long)Math.max(1, this.d.respawn) * 1000L;
               this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(this.d.replaceId, 0), true, true);
               this.removeHolo(s);
               Vector3 drop = new Vector3((double)s.x + 0.5, (double)s.y + 1.0, (double)s.z + 0.5);

               for (Item it : this.roll(54)) {
                  this.level.dropItem(drop, it);
               }

               this.plugin.hint(p, this.cfgd("messages.block-reward", "§aТы добыл ресурсы!"));
               this.laterBlockHolo(s);
            }
         }
      }
   }

   private void heal() {
      for (ActiveEvent.Slot s : this.slots) {
         if (this.level.isChunkLoaded(s.x >> 4, s.z >> 4)) {
            if (this.level.getBlockIdAt(s.x, s.y, s.z) != s.p.id) {
               this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(s.p.id, s.p.meta), true, false);
            }

            if (s.p.hasBE()) {
               BlockEntity be = this.level.getBlockEntity(new Vector3((double)s.x, (double)s.y, (double)s.z));
               if (be == null) {
                  s.be = this.ensureBE(typeOf(s.p.id), s.p.extra, s.x, s.y, s.z);
                  spawnAll(s.be);
               } else if (s.be != be) {
                  s.be = be;
               }
            }
         }
      }
   }

   static long secondsTo(long at) {
      return Math.max(0L, (at - System.currentTimeMillis() + 999L) / 1000L);
   }

   /** когда открытый ивент закончится (для табло) или 0, если срока нет */
   long hudEndAt() {
      if (this.isBlockMode()) {
         return 0L;
      }
      if (!this.isRaid()) {
         return this.endAt;
      }
      if (this.closeAt > 0L) {
         return this.closeAt;
      }
      return this.d.maxLife > 0 ? this.bornAt + (long)this.d.maxLife * 1000L : 0L;
   }

   /** чистит лут в настоящих сундуках постройки, чтобы его не забрали без ключа после конца ивента */
   private void wipeRaidChests() {
      if (!this.isRaid()) {
         return;
      }
      for (ActiveEvent.Slot s : this.slots) {
         if (s.p.isContainer()) {
            BlockEntity be = this.level.getBlockEntity(new Vector3((double)s.x, (double)s.y, (double)s.z));
            if (be instanceof InventoryHolder) {
               Inventory inv = ((InventoryHolder)be).getInventory();
               for (Player p : new ArrayList<>(inv.getViewers())) {
                  p.removeWindow(inv);
               }
               inv.clearAll();
            }
         }
      }
   }

   /** сколько целых (не сломанных) блоков в режиме блоков */
   int hudBlocksLeft() {
      int n = 0;

      for (ActiveEvent.Slot s : this.slots) {
         if (!s.broken) {
            n++;
         }
      }

      return n;
   }

   /** Строки табло в углу экрана для текущего состояния ивента или null, если показывать нечего. */
   String[] hudLinesNow() {
      // выключатель табло в настройках самого ивента
      if (!this.d.hud) {
         return null;
      }

      if (this.state == ActiveEvent.State.PLACING || this.state == ActiveEvent.State.RESTORING) {
         return null;
      }

      long now = System.currentTimeMillis();
      String key;
      String time = "";
      if (this.isBlockMode()) {
         key = "blocks";
      } else if (this.isRaid()) {
         if (this.closeAt > 0L) {
            key = "raid-closing";
            time = fmt((this.closeAt - now + 999L) / 1000L);
         } else {
            key = "raid";
         }
      } else if (this.state == ActiveEvent.State.COUNTDOWN) {
         key = "countdown";
         time = fmt((this.openAt - now + 999L) / 1000L);
      } else {
         key = "open";
         time = fmt((this.endAt - now + 999L) / 1000L);
      }

      return this.plugin.hudLines(this, key, time);
   }

   public void tick() {
      this.tickCount++;
      if (this.state == ActiveEvent.State.PLACING && System.currentTimeMillis() - this.bornAt > 120000L) {
         this.finish(false);
      } else if (this.isBlockMode()) {
         if (this.tickCount % 10 == 0) {
            this.healBlocks();
         }

         this.tickBlocks();
      } else if (this.isRaid()) {
         this.tickRaid();
      } else {
         if (this.d.eternal && this.tickCount % 10 == 0) {
            this.heal();
         }

         long now = System.currentTimeMillis();
         if (this.state == ActiveEvent.State.COUNTDOWN) {
            if (now < this.openAt) {
               String t = fmt((this.openAt - now + 999L) / 1000L);
               this.holoMain("countdown", this.plugin.fill(this.cfg("hologram.countdown-title"), this, t), this.plugin.fill(this.cfg("hologram.countdown-text"), this, t));
               this.updateMobs();
               return;
            }

            this.open();
            now = System.currentTimeMillis();
         }

         if (this.state == ActiveEvent.State.OPEN) {
            boolean all = true;

            for (ActiveEvent.Slot s : this.slots) {
               if (!s.done && (s.menu == null || s.menu.getContents().isEmpty())) {
                  s.done = true;
               }

               if (!s.done) {
                  all = false;
               }
            }

            if (now >= this.endAt || this.d.finishWhenEmpty && all) {
               if (this.d.eternal) {
                  this.endCycle();
               } else {
                  this.finish(false);
               }

               return;
            }

            if (all) {
               this.removeMainHolo();
            } else {
               String t = fmt((this.endAt - now + 999L) / 1000L);
               this.holoMain("open", this.plugin.fill(this.cfg("hologram.open-title"), this, t), this.plugin.fill(this.cfg("hologram.open-text"), this, t));
            }

            this.updateMobs();
         }
      }
   }

   private void open() {
      this.endAt = System.currentTimeMillis() + (long)this.d.duration * 1000L;

      for (ActiveEvent.Slot s : this.slots) {
         this.fillMenu(s);
      }

      this.state = ActiveEvent.State.OPEN;
      this.respawnAll();
      this.spawnMobs(true);
      this.announce("messages.open", fmt((long)this.d.duration));
   }

   private void endCycle() {
      this.closeMenus();
      this.killMobs();

      for (ActiveEvent.Slot s : this.slots) {
         s.done = false;
      }

      this.openAt = System.currentTimeMillis() + (long)Math.max(1, this.d.delay) * 1000L;
      this.state = ActiveEvent.State.COUNTDOWN;
      this.spawnMobs(false);
      this.respawnAll();
   }

   public void finish(boolean sync) {
      if (this.d.eternal) {
         this.finishEternal();
      } else if (this.state != ActiveEvent.State.RESTORING) {
         this.state = ActiveEvent.State.RESTORING;
         this.removeMainHolo();

         for (ActiveEvent.Slot s : this.slots) {
            this.removeHolo(s);
         }

         this.closeMenus();
         this.killMobs();
         this.wipeRaidChests();

         for (BlockEntity be : this.created) {
            if (be instanceof InventoryHolder) {
               Inventory inv = ((InventoryHolder)be).getInventory();

               for (Player p : new ArrayList<>(inv.getViewers())) {
                  p.removeWindow(inv);
               }

               inv.clearAll();
            }

            if (!be.closed) {
               be.close();
            }
         }

         this.created.clear();

         for (int i = this.saved.size() - 1; i >= 0; i--) {
            int[] v = this.saved.get(i);
            if (this.level.getBlockIdAt(v[0], v[1], v[2]) != v[3] || this.level.getBlockDataAt(v[0], v[1], v[2]) != v[4]) {
               this.level.setBlock(new Vector3((double)v[0], (double)v[1], (double)v[2]), Block.get(v[3], v[4]), true, false);
            }
         }

         String name = this.instKey;
         Runnable done = () -> {
            this.plugin.backupFile(name).delete();
            this.plugin.active.remove(name);
            if (!sync) {
               if (this.isRaid()) {
                  this.announceRaid("messages.raid-end", new String[]{"", "  §c§lПостройка §r{title}§c исчезла", ""});
               } else {
                  this.announce("messages.end", "00:00");
               }
            }
         };
         if (this.backup == null) {
            done.run();
         } else {
            if (sync) {
               this.backup.placeNow(this.level, this.ox, this.oy, this.oz);
               done.run();
            } else {
               this.backup.placeAsync(this.plugin, this.level, this.ox, this.oy, this.oz, this.plugin.getConfig().getInt("blocks-per-tick", 4000), done);
            }
         }
      }
   }

   private void finishEternal() {
      if (this.state != ActiveEvent.State.RESTORING) {
         this.state = ActiveEvent.State.RESTORING;
         this.removeMainHolo();

         for (ActiveEvent.Slot s : this.slots) {
            this.removeHolo(s);
         }

         if (this.isBlockMode()) {
            for (ActiveEvent.Slot s : this.slots) {
               if (s.broken) {
                  this.level.setBlock(new Vector3((double)s.x, (double)s.y, (double)s.z), Block.get(s.p.id, s.p.meta), true, false);
               }
            }
         }

         this.closeMenus();
         this.killMobs();
         this.wipeRaidChests();
         this.plugin.active.remove(this.instKey);
      }
   }

   private List<Item> roll(int max) {
      ThreadLocalRandom r = ThreadLocalRandom.current();
      List<Item> res = new ArrayList<>();

      for (LootSet set : this.d.sets) {
         if (!set.items.isEmpty() && !(r.nextDouble() * 100.0 >= set.chance)) {
            for (int k = 0; k < Math.max(1, set.rolls); k++) {
               if (!set.one) {
                  for (LootEntry e : set.items) {
                     if (r.nextDouble() * 100.0 < e.chance) {
                        res.add(e.toItem());
                     }
                  }
               } else {
                  double total = 0.0;

                  for (LootEntry ex : set.items) {
                     total += Math.max(0.0, ex.chance);
                  }

                  if (!(total <= 0.0)) {
                     double x = r.nextDouble() * total;

                     for (LootEntry ex : set.items) {
                        x -= Math.max(0.0, ex.chance);
                        if (x < 0.0) {
                           res.add(ex.toItem());
                           break;
                        }
                     }
                  }
               }
            }
         }
      }

      if (res.isEmpty()) {
         List<LootEntry> all = new ArrayList<>();

         for (LootSet setx : this.d.sets) {
            all.addAll(setx.items);
         }

         if (!all.isEmpty()) {
            res.add(all.get(r.nextInt(all.size())).toItem());
         }
      }

      while (res.size() > max) {
         res.remove(res.size() - 1);
      }

      return res;
   }

   private void fillMenu(ActiveEvent.Slot s) {
      this.closeMenu(s);
      String title = this.plugin.fill(this.cfgd("menu-title", "{title}"), this, "00:00");
      FakeChest m = FakeChest.create(this.plugin, title);
      int size = m.getSize();
      List<Integer> idx = new ArrayList<>();

      for (int i = 0; i < size; i++) {
         idx.add(i);
      }

      Collections.shuffle(idx);
      List<Item> items = this.roll(size);

      for (int i = 0; i < items.size(); i++) {
         m.setItem(idx.get(i), items.get(i));
      }

      s.menu = m;
   }

   private void closeMenu(ActiveEvent.Slot s) {
      FakeChest m = s.menu;
      if (m != null) {
         s.menu = null;

         for (Player p : new ArrayList<>(this.plugin.getServer().getOnlinePlayers().values())) {
            if (m.isShownTo(p)) {
               m.forceClose(p);
            }
         }

         m.clearAll();
      }
   }

   private void closeMenus() {
      for (ActiveEvent.Slot s : this.slots) {
         this.closeMenu(s);
      }
   }

   private Vector3 findSpawn(double r) {
      ThreadLocalRandom rnd = ThreadLocalRandom.current();

      for (int t = 0; t < 15; t++) {
         double ang = rnd.nextDouble() * Math.PI * 2.0;
         double dist = rnd.nextDouble() * r;
         int x = (int)Math.floor((double)this.cx + 0.5 + Math.cos(ang) * dist);
         int z = (int)Math.floor((double)this.cz + 0.5 + Math.sin(ang) * dist);

         for (int y = this.cy + 3; y >= this.cy - 3; y--) {
            if (this.level.getBlockIdAt(x, y, z) == 0
               && this.level.getBlockIdAt(x, y + 1, z) == 0
               && this.level.getBlock(new Vector3((double)x, (double)(y - 1), (double)z)).isSolid()) {
               return new Vector3((double)x + 0.5, (double)y, (double)z + 0.5);
            }
         }
      }

      return new Vector3((double)this.cx + 0.5, (double)(this.cy + 1), (double)this.cz + 0.5);
   }

   private String label(MobDef m, Entity e) {
      return m.name + "\n§c❤ " + (int)Math.ceil((double)e.getHealth()) + "§7/§c" + e.getMaxHealth();
   }

   private void spawnMobs(boolean onOpen) {
      for (MobDef m : this.d.mobs) {
         if (m.onOpen == onOpen) {
            for (int i = 0; i < m.count; i++) {
               Vector3 v = this.findSpawn(m.radius);
               Entity e = null;

               try {
                  e = Entity.createEntity(m.type, new Position(v.x, v.y, v.z, this.level), new Object[0]);
               } catch (Exception var8) {
               }

               if (e == null) {
                  this.plugin.getLogger().warning("[" + this.d.name + "] неизвестный моб: " + m.type);
                  break;
               }

               e.setMaxHealth((int)Math.max(1.0, m.hp));
               e.setHealth((float)m.hp);
               e.setScale((float)m.scale);
               e.setNameTagVisible(true);
               e.setNameTagAlwaysVisible(true);
               e.setNameTag(this.label(m, e));
               e.setCanBeSavedWithChunk(false);
               e.spawnToAll();
               this.mobs.add(e);
               this.plugin.mobIndex.put(e.getId(), m);
            }
         }
      }
   }

   private void updateMobs() {
      Iterator<Entity> it = this.mobs.iterator();

      while (it.hasNext()) {
         Entity e = it.next();
         MobDef m = this.plugin.mobIndex.get(e.getId());
         if (!e.closed && e.isAlive() && m != null) {
            e.setNameTag(this.label(m, e));
         } else {
            this.plugin.mobIndex.remove(e.getId());
            it.remove();
         }
      }
   }

   private void killMobs() {
      for (Entity e : this.mobs) {
         this.plugin.mobIndex.remove(e.getId());
         if (!e.closed) {
            e.close();
         }
      }

      this.mobs.clear();
   }

   private Player[] players() {
      return this.level.getPlayers().values().toArray(new Player[0]);
   }

   private Player[] nearby(Vector3 pos) {
      List<Player> list = new ArrayList<>();

      for (Player p : this.level.getPlayers().values()) {
         double dx = p.x - pos.x;
         double dy = p.y - pos.y;
         double dz = p.z - pos.z;
         if (dx * dx + dy * dy + dz * dz <= 9216.0) {
            list.add(p);
         }
      }

      return list.toArray(new Player[0]);
   }

   private Vector3 holoPos(ActiveEvent.Slot s) {
      if (this.d.hasHolo) {
         return new Vector3((double)this.ox + this.d.holoRX, (double)this.oy + this.d.holoRY, (double)this.oz + this.d.holoRZ);
      } else {
         double hx = (double)(s.x + (s.has ? s.px : s.x)) / 2.0 + 0.5;
         double hz = (double)(s.z + (s.has ? s.pz : s.z)) / 2.0 + 0.5;
         return new Vector3(hx, (double)s.y + this.d.holoHeight, hz);
      }
   }

   private FloatingTextParticle showHolo(Vector3 pos, FloatingTextParticle old, String title, String text) {
      FloatingTextParticle fresh = new FloatingTextParticle(pos, title, text);
      this.level.addParticle(fresh, this.nearby(pos));
      if (old != null) {
         old.setInvisible(true);
         this.level.addParticle(old, this.players());
      }

      return fresh;
   }

   private FloatingTextParticle styled(String state, ActiveEvent.Slot s, FloatingTextParticle old, String title, String text) {
      cn.nukkit.utils.Config h = Holo.cfg(this.plugin, this.d.name);
      if (h.getBoolean(state + ".custom", false)) {
         long until = state.equals("countdown") ? this.openAt : state.equals("open") ? this.endAt : state.equals("respawn") ? s.respawnAt : this.closeAt;
         String time = fmt(Math.max(0L, (until - System.currentTimeMillis() + 999L) / 1000L));
         String[] l = h.getString(state + ".text", "").replace("{title}", this.d.title).replace("{time}", time)
            .replace("{hits}", String.valueOf(s.hits)).split("\\|", 2);
         title = l[0];
         text = l.length > 1 ? l[1].replace("|", "\n") : "";
      }
      Vector3 pos = this.holoPos(s).add(0, h.getDouble(state + ".height", 0), 0);
      return this.showHolo(pos, old, title, text);
   }

   private void holoMain(String state, String title, String text) {
      if (!this.slots.isEmpty()) {
         if (!Holo.cfg(this.plugin, this.d.name).getBoolean(state + ".show", true)) {
            this.removeMainHolo();
         } else {
            this.mainHolo = this.styled(state, this.slots.get(0), this.mainHolo, title, text);
         }
      }
   }

   private void removeMainHolo() {
      if (this.mainHolo != null) {
         this.mainHolo.setInvisible(true);
         this.level.addParticle(this.mainHolo, this.players());
         this.mainHolo = null;
      }
   }

   private void holo(String state, ActiveEvent.Slot s, String title, String text) {
      if (!Holo.cfg(this.plugin, this.d.name).getBoolean(state + ".show", true)) {
         this.removeHolo(s);
      } else {
         s.holo = this.styled(state, s, s.holo, title, text);
      }
   }

   private void removeHolo(ActiveEvent.Slot s) {
      if (s.holo != null) {
         s.holo.setInvisible(true);
         this.level.addParticle(s.holo, this.players());
         s.holo = null;
      }
   }

   static class Slot {
      EventPoint p;
      int x;
      int y;
      int z;
      int px;
      int pz;
      boolean has;
      boolean done;
      FakeChest menu;
      BlockEntity be;
      BlockEntity be2;
      FloatingTextParticle holo;
      int hits;
      boolean broken;
      long respawnAt;
      Map<String, Long> lastHit = new HashMap<>();
   }

   public static enum State {
      PLACING,
      COUNTDOWN,
      OPEN,
      RESTORING;
   }
}
