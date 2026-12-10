package ru.events;

import cn.nukkit.Player;
import cn.nukkit.entity.EntityLiving;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.entity.custom.EntityManager;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.Sound;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.AnimateEntityPacket;
import cn.nukkit.registry.Registries;
import cn.nukkit.utils.Config;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Свой незер-босс. Модель и анимации лежат в ресурспаке RuppimBoss.
 * Все умения настраиваются в decay.yml, секция boss-skills.
 * Момент удара каждого умения совпадает с кадром анимации (время в секундах задаётся в конфиге).
 */
public final class NetherBoss extends EntityLiving implements CustomEntity {
   public static final String ID = "ruppim:nether_boss";
   private static final String K = "boss-skills.";
   /** Умения, которые выбираются случайно (порядок = порядок в конфиге). */
   static final String[] SKILLS = {"spin", "flip", "leap", "combo", "slam", "roar"};

   /** Значения по умолчанию для decay.yml (ключ -> значение). Единый источник для Decay и для кода босса. */
   static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();
   /** Комментарии к ключам decay.yml (ключ -> текст, \n = новая строка). */
   static final Map<String, String> COMMENTS = new LinkedHashMap<>();

   private static void sec(String key, String comment) { COMMENTS.put(key, comment); }

   private static void d(String key, Object v, String comment) {
      DEFAULTS.put(key, v);
      if (comment != null) COMMENTS.put(key, comment);
   }

   /** Общие ключи умения: включение, кулдаун, шанс, дальность. */
   private static void common(String s, boolean on, double cd, double chance, double min, double max) {
      String p = K + s + ".";
      d(p + "enabled", on, "Включено ли умение");
      d(p + "cooldown-sec", cd, "Кулдаун умения, сек");
      d(p + "chance", chance, "Шанс выбора, % (проверяется каждые think-ticks тиков, когда умение готово)");
      d(p + "range-min", min, "Минимальная дистанция до цели, блоков");
      d(p + "range-max", max, "Максимальная дистанция до цели, блоков");
   }

   private static void hit(String s, double mult, double radius, double kb, double hitSec) {
      String p = K + s + ".";
      d(p + "damage-mult", mult, "Множитель урона (от boss-damage)");
      d(p + "radius", radius, "Радиус удара, блоков");
      d(p + "knockback", kb, "Сила отбрасывания");
      d(p + "hit-sec", hitSec, "Момент удара от начала анимации, сек");
   }

