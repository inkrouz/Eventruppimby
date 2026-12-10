package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.item.EntityItem;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockBurnEvent;
import cn.nukkit.event.block.BlockExplodeEvent;
import cn.nukkit.event.block.BlockFadeEvent;
import cn.nukkit.event.block.BlockFormEvent;
import cn.nukkit.event.block.BlockFromToEvent;
import cn.nukkit.event.block.BlockGrowEvent;
import cn.nukkit.event.block.BlockIgniteEvent;
import cn.nukkit.event.block.BlockPistonEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.block.BlockSpreadEvent;
import cn.nukkit.event.block.LeavesDecayEvent;
import cn.nukkit.event.entity.EntityBlockChangeEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.player.PlayerBucketEmptyEvent;
import cn.nukkit.event.player.PlayerBucketFillEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.math.Vector3;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Вечная структура с регенерацией (режим вечного ивента 2).
 * Снимок области хранится в structures/<имя>.evs. Игроки могут ломать и ставить блоки,
 * а раз в N секунд область возвращается к снимку.
 *
 * Оптимизация:
 *  - каждое изменение блока в области отмечается в BitSet (1 бит на блок), при регенерации
 *    трогаются только отмеченные блоки, остальная область не проверяется;
 *  - раз в несколько циклов (и при запуске) делается полная сверка, но только по загруженным чанкам;
 *  - установка идёт порциями за тик (regen.blocks-per-tick), один общий таймер на все структуры;
 *  - блок ставится без обновления соседей, поэтому вода/лава не текут и физика не запускается.
 */
public final class Regen implements Listener {
   private final EventsPlugin pl;
   private final Map<String, Zone> zones = new HashMap<>();

   public Regen(EventsPlugin pl) {
      this.pl = pl;
   }

   static final class Zone {
      final EventData d;
      final Structure st;
      final Level lv;
      final int x1, y1, z1, x2, y2, z2;
      final BitSet dirty;
      long nextAt;
      boolean warned;
      int cycle;
      // текущая регенерация
      boolean running;
      boolean full;
      boolean loadChunks;
      int cursor;
      int changed;

      Zone(EventData d, Structure st, Level lv) {
         this.d = d;
         this.st = st;
         this.lv = lv;
         this.x1 = st.ox;
         this.y1 = st.oy;
         this.z1 = st.oz;
         this.x2 = st.ox + st.sx - 1;
         this.y2 = st.oy + st.sy - 1;
         this.z2 = st.oz + st.sz - 1;
         this.dirty = new BitSet(st.count());
      }

      boolean contains(Level l, int x, int y, int z) {
         return l == this.lv && x >= this.x1 && x <= this.x2 && y >= this.y1 && y <= this.y2 && z >= this.z1 && z <= this.z2;
      }

      /** индекс в снимке: обход при захвате y -> x -> z */
      int index(int x, int y, int z) {
         return ((y - this.y1) * this.st.sx + (x - this.x1)) * this.st.sz + (z - this.z1);
      }
   }

   public boolean isActive(EventData d) {
      return this.zones.containsKey(d.name);
   }

   private int every(EventData d) {
      return Math.max(10, d.regenEvery);
   }

   public String start(EventData d) {
      if (this.zones.containsKey(d.name)) {
         return null;
      }
      if (!d.hasStructure) {
         return "Сначала сохрани структуру: выдели топором и нажми «Структура» → «Сохранить»";
      }
      Structure st = Structure.load(this.pl.structFile(d.name));
      if (st == null) {
         return "Не удалось прочитать структуру";
      }
      if (st.world == null || st.world.isEmpty()) {
         st.world = d.world;
         st.ox = d.ox;
         st.oy = d.oy;
         st.oz = d.oz;
      }
      Level lv = this.pl.getLevel(st.world);
      if (lv == null) {
         return "Мир не найден: " + st.world;
      }
      Zone z = new Zone(d, st, lv);
      this.zones.put(d.name, z);
      // при запуске - полная сверка, чтобы вернуть всё, что поменяли, пока сервер был выключен
      this.begin(z, true, true);
      return null;
   }

   public void stop(EventData d, boolean restore) {
      Zone z = this.zones.remove(d.name);
      if (z != null && restore) {
         // финальный откат сразу, синхронно (только изменённое)
         for (int i = z.dirty.nextSetBit(0); i >= 0; i = z.dirty.nextSetBit(i + 1)) {
            this.put(z, i);
         }
      }
   }

   public void stopAll() {
      for (Zone z : new ArrayList<>(this.zones.values())) {
         this.stop(z.d, true);
      }
   }

