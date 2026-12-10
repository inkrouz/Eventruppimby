package ru.events;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.inventory.ContainerInventory;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.InventoryHolder;
import cn.nukkit.inventory.InventoryType;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.AddEntityPacket;
import cn.nukkit.network.protocol.ContainerOpenPacket;
import cn.nukkit.network.protocol.RemoveEntityPacket;
import cn.nukkit.network.protocol.SetEntityLinkPacket;
import cn.nukkit.network.protocol.types.inventory.ContainerType;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.BiConsumer;

public class FakeChest extends ContainerInventory {
   private static final String TITLE_PREFIX = "§6§0" + "§r".repeat(9);
   private static final Map<String, FakeChest.Pending> PENDING = new HashMap<>();
   private static EntityDefinition DEF;
   private final EventsPlugin plugin;
   private final FakeChest.Holder fh;
   private final String menuTitle;
   private final boolean dbl;
   private final BiConsumer<Player, FakeChest> closeCb;

   private FakeChest(EventsPlugin var1, FakeChest.Holder var2, String var3, boolean var4, BiConsumer<Player, FakeChest> var5) {
      super(var2, var4 ? InventoryType.DOUBLE_CHEST : InventoryType.CHEST);
      this.plugin = var1;
      this.fh = var2;
      this.menuTitle = var3;
      this.dbl = var4;
      this.closeCb = var5;
   }

   private static FakeChest make(EventsPlugin var0, String var1, boolean var2, BiConsumer<Player, FakeChest> var3) {
      FakeChest.Holder var4 = new FakeChest.Holder();
      FakeChest var5 = new FakeChest(var0, var4, var1, var2, var3);
      var4.inv = var5;
      return var5;
   }

   public static FakeChest create(EventsPlugin var0, String var1) {
      return make(var0, var1, true, null);
   }

   public static FakeChest createEditor(EventsPlugin var0, String var1, BiConsumer<Player, FakeChest> var2) {
      return make(var0, var1, false, var2);
   }

   public static void init(EventsPlugin var0) {
      try {
         DEF = InvEntity.register();
      } catch (Throwable var2) {
         DEF = null;
         var0.getLogger()
            .warning(
               "Не удалось зарегистрировать сущность inventoryui:inventoryui: "
                  + var2
                  + " (включите features.enable-experiment-mode в настройках Lumi и поставьте ресурспак InventoryUI)"
            );
      }
   }

   public void show(Player var1) {
      if (DEF != null && var1.isOnline()) {
         FakeChest.Pending var2 = PENDING.remove(var1.getName());
         if (var2 != null) {
            cleanupEntity(var1, var2.eid);
            var2.chest.getViewers().remove(var1);
         }

         long var3 = Entity.entityCount++;
         AddEntityPacket var5 = new AddEntityPacket();
         var5.id = "inventoryui:inventoryui";
         var5.type = DEF.getRuntimeId();
         var5.entityRuntimeId = var3;
         var5.entityUniqueId = var3;
         var5.x = (float)var1.x;
         var5.y = (float)var1.y;
         var5.z = (float)var1.z;
         var5.metadata
            .putLong(0, 32L)
            .putString(4, TITLE_PREFIX + this.menuTitle)
            .putFloat(53, 0.0F)
            .putFloat(54, 0.0F)
            .putByte(44, 0)
            .putInt(45, this.dbl ? 54 : 27);
         if (var1.dataPacket(var5)) {
            if (!link(var1, (byte)1, var3)) {
               cleanupEntity(var1, var3);
            } else {
               FakeChest.Pending var6 = new FakeChest.Pending();
               var6.created = System.currentTimeMillis();
               var6.chest = this;
               var6.eid = var3;
               var6.player = var1;
               PENDING.put(var1.getName(), var6);
               this.plugin.getServer().getScheduler().scheduleDelayedTask(this.plugin, () -> {
                  if (PENDING.get(var1.getName()) == var6 && var1.isOnline()) {
                     var6.opened = true;
                     var1.addWindow(this);
                  }
               }, 10);
            }
         }
      } else {
         if (var1.isOnline()) {
            var1.sendMessage("§cНе удалось открыть меню.");
         }
      }
   }

   public boolean isShownTo(Player var1) {
      FakeChest.Pending var2 = PENDING.get(var1.getName());
      return this.getViewers().contains(var1) || var2 != null && var2.chest == this;
   }