   static {
      sec("boss-skills", "=== УМЕНИЯ БОССА ===\nКаждое умение: enabled (вкл/выкл), cooldown-sec (кулдаун), chance (шанс выбора, %),\nrange-min/range-max (при какой дистанции до цели доступно).");
      d(K + "global-cooldown-sec", 1.5, "Пауза между любыми двумя умениями, сек");
      d(K + "think-ticks", 8, "Как часто босс выбирает действие, тиков (20 тиков = 1 сек)");

      sec(K + "attack", "Обычный удар (анимация attack, 1.0 с)");
      d(K + "attack.enabled", true, "Включён ли обычный удар");
      d(K + "attack.cooldown-sec", 1.5, "Кулдаун удара, сек");
      d(K + "attack.range-max", 3.2, "Дальность удара, блоков");
      hit("attack", 1.0, 3.8, 0.6, 0.5);

      sec(K + "spin", "Прокрут (анимация spin, 1.3 с): два оборота, удар по кругу");
      common("spin", true, 7, 30, 0, 4.5);
      hit("spin", 1.2, 4.0, 1.0, 0.7);

      sec(K + "flip", "Сальто (анимация flip, 1.6 с): прыжок вверх, приземление с ударной волной");
      common("flip", true, 11, 20, 0, 7);
      hit("flip", 1.5, 5.0, 1.3, 1.1);
      d(K + "flip.launch-sec", 0.2, "Когда босс отрывается от земли, сек (время полёта = hit-sec - launch-sec)");

      sec(K + "leap", "Прыжок на игрока (анимация leap, 1.5 с): рывок к цели и удар сверху");
      common("leap", true, 12, 25, 5, 16);
      hit("leap", 1.6, 4.5, 1.2, 0.95);
      d(K + "leap.launch-sec", 0.3, "Когда босс отрывается от земли, сек");

      sec(K + "combo", "Комбо (анимация combo, 2.2 с): три удара подряд, последний с прыжком");
      common("combo", true, 10, 30, 0, 4.5);
      d(K + "combo.damage-mult", 1.0, "Множитель урона (удары берут 80% / 100% / 150% от него)");
      d(K + "combo.radius", 4.5, "Радиус ударов, блоков");
      d(K + "combo.knockback", 0.7, "Сила отбрасывания (последний удар сильнее)");
      d(K + "combo.hit-sec", new ArrayList<>(java.util.Arrays.asList(0.4, 1.15, 1.7)), "Моменты трёх ударов, сек");

      sec(K + "slam", "Удар по земле (анимация slam, 1.6 с)");
      common("slam", true, 8, 20, 0, 9);
      hit("slam", 1.4, 7.0, 1.1, 1.0);

      sec(K + "roar", "Огненный рёв (анимация roar, 1.8 с): поджигает всех рядом");
      common("roar", true, 8, 15, 0, 9);
      hit("roar", 0.6, 10.0, 0.2, 1.0);
      d(K + "roar.fire-sec", 5, "Сколько секунд горят игроки");

      sec(K + "rage", "Ярость (анимации rage и rage_loop): один раз, когда HP упало ниже порога");
      d(K + "rage.enabled", true, "Включена ли ярость");
      d(K + "rage.hp-percent", 50, "Порог HP, % от максимума");
      d(K + "rage.damage-mult", 1.35, "Множитель урона в ярости");
      d(K + "rage.speed-mult", 1.3, "Множитель скорости в ярости");
      d(K + "rage.cooldown-mult", 0.6, "Множитель кулдаунов в ярости (меньше = умения чаще)");
      d(K + "rage.stomp-sec", 1.4, "Момент топота в анимации rage, сек");
      d(K + "rage.stomp-radius", 6.0, "Радиус топота, блоков");
      d(K + "rage.stomp-damage-mult", 0.5, "Множитель урона топота (0 = без урона)");
      d(K + "rage.knockback", 1.0, "Отбрасывание от топота");

      sec(K + "turn", "Повороты (анимации turn_l и turn_r, 0.7 с): когда цель сбоку или сзади");
      d(K + "turn.enabled", true, "Включены ли анимации поворота");
      d(K + "turn.cooldown-sec", 2.5, "Кулдаун поворота, сек");
      d(K + "turn.chance", 100, "Шанс выбора, %");
      d(K + "turn.min-angle", 70, "Минимальный угол до цели для поворота, градусов");
      d(K + "turn.range-max", 14.0, "Максимальная дистанция до цели, блоков");
      d(K + "turn.track-speed", 6.0, "Скорость обычного плавного разворота к цели, градусов за тик");
      d(K + "turn.swap-lr", false, "Поменять местами turn_l и turn_r, если анимации выглядят зеркально");
   }

   private static final Map<String, Double> ANIM_LEN = new HashMap<>();
   static {
      ANIM_LEN.put("attack", 1.0); ANIM_LEN.put("slam", 1.6); ANIM_LEN.put("roar", 1.8);
      ANIM_LEN.put("spin", 1.3); ANIM_LEN.put("flip", 1.6); ANIM_LEN.put("rage", 2.4);
      ANIM_LEN.put("turn", 0.7); ANIM_LEN.put("combo", 2.2); ANIM_LEN.put("leap", 1.5);
   }

   private static final class Timed {
      int left;
      final Runnable run;
      Timed(int left, Runnable run) { this.left = left; this.run = run; }
   }

   /** Конфиг decay.yml (ставит Decay). Без него работают значения по умолчанию. */
   Config cfg;
   /** Вызывается один раз, когда босс впадает в ярость. */
   Runnable onRage;
   double damage = 8;
   /** Босс уже в бешенстве (Decay переносит флаг на нового босса, если старый пропал). */
   boolean enraged;

   private final Random rnd = new Random();
   private final Map<String, Integer> cd = new HashMap<>();
   private final List<Timed> timers = new ArrayList<>();
   private int attackCd = 20, gcd = 40, thinkCd = 0, busy = 0, turnLeft = 0, rageLoopCd = 0;
   private boolean lockRot, airborne;
   private double vx, vy, vz;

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

   // ---------- настройки ----------
   private double n(String key) {
      double def = ((Number) DEFAULTS.get(key)).doubleValue();
      return cfg == null ? def : cfg.getDouble(key, def);
   }

   private boolean on(String key) {
      boolean def = (Boolean) DEFAULTS.get(key);
      return cfg == null ? def : cfg.getBoolean(key, def);
   }