   /** принудительно восстановить сейчас (полная сверка) */
   public String now(EventData d) {
      Zone z = this.zones.get(d.name);
      if (z == null) {
         return "Структура не запущена";
      }
      if (z.running) {
         return "Регенерация уже идёт";
      }
      this.begin(z, true, true);
      return null;
   }

   public long secondsLeft(EventData d) {
      Zone z = this.zones.get(d.name);
      return z == null ? -1L : Math.max(0L, (z.nextAt - System.currentTimeMillis() + 999L) / 1000L);
   }

   public int dirtyCount(EventData d) {
      Zone z = this.zones.get(d.name);
      return z == null ? 0 : z.dirty.cardinality();
   }

   private void begin(Zone z, boolean full, boolean loadChunks) {
      z.running = true;
      z.full = full;
      z.loadChunks = loadChunks;
      z.cursor = 0;
      z.changed = 0;
   }

   /** раз в секунду: таймеры и предупреждения */
   public void tickSecond() {
      long now = System.currentTimeMillis();
      for (Zone z : this.zones.values()) {
         if (z.running) {
            continue;
         }
         long left = z.nextAt - now;
         int warn = Math.max(0, z.d.regenWarn);
         if (!z.warned && warn > 0 && left <= warn * 1000L && left > 0) {
            z.warned = true;
            if (!z.dirty.isEmpty()) {
               this.notifyNear(z, this.msg("regen.messages.warn", "§eСтруктура §f{title} §eвосстановится через §f{sec} сек.").replace("{sec}", String.valueOf(warn)));
            }
         }
         if (left <= 0) {
            z.cycle++;
            int fullEvery = Math.max(1, this.pl.getConfig().getInt("regen.full-check-every", 6));
            boolean full = z.cycle % fullEvery == 0;
            if (!full && z.dirty.isEmpty()) {
               this.schedule(z);
               continue;
            }
            this.begin(z, full, false);
         }
      }
   }

   private void schedule(Zone z) {
      z.nextAt = System.currentTimeMillis() + this.every(z.d) * 1000L;
      z.warned = false;
   }

   /** каждый тик: ставим порцию блоков */
   public void tickFast() {
      if (this.zones.isEmpty()) {
         return;
      }
      int budget = Math.max(200, this.pl.getConfig().getInt("regen.blocks-per-tick", 3000));
      int checks = Math.max(budget, this.pl.getConfig().getInt("regen.checks-per-tick", 40000));
      for (Zone z : this.zones.values()) {
         if (!z.running) {
            continue;
         }
         int total = z.st.count();
         if (z.full) {
            int end = Math.min(total, z.cursor + checks);
            int placed = 0;
            while (z.cursor < end && placed < budget) {
               int i = z.cursor++;
               int k = i * 5;
               int x = z.x1 + z.st.blocks[k];
               int zz = z.z1 + z.st.blocks[k + 2];
               if (!z.loadChunks && !z.lv.isChunkLoaded(x >> 4, zz >> 4)) {
                  continue;
               }
               if (this.put(z, i)) {
                  placed++;
               }
            }
            if (z.cursor >= total) {
               this.finish(z);
            }
         } else {
            int placed = 0;
            int i = z.dirty.nextSetBit(0);
            while (i >= 0 && placed < budget) {
               this.put(z, i);
               placed++;
               i = z.dirty.nextSetBit(i + 1);
            }
            if (i < 0) {
               this.finish(z);
            }
         }
         return; // за тик обрабатываем одну структуру, чтобы не было лагов
      }
   }

   private void finish(Zone z) {
      z.running = false;
      z.dirty.clear();
      if (this.pl.getConfig().getBoolean("regen.clear-items", true)) {
         for (Entity e : z.lv.getEntities()) {
            if (e instanceof EntityItem && z.contains(z.lv, e.getFloorX(), e.getFloorY(), e.getFloorZ())) {
               e.close();
            }
         }
      }
      this.unstuck(z);
      if (z.changed > 0) {
         this.notifyNear(z, this.msg("regen.messages.done", "§aСтруктура §f{title} §aвосстановлена"));
      }
      this.schedule(z);
   }

   /** игроки, оказавшиеся внутри блоков после отката, поднимаются наверх */
   private void unstuck(Zone z) {
      for (Player p : z.lv.getPlayers().values()) {
         int x = p.getFloorX();
         int y = p.getFloorY();
         int zz = p.getFloorZ();
         if (!z.contains(z.lv, x, y, zz) && !z.contains(z.lv, x, y + 1, zz)) {
            continue;
         }
         Block feet = z.lv.getBlock(x, y, zz);
         Block head = z.lv.getBlock(x, y + 1, zz);
         if (feet.isSolid() || head.isSolid()) {
            int ty = y;
            while (ty < z.y2 + 2 && (z.lv.getBlock(x, ty, zz).isSolid() || z.lv.getBlock(x, ty + 1, zz).isSolid())) {
               ty++;
            }
            p.teleport(new Position(p.getX(), ty, p.getZ(), z.lv));
         }
      }
   }

