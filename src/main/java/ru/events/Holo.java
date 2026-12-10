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

/** Настройки голограмм каждого ивента: по состояниям. */
final class Holo {
   static final String[] KEYS = {"countdown", "open", "raid", "block", "respawn"};
   static final String[] NAMES = {"До открытия", "Ивент открыт", "Постройка с ключом", "Блок: удары", "Блок: возрождение"};
   private static final Map<String, Config> CACHE = new HashMap<>();

   static Config cfg(EventsPlugin pl, String event) {
      return CACHE.computeIfAbsent(event, e -> {
         new File(pl.getDataFolder(), "holo").mkdirs();
         return new Config(new File(pl.getDataFolder(), "holo/" + e.replaceAll("[\\\\/:*?\"<>|]", "_") + ".yml"), Config.YAML);
      });
   }

   static void menu(EventsPlugin pl, Gui gui, Player p, EventData d) {
      List<String> b = new ArrayList<>(Arrays.asList(NAMES));
      b.add("Назад");
      gui.menu(p, "Голограммы: " + d.name, "Выбери действие. Метки: {title} {time} {hits}", b, i -> {
         if (i >= KEYS.length) gui.event(p, d);
         else edit(pl, gui, p, d, i);
      });
   }

   private static void edit(EventsPlugin pl, Gui gui, Player p, EventData d, int i) {
      Config c = cfg(pl, d.name);
      String k = KEYS[i];
      List<Element> els = new ArrayList<>();
      els.add(new ElementToggle("Показывать голограмму", c.getBoolean(k + ".show", true)));
      els.add(new ElementToggle("Свой текст (иначе из config.yml)", c.getBoolean(k + ".custom", false)));
      els.add(new ElementInput("Текст, новая строка через |", "{title}|§7Осталось: §e{time}", c.getString(k + ".text", "{title}|§e{time}")));
      els.add(new ElementInput("Смещение по высоте (например 1.5 или -0.5)", "0", String.valueOf(c.getDouble(k + ".height", 0))));
      gui.custom(p, NAMES[i], els, r -> {
         c.set(k + ".show", r.getToggleResponse(0));
         c.set(k + ".custom", r.getToggleResponse(1));
         c.set(k + ".text", r.getInputResponse(2));
         try {
            c.set(k + ".height", Double.parseDouble(r.getInputResponse(3).trim().replace(',', '.')));
         } catch (Exception ignored) {
            p.sendMessage("§cВысота не число, оставил прежнюю");
         }
         c.save();
         p.sendMessage("§aГолограмма сохранена");
         menu(pl, gui, p, d);
      });
   }
}