   private double[] hitList() {
      String key = K + "combo.hit-sec";
      double[] r = {0.4, 1.15, 1.7};
      List<?> l = cfg == null ? null : cfg.getList(key);
      if (l != null && l.size() >= 3) {
         try {
            for (int i = 0; i < 3; i++) r[i] = ((Number) l.get(i)).doubleValue();
         } catch (Exception ignored) {
            r = new double[]{0.4, 1.15, 1.7};
         }
      }
      return r;
   }

   private static int tk(double sec) { return Math.max(1, (int) Math.round(sec * 20)); }

   private double dmgBuff() { return enraged ? n(K + "rage.damage-mult") : 1; }

   private double cdMul() { return enraged ? n(K + "rage.cooldown-mult") : 1; }

   private static double wrap(double a) { return ((a + 180) % 360 + 360) % 360 - 180; }

   // ---------- анимации ----------
   /** AnimateEntityPacket всем, кто видит босса. */
   void play(String anim) {
      AnimateEntityPacket pk = new AnimateEntityPacket();
      pk.animation = "animation.ruppim_boss." + anim;
      pk.nextState = "default";
      pk.stopExpression = "query.any_animation_finished";
      pk.controller = "controller.animation.ruppim_boss." + anim;
      pk.entityRuntimeIds = new ArrayList<>(Collections.singletonList(getId()));
      for (Player p : getViewers().values()) p.dataPacket(pk);
   }

   @Override public void kill() {
      if (isAlive()) play("death");
      timers.clear();
      busy = 0;
      airborne = false;
      super.kill();
   }