   /** вернуть один блок к снимку; true - если блок реально поменялся */
   private boolean put(Zone z, int i) {
      int k = i * 5;
      int x = z.x1 + z.st.blocks[k];
      int y = z.y1 + z.st.blocks[k + 1];
      int zz = z.z1 + z.st.blocks[k + 2];
      int id = z.st.blocks[k + 3];
      int meta = z.st.blocks[k + 4];
      if (z.lv.getBlockIdAt(x, y, zz) == id && z.lv.getBlockDataAt(x, y, zz) == meta) {
         return false;
      }
      // сундуки ивента (лут) не трогаем
      if (this.pl.isTempInUse(z.lv, x, y, zz)) {
         return false;
      }
      Vector3 v = new Vector3(x, y, zz);
      BlockEntity be = z.lv.getBlockEntity(v);
      if (be != null) {
         be.close();
      }
      z.lv.setBlock(v, Block.get(id, meta), true, false);
      z.changed++;
      return true;
   }

   private void mark(Level l, int x, int y, int z) {
      if (this.zones.isEmpty()) {
         return;
      }
      for (Zone zn : this.zones.values()) {
         if (zn.contains(l, x, y, z)) {
            zn.dirty.set(zn.index(x, y, z));
         }
      }
   }

   private void mark(Block b) {
      if (b != null && b.getLevel() != null) {
         this.mark(b.getLevel(), b.getFloorX(), b.getFloorY(), b.getFloorZ());
      }
   }

   public boolean inZone(Level l, int x, int y, int z) {
      for (Zone zn : this.zones.values()) {
         if (zn.contains(l, x, y, z)) {
            return true;
         }
      }
      return false;
   }

   private String msg(String key, String def) {
      return this.pl.getConfig().getString(key, def);
   }

   private void notifyNear(Zone z, String text) {
      int r = Math.max(0, this.pl.getConfig().getInt("regen.notify-radius", 32));
      String t = text.replace("{title}", z.d.title).replace("{name}", z.d.name);
      for (Player p : z.lv.getPlayers().values()) {
         if (p.getX() >= z.x1 - r && p.getX() <= z.x2 + r && p.getZ() >= z.z1 - r && p.getZ() <= z.z2 + r) {
            p.sendMessage(t);
         }
      }
   }

   // ── отслеживание изменений: только отметка в BitSet, дёшево ──

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent e) {
      this.mark(e.getBlock());
      this.mark(e.getBlockReplace());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onExplode(EntityExplodeEvent e) {
      for (Block b : e.getBlockList()) {
         this.mark(b);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent e) {
      this.mark(e.getBlock());
      for (Block b : e.getAffectedBlocks()) {
         this.mark(b);
      }

      for (Block b : e.getIgnitions()) {
         this.mark(b);
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBurn(BlockBurnEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onIgnite(BlockIgniteEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFlow(BlockFromToEvent e) {
      this.mark(e.getTo());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onFade(BlockFadeEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onForm(BlockFormEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onSpread(BlockSpreadEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onGrow(BlockGrowEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onLeaves(LeavesDecayEvent e) {
      this.mark(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onEntityChange(EntityBlockChangeEvent e) {
      this.mark(e.getFrom());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPiston(BlockPistonEvent e) {
      this.mark(e.getBlock());
      List<Block> all = new ArrayList<>();
      all.addAll(e.getBlocks());
      all.addAll(e.getDestroyedBlocks());
      for (Block b : all) {
         this.mark(b);
         // блок сдвигается на 1 по направлению - помечаем и соседей
         Level l = b.getLevel();
         if (l != null) {
            for (int[] o : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
               this.mark(l, b.getFloorX() + o[0], b.getFloorY() + o[1], b.getFloorZ() + o[2]);
            }
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBucketEmpty(PlayerBucketEmptyEvent e) {
      Block c = e.getBlockClicked();
      this.mark(c);
      if (c != null && e.getBlockFace() != null) {
         this.mark(c.getSide(e.getBlockFace()));
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onBucketFill(PlayerBucketFillEvent e) {
      Block c = e.getBlockClicked();
      this.mark(c);
      if (c != null && e.getBlockFace() != null) {
         this.mark(c.getSide(e.getBlockFace()));
      }
   }
}
