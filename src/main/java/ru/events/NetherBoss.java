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
import cn.nukkit.event.entity.EntityDamageEvent;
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

/** Свой незер-босс. Модель и анимации лежат в ресурспаке RuppimBoss. */
public final class NetherBoss extends EntityLiving implements CustomEntity {
   public static final String ID = "ruppim:nether_boss";
   private int attackCd = 20, skillCd = 140, pending = -1, skill = 0;
   double damage = 8;
   /** босс уже умирает: анимация смерти проиграна, новые удары не принимаем */
   private boolean dying = false;

   public NetherBoss(FullChunk chunk, CompoundTag nbt) { super(chunk, nbt); }

   static boolean register(EventsPlugin pl) {
      try {
         if (Registries.ENTITY.getCustomEntityDefinition(ID) == null) {
            EntityManager.get().registerDefinition(EntityDefinition.builder().identifier(ID).implementation(NetherBoss.class).build());
         }
         Registries.ENTITY.buildNetworkIdentifiersCache();
         return Registries.ENTITY.getCustomEntityDefinition(ID) != null;
      } catch (Throwable t) {
         pl.getLogger().warning("Свой босс не зарегистрирован (нужен features.enable-experiment-mode): " + t);
         return false;
      }
   }

   @Override public EntityDefinition getEntityDefinition() { return Registries.ENTITY.getCustomEntityDefinition(ID); }
   @Override public int getNetworkId() { return getEntityDefinition().getRuntimeId(); }
   @Override public float getWidth() { return 1.4f; }
   @Override public float getHeight() { return 3.2f; }
   @Override public String getName() { return "Nether Boss"; }

   void play(String anim) {
      AnimateEntityPacket pk = new AnimateEntityPacket();
      pk.animation = "animation.ruppim_boss." + anim;
      pk.nextState = "default";
      pk.stopExpression = "query.any_animation_finished";
      pk.controller = "controller.animation.ruppim_boss." + anim;
      pk.entityRuntimeIds = new ArrayList<>(Collections.singletonList(getId()));
      for (Player p : getViewers().values()) p.dataPacket(pk);
   }

   /**
    * Удар по боссу. Каждый удар засчитывается сразу: без «кадров неуязвимости» (из-за них
    * быстрые тычки по боссу с малым хп игнорировались). Остаток хп меньше 1.5 добиваем,
    * чтобы босс не висел на последних каплях.
    */
   @Override public boolean attack(EntityDamageEvent source) {
      if (dying || closed || !isAlive()) return false;
      attackTime = 0;
      noDamageTicks = 0;
      boolean res = super.attack(source);
      if (res && !dying && isAlive() && getHealth() < 1.5f) setHealth(0);
      return res;
   }

   /** смерть: анимация играется один раз и только когда босс правда умирает */
   @Override public void kill() {
      if (dying || !isAlive()) return;
      dying = true;
      play("death");
      super.kill();
   }

   private Player target() {
      Player best = null;
      double bd = 30 * 30;
      for (Player p : level.getPlayers().values()) {
         if (!p.isAlive() || !p.isSurvival() && !p.isAdventure() || Math.abs(p.y - y) > 8) continue;
         double d = p.distanceSquared(this);
         if (d < bd) { bd = d; best = p; }
      }
      return best;
   }

   private void hurt(Player p, double dmg, double kb) {
      if (p.attack(new EntityDamageByEntityEvent(this, p, cn.nukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, (float) dmg))) {
         double dx = p.x - x, dz = p.z - z, len = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
         p.setMotion(new Vector3(dx / len * kb, 0.4, dz / len * kb));
      }
   }

   @Override public boolean onUpdate(int tick) {
      if (closed) return false;
      int diff = Math.max(1, tick - lastUpdate);
      boolean up = super.onUpdate(tick);
      if (!isAlive() || dying) return up;
      attackCd -= diff;
      skillCd -= diff;
      Player t = target();
      if (pending >= 0 && (pending -= diff) < 0) {
         // удар срабатывает в нужный кадр анимации
         for (Player p : new ArrayList<>(level.getPlayers().values())) {
            double d = p.distance(this);
            if (skill == 0 && d < 3.8) hurt(p, damage, 0.6);
            if (skill == 1 && d < 7) hurt(p, damage * 1.4, 1.1);
            if (skill == 2 && d < 10) { p.setOnFire(5); hurt(p, damage * 0.6, 0.2); }
         }
         if (skill > 0) {
            for (int i = 0; i < 24; i++) {
               double a = Math.PI * 2 * i / 24, r = skill == 1 ? 5 : 7;
               level.addParticleEffect(add(Math.cos(a) * r, 0.3, Math.sin(a) * r), "minecraft:basic_flame_particle");
            }
         }
      }
      if (level.getBlockIdAt(getFloorX(), (int) Math.floor(y - 0.2), getFloorZ()) == 0) { move(0, -0.4 * diff, 0); updateMovement(); }
      if (t == null) return true;
      double dx = t.x - x, dz = t.z - z, len = Math.sqrt(dx * dx + dz * dz);
      setRotation(Math.toDegrees(Math.atan2(-dx, dz)), 0);
      if (pending < 0) {
         if (skillCd <= 0 && len < 9) {
            skill = 1 + new Random().nextInt(2);
            play(skill == 1 ? "slam" : "roar");
            pending = 20;
            skillCd = 160;
         } else if (len < 3.2 && attackCd <= 0) {
            skill = 0;
            play("attack");
            pending = 10;
            attackCd = 30;
         } else if (len > 2.5) {
            double sp = 0.16 * diff;
            move(dx / len * sp, 0, dz / len * sp);
         }
      }
      updateMovement();
      return true;
   }
}