   // ---------- цель и урон ----------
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
      if (p.attack(new EntityDamageByEntityEvent(this, p, EntityDamageEvent.DamageCause.ENTITY_ATTACK, (float) dmg))) {
         double dx = p.x - x, dz = p.z - z, len = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
         p.setMotion(new Vector3(dx / len * kb, 0.4, dz / len * kb));
      }
   }

   /** Удар по всем игрокам в радиусе вокруг босса. */
   private void area(double radius, double mult, double kb, int fireSec) {
      double dm = damage * mult * dmgBuff();
      for (Player p : new ArrayList<>(level.getPlayers().values())) {
         if (!p.isAlive() || Math.abs(p.y - y) > 4) continue;
         double dx = p.x - x, dz = p.z - z;
         if (dx * dx + dz * dz > radius * radius) continue;
         if (fireSec > 0) p.setOnFire(fireSec);
         if (dm > 0) hurt(p, dm, kb);
      }
   }

   private void ring(double r, int n) {
      for (int i = 0; i < n; i++) {
         double a = Math.PI * 2 * i / n;
         level.addParticleEffect(add(Math.cos(a) * r, 0.3, Math.sin(a) * r), "minecraft:basic_flame_particle");
      }
   }

   private void at(int ticks, Runnable r) { timers.add(new Timed(ticks, r)); }

   private void runTimers(int diff) {
      if (timers.isEmpty()) return;
      List<Timed> due = new ArrayList<>();
      for (Timed t : timers) if ((t.left -= diff) <= 0) due.add(t);
      timers.removeAll(due);
      for (Timed t : due) {
         if (!isAlive() || closed) return;
         t.run.run();
      }
   }

   // ---------- физика прыжков ----------
   private boolean solidBelow(double off) {
      return level.getBlockIdAt(getFloorX(), (int) Math.floor(y - off), getFloorZ()) != 0;
   }

   /** Начальная скорость, при которой босс вернётся на землю ровно через n тиков (гравитация 0.08). */
   private static double vyFor(int n) { return 0.04 * (n + 1); }

   private void launch(double mx, double my, double mz) {
      vx = mx; vy = my; vz = mz;
      airborne = true;
      setMotion(new Vector3(mx, my, mz));
   }

   private void physics() {
      if (airborne) {
         vy = Math.max(vy - 0.08, -1.2);
         move(vx, vy, vz);
         if (isCollidedVertically && vy > 0) vy = 0;
         if (vy <= 0 && solidBelow(0.06)) {
            airborne = false;
            vx = vy = vz = 0;
            setMotion(new Vector3(0, 0, 0));
         }
      } else if (!solidBelow(0.2)) {
         vy = Math.max(vy - 0.08, -1.2);
         move(0, vy, 0);
      } else {
         vy = 0;
      }
   }

   // ---------- умения ----------
   private void use(String skill) {
      cd.put(skill, tk(n(K + skill + ".cooldown-sec") * cdMul()));
      gcd = tk(n(K + "global-cooldown-sec") * cdMul());
   }

   private void busyFor(String anim) { busy = tk(ANIM_LEN.get(anim)); }

   private void face(Player t) {
      setRotation(Math.toDegrees(Math.atan2(-(t.x - x), t.z - z)), 0);
   }

   private void basicAttack() {
      attackCd = tk(n(K + "attack.cooldown-sec") * cdMul());
      play("attack");
      busyFor("attack");
      at(tk(n(K + "attack.hit-sec")), () -> {
         area(n(K + "attack.radius"), n(K + "attack.damage-mult"), n(K + "attack.knockback"), 0);
         level.addSound(this, Sound.RANDOM_ANVIL_LAND, 0.6f, 1.2f);
      });
   }

   private void spin() {
      use("spin");
      play("spin");
      busyFor("spin");
      int hit = tk(n(K + "spin.hit-sec"));
      at(Math.max(1, hit - 5), () -> ring(n(K + "spin.radius") * 0.7, 16));
      at(hit, () -> {
         double r = n(K + "spin.radius");
         area(r, n(K + "spin.damage-mult"), n(K + "spin.knockback"), 0);
         ring(r, 28);
         level.addSound(this, Sound.RANDOM_EXPLODE, 0.7f, 1.4f);
      });
   }

   private void flip() {
      use("flip");
      play("flip");
      busyFor("flip");
      int hit = tk(n(K + "flip.hit-sec"));
      int launchAt = Math.min(tk(n(K + "flip.launch-sec")), Math.max(1, hit - 6));
      int air = hit - launchAt;
      at(launchAt, () -> launch(0, vyFor(air), 0));
      at(hit, () -> {
         double r = n(K + "flip.radius");
         area(r, n(K + "flip.damage-mult"), n(K + "flip.knockback"), 0);
         ring(r, 32);
         level.addSound(this, Sound.RANDOM_EXPLODE, 1f, 0.8f);
      });
   }

   private void leap(Player first) {
      use("leap");
      play("leap");
      busyFor("leap");
      int hit = tk(n(K + "leap.hit-sec"));
      int launchAt = Math.min(tk(n(K + "leap.launch-sec")), Math.max(1, hit - 6));
      int air = hit - launchAt;
      face(first);
      at(launchAt, () -> {
         Player t = target();
         if (t == null) return;
         double dx = t.x - x, dz = t.z - z, d = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
         double dist = Math.max(0, Math.min(d - 1.5, n(K + "leap.range-max")));
         face(t);
         lockRot = true;
         launch(dx / d * dist / air, vyFor(air), dz / d * dist / air);
      });
      at(hit, () -> {
         double r = n(K + "leap.radius");
         area(r, n(K + "leap.damage-mult"), n(K + "leap.knockback"), 0);
         ring(r, 28);
         level.addSound(this, Sound.RANDOM_EXPLODE, 1f, 0.7f);
      });
   }

   private void combo() {
      use("combo");
      play("combo");
      busyFor("combo");
      double[] h = hitList();
      double[] w = {0.8, 1.0, 1.5};
      double[] k = {1.0, 1.0, 1.6};
      for (int i = 0; i < 3; i++) {
         final int idx = i;
         at(tk(h[i]), () -> {
            double r = n(K + "combo.radius");
            area(r, n(K + "combo.damage-mult") * w[idx], n(K + "combo.knockback") * k[idx], 0);
            if (idx == 2) ring(r, 24);
            level.addSound(this, idx == 2 ? Sound.RANDOM_EXPLODE : Sound.RANDOM_ANVIL_LAND, 0.8f, 1f);
         });
      }
      // последний удар с прыжком: взлёт за 8 тиков до удара
      int last = tk(h[2]);
      if (last > 10) at(last - 8, () -> launch(0, vyFor(8), 0));
   }

   private void slam() {
      use("slam");
      play("slam");
      busyFor("slam");
      at(tk(n(K + "slam.hit-sec")), () -> {
         area(n(K + "slam.radius"), n(K + "slam.damage-mult"), n(K + "slam.knockback"), 0);
         ring(5, 24);
         level.addSound(this, Sound.RANDOM_EXPLODE, 1f, 0.9f);
      });
   }

   private void roar() {
      use("roar");
      play("roar");
      busyFor("roar");
      at(tk(n(K + "roar.hit-sec")), () -> {
         area(n(K + "roar.radius"), n(K + "roar.damage-mult"), n(K + "roar.knockback"), (int) Math.ceil(n(K + "roar.fire-sec")));
         ring(7, 24);
         level.addSound(this, Sound.MOB_ENDERDRAGON_GROWL, 1f, 0.8f);
      });
   }

   private void turn(double diff) {
      cd.put("turn", tk(n(K + "turn.cooldown-sec") * cdMul()));
      boolean right = diff > 0;
      if (on(K + "turn.swap-lr")) right = !right;
      play(right ? "turn_r" : "turn_l");
      busyFor("turn");
      turnLeft = busy;
   }

   private void rage() {
      enraged = true;
      play("rage");
      busyFor("rage");
      lockRot = true;
      attackCd = Math.max(attackCd, busy);
      level.addSound(this, Sound.MOB_ENDERDRAGON_GROWL, 1.2f, 0.6f);
      at(tk(n(K + "rage.stomp-sec")), () -> {
         double r = n(K + "rage.stomp-radius");
         area(r, n(K + "rage.stomp-damage-mult") / dmgBuff(), n(K + "rage.knockback"), 0);
         ring(r, 32);
         level.addSound(this, Sound.RANDOM_EXPLODE, 1.2f, 0.6f);
      });
      if (onRage != null) onRage.run();
   }

   private boolean trySkill(Player t, double len) {
      if (gcd > 0) return false;
      List<String> ready = new ArrayList<>();
      for (String s : SKILLS) {
         if (!on(K + s + ".enabled") || cd.getOrDefault(s, 0) > 0) continue;
         if (len < n(K + s + ".range-min") || len > n(K + s + ".range-max")) continue;
         ready.add(s);
      }
      Collections.shuffle(ready, rnd);
      for (String s : ready) {
         if (rnd.nextDouble() * 100 >= n(K + s + ".chance")) continue;
         switch (s) {
            case "spin" -> spin();
            case "flip" -> flip();
            case "leap" -> leap(t);
            case "combo" -> combo();
            case "slam" -> slam();
            default -> roar();
         }
         return true;
      }
      return false;
   }

   // ---------- тик ----------
   @Override public boolean onUpdate(int tick) {
      if (closed) return false;
      int diff = Math.max(1, tick - lastUpdate);
      boolean up = super.onUpdate(tick);
      if (!isAlive()) return up;
      attackCd -= diff;
      gcd -= diff;
      thinkCd -= diff;
      for (Map.Entry<String, Integer> e : cd.entrySet()) e.setValue(e.getValue() - diff);
      if (busy > 0 && (busy -= diff) <= 0) {
         busy = 0;
         lockRot = false;
         turnLeft = 0;
         if (enraged) rageLoopCd = 0;
      }
      runTimers(diff);
      if (!isAlive() || closed) return true;
      for (int i = 0; i < Math.min(diff, 4); i++) physics();

      if (busy <= 0 && !airborne) {
         if (!enraged && on(K + "rage.enabled") && getHealth() <= getMaxHealth() * n(K + "rage.hp-percent") / 100.0) rage();
         else if (enraged && (rageLoopCd -= diff) <= 0) {
            play("rage_loop");
            rageLoopCd = 100;
         }
      }

      Player t = target();
      if (t == null) { updateMovement(); return true; }
      double dx = t.x - x, dz = t.z - z, len = Math.sqrt(dx * dx + dz * dz);
      double dYaw = wrap(Math.toDegrees(Math.atan2(-dx, dz)) - yaw);

      // плавный поворот к цели (на время анимации поворота - ровно за её длительность)
      if (!lockRot) {
         double step;
         if (turnLeft > 0) {
            step = dYaw / turnLeft;
            turnLeft = Math.max(0, turnLeft - diff);
         } else {
            double ts = n(K + "turn.track-speed") * diff;
            step = Math.max(-ts, Math.min(ts, dYaw));
         }
         setRotation(yaw + step, 0);
      }

      if (busy <= 0 && !airborne) {
         if (thinkCd <= 0) {
            thinkCd = Math.max(1, (int) n(K + "think-ticks"));
            boolean done = trySkill(t, len);
            if (!done && on(K + "turn.enabled") && cd.getOrDefault("turn", 0) <= 0 && Math.abs(dYaw) >= n(K + "turn.min-angle")
               && len <= n(K + "turn.range-max") && rnd.nextDouble() * 100 < n(K + "turn.chance")) {
               turn(dYaw);
               done = true;
            }
            if (!done && on(K + "attack.enabled") && attackCd <= 0 && len < n(K + "attack.range-max")) basicAttack();
         }
         if (busy <= 0 && len > 2.5) {
            double sp = 0.16 * diff * (enraged ? n(K + "rage.speed-mult") : 1);
            move(dx / len * sp, 0, dz / len * sp);
         }
      }
      updateMovement();
      return true;
   }
}