   public void forceClose(Player var1) {
      FakeChest.Pending var2 = PENDING.get(var1.getName());
      if (var2 != null && var2.chest == this) {
         if (var1.getWindowId(this) != -1) {
            var1.removeWindow(this);
         } else {
            this.dispose(var1, false);
         }
      }
   }

   public void onOpen(Player var1) {
      this.getViewers().add(var1);
      ContainerOpenPacket var2 = new ContainerOpenPacket();
      var2.windowId = var1.getWindowId(this);
      var2.type = ContainerType.CONTAINER.getId();
      var2.x = var1.getFloorX();
      var2.y = var1.getFloorY();
      var2.z = var1.getFloorZ();
      FakeChest.Pending var3 = PENDING.get(var1.getName());
      if (var3 != null && var3.chest == this) {
         var2.entityId = var3.eid;
         if (!var1.dataPacket(var2)) {
            this.getViewers().remove(var1);
            this.dispose(var1, false);
         } else {
            this.sendContents(var1);
         }
      } else {
         this.getViewers().remove(var1);
      }
   }

   public void onClose(Player var1) {
      this.dispose(var1, true);
   }

   private void dispose(Player var1, boolean var2) {
      FakeChest.Pending var3 = PENDING.get(var1.getName());
      boolean var4 = var3 != null && var3.chest == this;
      if (var4) {
         PENDING.remove(var1.getName());
      }

      boolean var5 = var4 && var3.opened;
      if (var5 && var1.isOnline() && var1.getClosingWindowId() != Integer.MAX_VALUE) {
         MenuClosePacket var6 = new MenuClosePacket();
         var6.type = ContainerType.CONTAINER;
         var6.windowId = var1.getWindowId(this);
         var6.wasServerInitiated = var1.getClosingWindowId() != var6.windowId;
         var1.dataPacket(var6);
      }

      this.getViewers().remove(var1);
      if (var4) {
         cleanupEntity(var1, var3.eid);
      }

      if (var2 && var5 && this.closeCb != null) {
         this.plugin.getServer().getScheduler().scheduleDelayedTask(this.plugin, () -> this.closeCb.accept(var1, this), 2);
      }
   }

   private static boolean link(Player var0, byte var1, long var2) {
      SetEntityLinkPacket var4 = new SetEntityLinkPacket();
      var4.vehicleUniqueId = var0.getId();
      var4.riderUniqueId = var2;
      var4.type = var1;
      var4.immediate = 1;
      var4.riderInitiated = var1 == 1;
      return var0.dataPacket(var4);
   }

   private static void cleanupEntity(Player var0, long var1) {
      if (var1 != 0L && var0.isOnline()) {
         link(var0, (byte)0, var1);
         RemoveEntityPacket var3 = new RemoveEntityPacket();
         var3.eid = var1;
         var0.dataPacket(var3);
      }
   }

   public static void sweep(EventsPlugin var0) {
      long var1 = System.currentTimeMillis();
      Iterator var3 = PENDING.entrySet().iterator();

      while (var3.hasNext()) {
         Entry var4 = (Entry)var3.next();
         FakeChest.Pending var5 = (FakeChest.Pending)var4.getValue();
         Player var6 = var0.getServer().getPlayerExact((String)var4.getKey());
         if (var6 != null && var6.isOnline()) {
            boolean var7 = var5.opened ? !var5.chest.getViewers().contains(var6) : var1 - var5.created > 8000L;
            if (var7) {
               var3.remove();
               var5.chest.getViewers().remove(var6);
               cleanupEntity(var6, var5.eid);
            }
         } else {
            var3.remove();
         }
      }
   }

   public static void restoreAll(EventsPlugin var0) {
      for (Entry var2 : PENDING.entrySet()) {
         Player var3 = var0.getServer().getPlayerExact((String)var2.getKey());
         if (var3 != null && var3.isOnline()) {
            cleanupEntity(var3, ((FakeChest.Pending)var2.getValue()).eid);
         }
      }

      PENDING.clear();
   }

   public static class Holder extends Vector3 implements InventoryHolder {
      public Inventory inv;

      public Holder() {
         super(0.0, 0.0, 0.0);
      }

      public Inventory getInventory() {
         return this.inv;
      }
   }

   private static final class Pending {
      long created;
      boolean opened;
      FakeChest chest;
      long eid;
      Player player;
   }
}
