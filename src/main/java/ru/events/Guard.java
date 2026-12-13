package ru.events;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;

/**
 * Защита области ивента, запись изменений для зон регенерации и контроль инвентаря с лутом.
 * Лут лежит в общем виртуальном инвентаре, настоящий сундук всегда пустой: выломать или вытянуть из него нечего.
 */
final class Guard implements Listener {
   private final EventsPlugin pl;

   Guard(EventsPlugin pl) {
      this.pl = pl;
   }

   private boolean blocked(Player p, Location l) {
      if (p != null && p.hasPermission("events.admin")) {
         return false;
      }
      return this.pl.isProtected(l);
   }

   private void deny(Player p) {
      p.sendMessage(T.c(this.pl.getConfig().getString("messages.protected", "§cЭту область защищает ивент")));
   }

   private void rec(Block b) {
      if (this.pl.hasZones()) {
         RegenZone z = this.pl.zoneAt(b.getLocation());
         if (z != null) {
            z.record(b);
         }
      }
   }

   // ───────────────────────── защита ─────────────────────────

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent e) {
      if (this.blocked(e.getPlayer(), e.getBlock().getLocation())) {
         e.setCancelled(true);
         this.deny(e.getPlayer());
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent e) {
      if (this.blocked(e.getPlayer(), e.getBlock().getLocation())) {
         e.setCancelled(true);
         this.deny(e.getPlayer());
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBucketEmpty(PlayerBucketEmptyEvent e) {
      if (this.blocked(e.getPlayer(), e.getBlock().getLocation())) {
         e.setCancelled(true);
         this.deny(e.getPlayer());
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBucketFill(PlayerBucketFillEvent e) {
      if (this.blocked(e.getPlayer(), e.getBlock().getLocation())) {
         e.setCancelled(true);
         this.deny(e.getPlayer());
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onEntityExplode(EntityExplodeEvent e) {
      e.blockList().removeIf(b -> this.pl.isProtected(b.getLocation()));
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent e) {
      e.blockList().removeIf(b -> this.pl.isProtected(b.getLocation()));
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBurn(BlockBurnEvent e) {
      if (this.pl.isProtected(e.getBlock().getLocation())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onIgnite(BlockIgniteEvent e) {
      if (this.pl.isProtected(e.getBlock().getLocation())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onFlow(BlockFromToEvent e) {
      if (this.pl.isProtected(e.getToBlock().getLocation()) && !this.pl.isProtected(e.getBlock().getLocation())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onEntityChange(EntityChangeBlockEvent e) {
      if (this.pl.isProtected(e.getBlock().getLocation())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onPistonExtend(BlockPistonExtendEvent e) {
      if (this.pistonTouches(e.getBlock(), e.getBlocks(), e.getDirection())) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onPistonRetract(BlockPistonRetractEvent e) {
      if (this.pistonTouches(e.getBlock(), e.getBlocks(), e.getDirection())) {
         e.setCancelled(true);
      }
   }

   private boolean pistonTouches(Block piston, java.util.List<Block> moved, BlockFace dir) {
      if (this.pl.isProtected(piston.getLocation())) {
         return true;
      }
      for (Block b : moved) {
         if (this.pl.isProtected(b.getLocation()) || this.pl.isProtected(b.getRelative(dir).getLocation())
            || this.pl.isProtected(b.getRelative(dir.getOppositeFace()).getLocation())) {
            return true;
         }
      }
      return this.pl.isProtected(piston.getRelative(dir).getLocation());
   }

   // ───────────────────────── запись изменений для зон регенерации ─────────────────────────

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recBreak(BlockBreakEvent e) {
      this.rec(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recPlace(BlockPlaceEvent e) {
      if (this.pl.hasZones()) {
         RegenZone z = this.pl.zoneAt(e.getBlock().getLocation());
         if (z != null) {
            z.record(e.getBlock(), e.getBlockReplacedState().getBlockData());
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recBucketEmpty(PlayerBucketEmptyEvent e) {
      this.rec(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recBucketFill(PlayerBucketFillEvent e) {
      this.rec(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recEntityExplode(EntityExplodeEvent e) {
      if (this.pl.hasZones()) {
         for (Block b : e.blockList()) {
            this.rec(b);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recBlockExplode(BlockExplodeEvent e) {
      if (this.pl.hasZones()) {
         for (Block b : e.blockList()) {
            this.rec(b);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recBurn(BlockBurnEvent e) {
      this.rec(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recFlow(BlockFromToEvent e) {
      if (this.pl.hasZones()) {
         this.rec(e.getToBlock());
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recEntityChange(EntityChangeBlockEvent e) {
      this.rec(e.getBlock());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recPistonExtend(BlockPistonExtendEvent e) {
      this.recPiston(e.getBlock(), e.getBlocks(), e.getDirection());
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void recPistonRetract(BlockPistonRetractEvent e) {
      this.recPiston(e.getBlock(), e.getBlocks(), e.getDirection());
   }

   private void recPiston(Block piston, java.util.List<Block> moved, BlockFace dir) {
      if (!this.pl.hasZones()) {
         return;
      }
      this.rec(piston);
      this.rec(piston.getRelative(dir));
      for (Block b : moved) {
         this.rec(b);
         this.rec(b.getRelative(dir));
         this.rec(b.getRelative(dir.getOppositeFace()));
      }
   }

   // ───────────────────────── сундуки ивента и топор ─────────────────────────

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
   public void onInteract(PlayerInteractEvent e) {
      if (e.getHand() != EquipmentSlot.HAND) {
         return;
      }
      Player p = e.getPlayer();
      Block b = e.getClickedBlock();
      if (b == null) {
         return;
      }
      if (this.pl.isWand(e.getItem()) && p.hasPermission("events.admin")) {
         Location[] s = this.pl.sel(p);
         if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            s[0] = b.getLocation();
            p.sendMessage(T.c("§aТочка 1: §f" + b.getX() + " " + b.getY() + " " + b.getZ()));
         } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            s[1] = b.getLocation();
            p.sendMessage(T.c("§aТочка 2: §f" + b.getX() + " " + b.getY() + " " + b.getZ()));
         } else {
            return;
         }
         e.setCancelled(true);
         return;
      }
      if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
         return;
      }
      for (ActiveEvent ev : this.pl.activeEvents()) {
         if (!ev.covers(b.getLocation(), 0)) {
            continue;
         }
         ActiveEvent.Cont c = ev.contAt(b.getX(), b.getY(), b.getZ());
         if (c != null) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
            e.setCancelled(true);
            ev.interact(p, c);
         }
         return;
      }
   }

   /** В инвентарь с лутом ничего положить нельзя: только брать. */
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onClick(InventoryClickEvent e) {
      Inventory top = e.getView().getTopInventory();
      if (!(top.getHolder() instanceof ActiveEvent.LootHolder)) {
         return;
      }
      InventoryAction a = e.getAction();
      boolean inTop = e.getClickedInventory() == top;
      if (inTop) {
         switch (a) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, MOVE_TO_OTHER_INVENTORY, DROP_ALL_SLOT, DROP_ONE_SLOT -> {
            }
            default -> e.setCancelled(true);
         }
      } else if (a == InventoryAction.MOVE_TO_OTHER_INVENTORY || a == InventoryAction.COLLECT_TO_CURSOR) {
         e.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onDrag(InventoryDragEvent e) {
      Inventory top = e.getView().getTopInventory();
      if (!(top.getHolder() instanceof ActiveEvent.LootHolder)) {
         return;
      }
      for (int s : e.getRawSlots()) {
         if (s < top.getSize()) {
            e.setCancelled(true);
            return;
         }
      }
   }

}
