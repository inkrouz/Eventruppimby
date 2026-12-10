package ru.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntitySpawnable;
import cn.nukkit.blockentity.impl.BlockEntityChest;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityLiving;
import cn.nukkit.entity.custom.*;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.utils.Config;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.event.entity.EntityExplodeEvent;
import cn.nukkit.event.inventory.InventoryCloseEvent;
import cn.nukkit.event.inventory.InventoryMoveItemEvent;
import cn.nukkit.event.inventory.InventoryOpenEvent;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerInteractEvent.Action;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerRespawnEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.form.element.Element;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementDropdown;
import cn.nukkit.form.element.ElementInput;
import cn.nukkit.form.element.ElementToggle;
import cn.nukkit.form.response.FormResponse;
import cn.nukkit.form.response.FormResponseCustom;
import cn.nukkit.form.response.FormResponseSimple;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowCustom;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.InventoryHolder;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.Position;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.level.particle.FloatingTextParticle;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.network.protocol.AnimateEntityPacket;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.registry.Registries;
import cn.nukkit.scheduler.Task;
import java.io.File;
import java.util.*;

/** Деньги через LumiEconomy (отражением, чтобы сборка не зависела от его jar). */
final class Eco {
   static boolean add(EventsPlugin pl, UUID id, String name, boolean don, long amount, String why) {
      if (amount <= 0) return false;
      try {
         cn.nukkit.plugin.Plugin eco = pl.getServer().getPluginManager().getPlugin("LumiEconomy");
         if (eco == null || !eco.isEnabled()) return false;
         ClassLoader cl = eco.getClass().getClassLoader();
         Class<?> api = cl.loadClass("ru.lumi.economy.EconomyAPI");
         Class<?> cur = cl.loadClass("ru.lumi.economy.Currency");
         Object a = api.getMethod("getInstance").invoke(null);
         api.getMethod("ensureAccount", UUID.class, String.class, long.class, long.class).invoke(a, id, name, 0L, 0L);
         Object c = cur.getEnumConstants()[don ? 1 : 0];
         Object res = api.getMethod("add", cur, UUID.class, long.class, String.class).invoke(a, c, id, amount, why);
         return String.valueOf(res).equals("SUCCESS") || String.valueOf(res).equals("OK");
      } catch (Exception e) {
         pl.getLogger().warning("LumiEconomy: " + e);
         return false;
      }
   }
}
