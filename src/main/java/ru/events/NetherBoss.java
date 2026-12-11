package ru.events;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityLiving;
import cn.nukkit.entity.custom.*;
import cn.nukkit.entity.custom.EntityDefinition;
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
import cn.nukkit.level.Sound;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.AnimateEntityPacket;
import cn.nukkit.network.protocol.PlaySoundPacket;
import cn.nukkit.registry.Registries;
import cn.nukkit.utils.Config;
import java.util.*;

/**
 * Свой незер-босс. Модель и анимации лежат в ресурспаке RuppimBoss.
 * Умения привязаны к анимациям: урон наносится в тот момент, когда по анимации идёт удар.
 * Все числа читаются из decay.yml (раздел skills), см. {@link #DEFAULTS}.
 */
public final class NetherBoss extends EntityLiving implements CustomEntity {
   public static final String ID = "ruppim:nether_boss";
   private static final String ANIM = "animation.ruppim_boss.";
   private static final String CTRL = "controller.animation.ruppim_boss.";

   // ====================================================================
   //  Настройки (значения по умолчанию и комментарии для decay.yml)
   // ====================================================================

   /** путь в конфиге -> значение по умолчанию (порядок важен: так пишется файл) */
   static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();
   /** путь в конфиге -> комментарий (может быть многострочным) */
   static final Map<String, String> COMMENTS = new LinkedHashMap<>();

   private static void d(String k, Object v, String comment) {
      DEFAULTS.put(k, v);
      if (comment != null) COMMENTS.put(k, comment);
   }

   private static void skillDefaults(String n, String title, boolean en, double cd, int chance, double min, double max, double dmg, double radius, double kb, String hitKey, Object hits, String hitComment) {
      String p = "skills." + n + ".";
      COMMENTS.put("skills." + n, title);
      d(p + "enabled", en, "Включено ли умение");
      d(p + "cooldown-sec", cd, "Кулдаун умения, сек");
      d(p + "chance", chance, "Шанс выбора (вес): чем больше, тем чаще босс выбирает это умение среди доступных. 0 = никогда");
      d(p + "min-range", min, "Минимальная дистанция до цели для запуска, блоков");
      d(p + "max-range", max, "Максимальная дистанция до цели для запуска, блоков");
      d(p + "damage-mult", dmg, "Множитель урона (от boss-damage)");
      d(p + "radius", radius, "Радиус поражения, блоков");
      d(p + "knockback", kb, "Сила отбрасывания");
      d(p + hitKey, hits, hitComment);
   }

   static {
      COMMENTS.put("skills", "Умения босса. Каждое умение привязано к своей анимации из ресурспака RuppimBoss.\n"
         + "Время ударов (…-sec) указано в секундах от начала анимации.\n"
         + "Правки применяются после /event decay reload.");
      d("skills.global-cooldown-sec", 1.2, "Пауза между любыми двумя умениями, сек");
      d("skills.move-speed", 0.16, "Скорость ходьбы босса к цели (блоков за тик)");
      d("skills.rotate-speed", 7.0, "Скорость плавного поворота к цели (градусов за тик)");

      COMMENTS.put("skills.turn", "Быстрый поворот (animation.ruppim_boss.turn_l / turn_r, 0.7 с).\n"
         + "Запускается, когда цель оказалась сбоку или сзади; босс при этом плавно доворачивается.");
      d("skills.turn.enabled", true, "Включить анимации поворота");
      d("skills.turn.min-angle", 55.0, "Минимальный угол до цели (градусов), с которого запускается поворот");
      d("skills.turn.cooldown-sec", 1.5, "Кулдаун поворота, сек");
      d("skills.turn.chance", 100, "Шанс запуска поворота при выполнении условий, % (0-100)");

      skillDefaults("attack", "Обычный удар (animation.ruppim_boss.attack, 1.0 с)", true, 1.5, 50, 0, 3.2, 1.0, 3.8, 0.6, "hit-times-sec", Arrays.asList(0.5), "Момент удара в анимации, сек");
      skillDefaults("slam", "Удар об землю (animation.ruppim_boss.slam, 1.6 с)", true, 8.0, 20, 0, 9, 1.4, 7.0, 1.1, "hit-times-sec", Arrays.asList(1.0), "Момент удара в анимации, сек");
      skillDefaults("roar", "Огненный рёв (animation.ruppim_boss.roar, 1.8 с)", true, 8.0, 15, 0, 9, 0.6, 10.0, 0.2, "hit-times-sec", Arrays.asList(1.0), "Момент волны в анимации, сек");
      d("skills.roar.fire-sec", 5, "Сколько секунд горят игроки, задетые рёвом");

      skillDefaults("spin", "Прокрут (animation.ruppim_boss.spin, 1.3 с): два оборота, удар по кругу", true, 9.0, 25, 0, 5.5, 1.1, 4.0, 1.0, "hit-times-sec", Arrays.asList(0.45, 0.85), "Моменты ударов в анимации, сек (около 0.4-0.9)");

      skillDefaults("flip", "Сальто (animation.ruppim_boss.flip, 1.6 с): прыжок вверх и приземление с ударной волной", true, 12.0, 15, 2, 14, 1.5, 5.0, 1.2, "land-sec", 1.1, "Момент приземления и ударной волны в анимации, сек");
      d("skills.flip.launch-sec", 0.3, "Момент отрыва от земли, сек");
      d("skills.flip.drift", 0.18, "Максимальная скорость сдвига к цели в полёте (блоков за тик)");

      skillDefaults("leap", "Прыжок на игрока (animation.ruppim_boss.leap, 1.5 с): рывок к цели и удар сверху", true, 14.0, 18, 5, 16, 1.6, 4.5, 1.3, "hit-sec", 0.95, "Момент удара (приземления) в анимации, сек");
      d("skills.leap.launch-sec", 0.3, "Момент рывка (отрыв от земли), сек");

      skillDefaults("combo", "Комбо (animation.ruppim_boss.combo, 2.2 с): три удара подряд, последний с прыжком", true, 10.0, 22, 0, 5.0, 1.0, 4.0, 0.7, "hit-times-sec", Arrays.asList(0.4, 1.15, 1.7), "Моменты трёх ударов в анимации, сек");
      d("skills.combo.last-damage-mult", 1.5, "Во сколько раз последний удар сильнее остальных");
      d("skills.combo.last-radius", 5.0, "Радиус последнего удара (с прыжком), блоков");
      d("skills.combo.last-knockback", 1.2, "Отбрасывание последнего удара");

      COMMENTS.put("skills.rage", "Ярость (animation.ruppim_boss.rage, 2.4 с, один раз, затем rage_loop).\n"
         + "Срабатывает один раз, когда здоровье босса опускается ниже порога.\n"
         + "После этого босс в бешенстве: больше урон, выше скорость, короче кулдауны.");
      d("skills.rage.enabled", true, "Включить ярость");
      d("skills.rage.hp-percent", 50, "Порог здоровья, %: ярость начинается, когда HP ниже");
      d("skills.rage.damage-mult", 1.5, "Множитель урона в ярости");
      d("skills.rage.speed-mult", 1.35, "Множитель скорости ходьбы в ярости");
      d("skills.rage.cooldown-mult", 0.6, "Множитель кулдаунов в ярости (0.6 = на 40% короче)");
      d("skills.rage.stomp-sec", 1.5, "Момент топота в анимации ярости, сек");
      d("skills.rage.stomp-radius", 7.0, "Радиус ударной волны от топота, блоков");
      d("skills.rage.stomp-damage-mult", 0.5, "Множитель урона от топота (0 = без урона)");
      d("skills.rage.stomp-knockback", 1.0, "Отбрасывание от топота");
      d("skills.rage.loop-resend-sec", 8, "Как часто повторно отправлять rage_loop игрокам (чтобы подошедшие позже тоже видели дрожь), сек");
      COMMENTS.put("skills.hurt", "Реакция на удары по боссу (animation.ruppim_boss.hurt_l / hurt_r / hurt_b / hurt_heavy).\n"
         + "Сторона выбирается по тому, откуда пришёл удар; накладывается поверх ходьбы и умений.");
      d("skills.hurt.enabled", true, "Включить реакцию на получение урона");
      d("skills.hurt.cooldown-sec", 0.45, "Минимальная пауза между реакциями, сек (чтобы частые удары не дёргали босса)");
      d("skills.hurt.heavy-percent", 6.0, "Удар, отнявший за раз столько % от макс. HP, вызывает тяжёлую реакцию (hurt_heavy)");
      d("skills.hurt.mirror", false, "Поменять стороны реакции местами (если босс отклоняется не в ту сторону)");
      COMMENTS.put("skills.stagger", "Оглушение (animation.ruppim_boss.stagger, 1.3 с): много урона за короткое время.");
      d("skills.stagger.enabled", true, "Включить оглушение");
      d("skills.stagger.damage-percent", 10.0, "Сколько % от макс. HP нужно отнять за окно, чтобы босс пошатнулся");
      d("skills.stagger.window-sec", 4.0, "Окно, за которое считается урон, сек");
      d("skills.stagger.cooldown-sec", 20.0, "Кулдаун оглушения, сек");
      COMMENTS.put("skills.spawn", "Появление (animation.ruppim_boss.spawn, 2.8 с): играет, когда босс впервые видит игрока. Во время него босс неуязвим.");
      d("skills.spawn.enabled", true, "Включить анимацию появления");
      COMMENTS.put("skills.taunt", "Насмешка (animation.ruppim_boss.taunt, 1.8 с): когда босс убил игрока.");
      d("skills.taunt.enabled", true, "Включить насмешку");
      d("skills.taunt.cooldown-sec", 15.0, "Кулдаун насмешки, сек");
      COMMENTS.put("skills.death", "Смерть (animation.ruppim_boss.death, 2.8 с).");
      d("skills.death.corpse-sec", 4.0, "Сколько секунд тело лежит перед исчезновением (не меньше 2.8 - длины анимации)");
      COMMENTS.put("skills.look", "Взгляд (animation.ruppim_boss.look): голова плавно поворачивается к цели.");
      d("skills.look.enabled", true, "Босс следит головой за целью");
      COMMENTS.put("skills.recoil", "Отталкивание босса, когда его бьют.");
      d("skills.recoil.power", 0.14, "Сила отталкивания назад (0 = выключить)");
      d("skills.recoil.hop", 0.07, "Подскок при ударе");
      COMMENTS.put("skills.exhausted", "Добивание: на малом HP босс выдыхается - только обычные удары, без прыжков и насмешек.");
      d("skills.exhausted.hp-percent", 8.0, "Порог здоровья, % (0 = выключить)");
      d("skills.player-knockback.mult", 0.35, "Во сколько раз ослабить отбрасывание игроков умениями босса");
      d("skills.player-knockback.cooldown-sec", 1.5, "Не отбрасывать одного игрока чаще, чем раз в N секунд");
      d("skills.sounds.custom", true, "Многослойные звуки босса");
      d("skills.sounds.volume", 1.0, "Множитель громкости своих звуков");
      d("skills.attack.alternate", true, "Чередовать обычный удар с обратным (animation.ruppim_boss.attack_b)");

      // ---- умения когтями (RuppimBoss 2.0.0) ----
      COMMENTS.put("skills.claws", "Общие настройки ударов когтями (swipe, cross, pounce, frenzy).");
      d("skills.claws.bleed-sec", 3, "Кровотечение (эффект иссушения) после удара когтями, сек. 0 = выключить");
      d("skills.claws.cone-angle", 150.0, "Ширина разреза перед боссом, градусов (кого задевают удары когтями)");
      skillDefaults("swipe", "Разрез когтями (animation.ruppim_boss.claw_swipe / claw_swipe_l, 1.1 с): широкий горизонтальный удар, лапы чередуются", true, 4.0, 35, 0, 4.2, 1.1, 4.5, 0.8, "hit-times-sec", Arrays.asList(0.55), "Момент удара в анимации, сек");
      skillDefaults("cross", "Крест (animation.ruppim_boss.cross_slash, 1.4 с): обе лапы над головой и крест-накрест вниз", true, 7.0, 22, 0, 4.5, 1.5, 4.5, 1.0, "hit-times-sec", Arrays.asList(0.7), "Момент удара в анимации, сек");
      skillDefaults("pounce", "Наброс (animation.ruppim_boss.pounce, 1.85 с): прыжок на игрока, придавливает лапами и рвёт когтями", true, 12.0, 20, 4.5, 14, 1.4, 3.5, 0.4, "hit-times-sec", Arrays.asList(1.05, 1.25, 1.45), "Приземление и два рывка когтями, сек");
      d("skills.pounce.launch-sec", 0.45, "Момент прыжка, сек");
      d("skills.pounce.rip-damage-mult", 0.5, "Урон рывков когтями после приземления (доля от damage-mult)");
      d("skills.pounce.pin-sec", 1.5, "Сколько секунд придавленный игрок замедлен");
      skillDefaults("frenzy", "Неистовство когтей (animation.ruppim_boss.frenzy, 2.6 с): шесть разрезов попеременно на ходу и добивающий удар обеими лапами", true, 14.0, 30, 0, 5.0, 0.6, 4.2, 0.3, "hit-times-sec", Arrays.asList(0.35, 0.6, 0.85, 1.1, 1.35, 1.6, 2.05), "Моменты ударов, сек (последний - добивающий)");
      d("skills.frenzy.rage-only", true, "Только в ярости");
      d("skills.frenzy.step", 0.3, "Шаг вперёд на каждом разрезе, блоков");
      d("skills.frenzy.last-damage-mult", 2.0, "Во сколько раз добивающий удар сильнее разреза");
      d("skills.frenzy.last-radius", 5.5, "Радиус добивающего удара, блоков");
      d("skills.frenzy.last-knockback", 1.2, "Отбрасывание добивающего удара");
      skillDefaults("rake", "Разрыв земли (animation.ruppim_boss.rake, 1.7 с): втыкает когти в землю и рвёт - огненная полоса вперёд", true, 10.0, 18, 2, 12, 1.2, 10.0, 0.9, "hit-times-sec", Arrays.asList(0.9), "Момент волны, сек");
      d("skills.rake.width", 2.2, "Ширина огненной полосы, блоков (radius = её длина)");
      d("skills.rake.fire-sec", 3, "Сколько секунд горят задетые");
      COMMENTS.put("skills.sharpen", "Точит когти (animation.ruppim_boss.sharpen, 2.4 с): когда рядом нет цели, с искрами и скрежетом.");
      d("skills.sharpen.enabled", true, "Включить");
      d("skills.sharpen.cooldown-sec", 18.0, "Как часто, сек");
   }

   enum Kind {
      ATTACK("attack", "attack", 1.0, true),
      SLAM("slam", "slam", 1.6, true),
      ROAR("roar", "roar", 1.8, true),
      SPIN("spin", "spin", 1.3, true),
      FLIP("flip", "flip", 1.6, true),
      LEAP("leap", "leap", 1.5, true),
      COMBO("combo", "combo", 2.2, true),
      RAGE("rage", "rage", 2.4, false),
      SPAWN("spawn", "spawn", 2.8, false),
      STAGGER("stagger", "stagger", 1.3, false),
      TAUNT("taunt", "taunt", 1.8, false),
      SWIPE("swipe", "claw_swipe", 1.1, true),
      CROSS("cross", "cross_slash", 1.4, true),
      POUNCE("pounce", "pounce", 1.85, true),
      FRENZY("frenzy", "frenzy", 2.6, true),
      RAKE("rake", "rake", 1.7, true),
      SHARPEN("sharpen", "sharpen", 2.4, false);

      final String key, anim;
      final double len;
      /** участвует ли в случайном выборе */
      final boolean pick;

      Kind(String key, String anim, double len, boolean pick) { this.key = key; this.anim = anim; this.len = len; this.pick = pick; }
   }

   static final class Skill {
      boolean enabled;
      double cd, min, max, dmg, radius, kb;
      int chance;
      double[] hits = new double[0];
   }

   static final class Settings {
      final Skill[] sk = new Skill[Kind.values().length];
      double gcd, move, rotate;
      boolean turnOn;
      double turnAngle, turnCd;
      int turnChance;
      double roarFire;
      double flipLaunch, flipDrift, leapLaunch, comboLastMult, comboLastRadius, comboLastKb;
      boolean rageOn;
      double ragePct, rageDmg, rageSpeed, rageCd, stompSec, stompRadius, stompDmg, stompKb, loopResend;
      boolean hurtOn, hurtMirror, staggerOn, introOn, tauntOn, lookOn, attackAlt;
      double recoil, recoilUp, exhaustedPct, soundVolume;
      boolean customSounds;
      double pushMult, pushCd;
      double hurtCd, hurtHeavyPct, staggerPct, staggerWindow, staggerCd, tauntCd, corpseSec;
      double bleedSec, coneAngle, pounceLaunch, pounceRip, pouncePin, frenzyStep, frenzyLastMult, frenzyLastRadius, frenzyLastKb, rakeWidth, rakeFire, sharpenCd;
      boolean frenzyRageOnly, sharpenOn;
   }

   static volatile Settings S = new Settings();

   private static double num(Config c, String k) {
      Object def = DEFAULTS.get(k);
      double dv = def instanceof Number n ? n.doubleValue() : 0;
      try {
         Object v = c.exists(k) ? c.get(k) : def;
         if (v instanceof Number n) return n.doubleValue();
         if (v instanceof String s) return Double.parseDouble(s.trim().replace(',', '.'));
      } catch (Exception ignored) { }
      return dv;
   }

   private static boolean bool(Config c, String k) {
      Object def = DEFAULTS.get(k);
      Object v = c.exists(k) ? c.get(k) : def;
      if (v instanceof Boolean b) return b;
      if (v instanceof String s) return s.equalsIgnoreCase("true");
      return def instanceof Boolean b && b;
   }

   private static double[] nums(Config c, String k) {
      Object def = DEFAULTS.get(k);
      Object v = c.exists(k) ? c.get(k) : def;
      List<Double> out = new ArrayList<>();
      try {
         if (v instanceof Collection<?> col) {
            for (Object o : col) {
               if (o instanceof Number n) out.add(n.doubleValue());
               else if (o != null) out.add(Double.parseDouble(o.toString().trim().replace(',', '.')));
            }
         } else if (v instanceof Number n) {
            out.add(n.doubleValue());
         }
      } catch (Exception e) {
         out.clear();
      }
      if (out.isEmpty() && def != null) {
         if (def instanceof Collection<?> col) for (Object o : col) out.add(((Number) o).doubleValue());
         else if (def instanceof Number n) out.add(n.doubleValue());
      }
      double[] r = new double[out.size()];
      for (int i = 0; i < r.length; i++) r[i] = Math.max(0, out.get(i));
      return r;
   }

   /** читает раздел skills из конфига (вызывается при старте и /event decay reload) */
   static void load(Config c) {
      Settings s = new Settings();
      s.gcd = num(c, "skills.global-cooldown-sec");
      s.move = num(c, "skills.move-speed");
      s.rotate = Math.max(1, num(c, "skills.rotate-speed"));
      s.turnOn = bool(c, "skills.turn.enabled");
      s.turnAngle = num(c, "skills.turn.min-angle");
      s.turnCd = num(c, "skills.turn.cooldown-sec");
      s.turnChance = (int) num(c, "skills.turn.chance");
      for (Kind k : Kind.values()) {
         if (!k.pick) { s.sk[k.ordinal()] = new Skill(); continue; }
         String p = "skills." + k.key + ".";
         Skill x = new Skill();
         x.enabled = bool(c, p + "enabled");
         x.cd = num(c, p + "cooldown-sec");
         x.chance = (int) num(c, p + "chance");
         x.min = num(c, p + "min-range");
         x.max = num(c, p + "max-range");
         x.dmg = num(c, p + "damage-mult");
         x.radius = num(c, p + "radius");
         x.kb = num(c, p + "knockback");
         String hk = switch (k) {
            case FLIP -> "land-sec";
            case LEAP -> "hit-sec";
            default -> "hit-times-sec";
         };
         x.hits = nums(c, p + hk);
         s.sk[k.ordinal()] = x;
      }
      s.roarFire = num(c, "skills.roar.fire-sec");
      s.flipLaunch = num(c, "skills.flip.launch-sec");
      s.flipDrift = num(c, "skills.flip.drift");
      s.leapLaunch = num(c, "skills.leap.launch-sec");
      s.comboLastMult = num(c, "skills.combo.last-damage-mult");
      s.comboLastRadius = num(c, "skills.combo.last-radius");
      s.comboLastKb = num(c, "skills.combo.last-knockback");
      s.rageOn = bool(c, "skills.rage.enabled");
      s.ragePct = num(c, "skills.rage.hp-percent");
      s.rageDmg = num(c, "skills.rage.damage-mult");
      s.rageSpeed = num(c, "skills.rage.speed-mult");
      s.rageCd = num(c, "skills.rage.cooldown-mult");
      s.stompSec = num(c, "skills.rage.stomp-sec");
      s.stompRadius = num(c, "skills.rage.stomp-radius");
      s.stompDmg = num(c, "skills.rage.stomp-damage-mult");
      s.stompKb = num(c, "skills.rage.stomp-knockback");
      s.loopResend = num(c, "skills.rage.loop-resend-sec");
      s.hurtOn = bool(c, "skills.hurt.enabled");
      s.hurtCd = num(c, "skills.hurt.cooldown-sec");
      s.hurtHeavyPct = num(c, "skills.hurt.heavy-percent");
      s.hurtMirror = bool(c, "skills.hurt.mirror");
      s.staggerOn = bool(c, "skills.stagger.enabled");
      s.staggerPct = num(c, "skills.stagger.damage-percent");
      s.staggerWindow = num(c, "skills.stagger.window-sec");
      s.staggerCd = num(c, "skills.stagger.cooldown-sec");
      s.introOn = bool(c, "skills.spawn.enabled");
      s.tauntOn = bool(c, "skills.taunt.enabled");
      s.tauntCd = num(c, "skills.taunt.cooldown-sec");
      s.corpseSec = Math.max(2.8, num(c, "skills.death.corpse-sec"));
      s.lookOn = bool(c, "skills.look.enabled");
      s.attackAlt = bool(c, "skills.attack.alternate");
      s.recoil = Math.max(0, num(c, "skills.recoil.power"));
      s.recoilUp = Math.max(0, num(c, "skills.recoil.hop"));
      s.exhaustedPct = num(c, "skills.exhausted.hp-percent");
      s.customSounds = bool(c, "skills.sounds.custom");
      s.soundVolume = num(c, "skills.sounds.volume");
      s.pushMult = Math.max(0, num(c, "skills.player-knockback.mult"));
      s.pushCd = num(c, "skills.player-knockback.cooldown-sec");
      s.bleedSec = Math.max(0, num(c, "skills.claws.bleed-sec"));
      s.coneAngle = Math.max(10, Math.min(360, num(c, "skills.claws.cone-angle")));
      s.pounceLaunch = num(c, "skills.pounce.launch-sec");
      s.pounceRip = num(c, "skills.pounce.rip-damage-mult");
      s.pouncePin = num(c, "skills.pounce.pin-sec");
      s.frenzyRageOnly = bool(c, "skills.frenzy.rage-only");
      s.frenzyStep = num(c, "skills.frenzy.step");
      s.frenzyLastMult = num(c, "skills.frenzy.last-damage-mult");
      s.frenzyLastRadius = num(c, "skills.frenzy.last-radius");
      s.frenzyLastKb = num(c, "skills.frenzy.last-knockback");
      s.rakeWidth = Math.max(0.5, num(c, "skills.rake.width"));
      s.rakeFire = num(c, "skills.rake.fire-sec");
      s.sharpenOn = bool(c, "skills.sharpen.enabled");
      s.sharpenCd = num(c, "skills.sharpen.cooldown-sec");
      S = s;
   }

   // ====================================================================
   //  Сущность
   // ====================================================================

   private record Evt(int at, Runnable run) { }

   private static final Random RND = new Random();
   private static final double GRAVITY = 0.08;

   double damage = 8;

   private Kind cur;                       // текущее умение (null = свободен)
   private int st, stLen;                  // тик внутри умения и его длина
   private boolean trackWhileCast;         // доворачивать к цели во время умения
   private final List<Evt> tl = new ArrayList<>();
   private final int[] cd = new int[Kind.values().length];
   private int gcd = 20;

   private boolean raged, raging, swipeAlt;
   private int sharpenCdT = 200;
   private int loopT;

   private boolean turning;
   private int turnLeft, turnCd;

   private double lastTx, lastTz;
   private boolean hasLast;

   private boolean introDone, atkAlt;
   private int age, hurtCdT, staggerCdT, tauntCdT, deathT;
   private final ArrayDeque<double[]> dmgLog = new ArrayDeque<>();   // {тик, урон} для оглушения
   private Player lastTarget;
   private int recoilT, recoilCdT;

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

   /** в бешенстве ли босс (для имени над головой) */
   boolean isEnraged() { return raged; }

   /** при повторном появлении раненого босса не проигрываем неуязвимое появление */
   void skipIntro() { introDone = true; }

   private boolean exhausted() { return getHealth() <= getMaxHealth() * S.exhaustedPct / 100.0; }

   @Override public void knockBack(Entity attacker, double dmg, double dx, double dz, double base) {
      Settings s = S;
      if (s.recoil <= 0 || recoilCdT > 0 || dying || cur == Kind.SPAWN || cur == Kind.FLIP || cur == Kind.LEAP || cur == Kind.POUNCE) return;
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len < 0.001) return;
      double k = s.recoil * (dmg >= getMaxHealth() * s.hurtHeavyPct / 100.0 ? 1.3 : 1);
      motionX = dx / len * k;
      motionZ = dz / len * k;
      if (onGround) motionY = s.recoilUp;
      recoilT = 5;
      recoilCdT = 12;
      for (int i = 0; i < 6; i++) {
         level.addParticleEffect(add(-dx / len * 0.7 + RND.nextDouble() * 0.6 - 0.3, 1.4 + RND.nextDouble(), -dz / len * 0.7 + RND.nextDouble() * 0.6 - 0.3),
            "minecraft:basic_crit_particle");
      }
   }

   int[] zone;   // выделенная область босса {x1,y1,z1,x2,y2,z2}

   private void keepInZone() {
      if (zone == null) return;
      double nx = Math.max(zone[0] + 0.5, Math.min(zone[3] + 0.5, x)), nz = Math.max(zone[2] + 0.5, Math.min(zone[5] + 0.5, z));
      if (nx != x || nz != z) { motionX = 0; motionZ = 0; setPosition(new Vector3(nx, y, nz)); }
   }

   // ---------- анимации ----------

   private void send(String anim, String stopExpr) {
      AnimateEntityPacket pk = new AnimateEntityPacket();
      pk.animation = ANIM + anim;
      pk.nextState = "default";
      pk.stopExpression = stopExpr;
      pk.controller = CTRL + anim;
      pk.entityRuntimeIds = new ArrayList<>(Collections.singletonList(getId()));
      for (Player p : getViewers().values()) p.dataPacket(pk);
   }

   /** запустить анимацию всем, кто видит босса */
   void play(String anim) { send(anim, "query.any_animation_finished"); }

   /** остановить анимацию (нужно для зацикленной rage_loop) */
   private void stopAnim(String anim) {
      send(anim, "1.0");
      if (anim.equals("rage_loop")) send("rage_walk", "1.0");
   }

   private void startLoop() {
      if (!raging) return;
      play("rage_loop");
      play("rage_walk");   // тяжёлая походка в ярости (слой поверх rage_loop)
      loopT = Math.max(20, ticks(S.loopResend));
   }

   private boolean dying, finalKill;

   @Override public void setHealth(float health) {
      if (health < 1 && !finalKill && !closed && level != null && isAlive()) {
         startDying();
         super.setHealth(1);
         return;
      }
      super.setHealth(health);
   }

   @Override public void kill() {
      if (!finalKill && !closed && isAlive()) { startDying(); return; }
      super.kill();
   }

   private void startDying() {
      if (dying) return;
      dying = true;
      deathT = 0;
      if (raging) stopAnim("rage_loop");
      raging = false;
      tl.clear();
      cur = null;
      turning = false;
      motionX = 0;
      motionZ = 0;
      setNameTagVisible(false);
      setNameTagAlwaysVisible(false);
      scheduleUpdate();
   }

   /** пока играет анимация смерти, босс для сервера жив: клиент не убирает модель раньше времени */
   private boolean dyingTick() {
      deathT++;
      if (deathT == 2) {
         send("death", "0.0");
         sfx(Sound.MOB_RAVAGER_DEATH, 1.5f, 0.6f);
      }
      if (deathT == 2 + ticks(2.28)) {
         sfx(Sound.RANDOM_EXPLODE, 1.2f, 0.6f);
         ring(3.5, null);
      }
      physics(1);
      updateMovement();
      if (deathT >= ticks(S.corpseSec)) {
         sfx(Sound.MOB_WITHER_DEATH, 1f, 1.2f);
         finalKill = true;
         super.setHealth(0);   // здесь срабатывает EntityDeathEvent: лут и награды
         despawnFromAll();
         close();
         return false;
      }
      return true;
   }

   // ---------- реакция на удары ----------

   @Override public boolean attack(EntityDamageEvent ev) {
      if (isAlive() && cur == Kind.SPAWN) {   // во время появления неуязвим
         ev.setCancelled(true);
         return false;
      }
      if (dying) { ev.setCancelled(true); return false; }
      if (closed || !isAlive()) return false;
      // каждый удар засчитывается сразу: без кадров неуязвимости быстрые тычки не игнорируются
      attackTime = 0;
      noDamageTicks = 0;
      boolean r = super.attack(ev);
      if (r && !ev.isCancelled() && isAlive() && !dying) {
         if (getHealth() < 2f) { startDying(); return r; }   // не висим на последних каплях
         onHurt(ev, ev.getFinalDamage());
      }
      return r;
   }

   private void onHurt(EntityDamageEvent ev, double dmg) {
      Settings s = S;
      cancelSharpen();
      dmgLog.addLast(new double[]{age, dmg});
      int win = ticks(s.staggerWindow);
      while (!dmgLog.isEmpty() && age - dmgLog.peekFirst()[0] > win) dmgLog.pollFirst();
      double acc = 0;
      for (double[] e : dmgLog) acc += e[1];
      double max = getMaxHealth();

      // оглушение: много урона за короткое время, пока босс не занят умением
      if (s.staggerOn && staggerCdT <= 0 && cur == null && !turning && !exhausted() && acc >= max * s.staggerPct / 100.0) {
         staggerCdT = ticks(s.staggerCd);
         dmgLog.clear();
         cast(Kind.STAGGER, null);
         return;
      }
      if (!s.hurtOn || hurtCdT > 0) return;
      hurtCdT = ticks(s.hurtCd);
      boolean heavy = dmg >= max * s.hurtHeavyPct / 100.0;
      String an = "hurt_l";
      if (ev instanceof EntityDamageByEntityEvent e && e.getDamager() != null) {
         double rel = wrap(yawTo(e.getDamager().x - x, e.getDamager().z - z) - yaw);
         if (Math.abs(rel) > 125) an = "hurt_b";
         else {
            boolean right = rel > 0;
            if (s.hurtMirror) right = !right;
            an = right ? "hurt_r" : "hurt_l";
         }
      }
      if (heavy) an = "hurt_heavy";
      play(an);
      sfx(heavy ? Sound.MOB_RAVAGER_HURT : Sound.MOB_IRONGOLEM_HIT, 1f, heavy ? 0.7f : 0.8f);
   }

   // ---------- вспомогательное ----------

   private static int ticks(double sec) { return (int) Math.round(sec * 20); }

   private static double wrap(double a) {
      a %= 360;
      if (a > 180) a -= 360;
      if (a <= -180) a += 360;
      return a;
   }

   private static double yawTo(double dx, double dz) { return Math.toDegrees(Math.atan2(-dx, dz)); }

   private double rageDamage(Settings s) { return raging || (raged && cur == Kind.RAGE) ? s.rageDmg : 1; }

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

   private void face(double yaw) {
      double yy = wrap(yaw);
      setRotation(yy, 0, yy);
   }

   private void rotateTo(double targetYaw, double step) {
      double diff = wrap(targetYaw - yaw);
      face(yaw + Math.max(-step, Math.min(step, diff)));
   }

   private final Map<UUID, Integer> pushed = new HashMap<>();

   private void hurt(Player p, double dmg, double kb) {
      p.noDamageTicks = 0; // у умений с несколькими ударами иммунитет после первого не должен гасить второй
      EntityDamageByEntityEvent ev = new EntityDamageByEntityEvent(this, p, EntityDamageEvent.DamageCause.ENTITY_ATTACK, (float) dmg);
      ev.setKnockBack(0);
      if (p.attack(ev)) {
         Settings s = S;
         if (age - pushed.getOrDefault(p.getUniqueId(), -1000) < ticks(s.pushCd)) return;
         pushed.put(p.getUniqueId(), age);
         double dx = p.x - x, dz = p.z - z, len = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
         double k = kb * s.pushMult;
         p.setMotion(new Vector3(dx / len * k, 0.22, dz / len * k));
      }
   }

   /** урон по кругу вокруг босса; возвращает задетых игроков */
   private List<Player> aoe(double radius, double mult, double kb) {
      Settings s = S;
      List<Player> hit = new ArrayList<>();
      double dmg = damage * mult * rageDamage(s);
      for (Player p : new ArrayList<>(level.getPlayers().values())) {
         if (!p.isAlive() || !p.isSurvival() && !p.isAdventure()) continue;
         double dx = p.x - x, dz = p.z - z;
         if (Math.sqrt(dx * dx + dz * dz) > radius || Math.abs(p.y - y) > radius + 2) continue;
         hurt(p, dmg, kb);
         hit.add(p);
      }
      return hit;
   }

   /** слои игровых звуков с пониженным тоном (отключается skills.sounds.custom) */
   private void sfx(Sound vanilla, float volume, float pitch) {
      Settings s = S;
      if (!s.customSounds) {
         level.addSound(this, vanilla, volume, pitch);
         return;
      }
      float v = (float) (volume * s.soundVolume);
      switch (vanilla) {
         case MOB_IRONGOLEM_HIT -> { layer("mob.ravager.hurt", v * 0.8f, 0.8f); layer("mob.irongolem.hit", v * 0.5f, 0.6f); }
         case MOB_RAVAGER_HURT -> { layer("mob.warden.hurt", v, 0.8f); layer("mob.irongolem.hit", v * 0.7f, 0.5f); }
         case MOB_IRONGOLEM_THROW -> { layer("item.trident.throw", v, 0.6f); layer("mob.ravager.bite", v * 0.7f, 0.7f); }
         case RANDOM_EXPLODE -> { layer("mace.smash_ground_heavy", v, 0.8f); layer("random.explode", v * 0.4f, 0.55f); }
         case MOB_RAVAGER_ROAR -> { layer("mob.warden.roar", v, 0.8f); layer("mob.ravager.roar", v * 0.6f, 0.7f); }
         case MOB_ENDERDRAGON_GROWL -> { layer("mob.warden.angry", v, 0.7f); layer("mob.enderdragon.growl", v * 0.7f, 0.7f); }
         case MOB_WARDEN_EMERGE -> layer("mob.warden.emerge", v, 0.85f);
         case MOB_RAVAGER_STUN -> layer("mob.ravager.stun", v, 0.7f);
         case MOB_RAVAGER_CELEBRATE -> layer("mob.warden.sonic_charge", v, 0.7f);
         case MOB_RAVAGER_DEATH -> { layer("mob.warden.death", v, 0.8f); layer("mob.ravager.death", v * 0.6f, 0.6f); }
         case MOB_WITHER_DEATH -> layer("mob.wither.death", v * 0.7f, 0.8f);
         default -> level.addSound(this, vanilla, volume, pitch);
      }
   }

   private void layer(String name, float volume, float pitch) {
      PlaySoundPacket pk = new PlaySoundPacket();
      pk.name = name;
      pk.x = getFloorX();
      pk.y = getFloorY() + 2;
      pk.z = getFloorZ();
      pk.volume = volume;
      pk.pitch = pitch * (0.95f + RND.nextFloat() * 0.1f);
      for (Player p : getViewers().values()) p.dataPacket(pk);
   }

   private void ring(double r, Sound snd) {
      for (int i = 0; i < 24; i++) {
         double a = Math.PI * 2 * i / 24;
         level.addParticleEffect(add(Math.cos(a) * r, 0.3, Math.sin(a) * r), "minecraft:basic_flame_particle");
      }
      if (snd != null) sfx(snd, 1f, 1f);
   }

   /** куда смотрит босс (единичный вектор по земле) */
   private double[] fwd() {
      double r = Math.toRadians(yaw);
      return new double[]{-Math.sin(r), Math.cos(r)};
   }

   /** удар когтями перед собой: конус angle градусов, радиус radius */
   private List<Player> cone(double radius, double angle, double mult, double kb, boolean claws) {
      Settings s = S;
      List<Player> hit = new ArrayList<>();
      double dmg = damage * mult * rageDamage(s);
      double[] f = fwd();
      double half = Math.cos(Math.toRadians(Math.min(359, angle) / 2));
      for (Player p : new ArrayList<>(level.getPlayers().values())) {
         if (!p.isAlive() || !p.isSurvival() && !p.isAdventure()) continue;
         double dx = p.x - x, dz = p.z - z, len = Math.sqrt(dx * dx + dz * dz);
         if (len > radius || Math.abs(p.y - y) > 3.5) continue;
         if (len > 1.2 && angle < 359 && (dx * f[0] + dz * f[1]) / len < half) continue;
         hurt(p, dmg, kb);
         if (claws) bleed(p);
         hit.add(p);
      }
      return hit;
   }

   /** полоса вперёд длиной len и шириной width */
   private List<Player> line(double len, double width, double mult, double kb) {
      Settings s = S;
      List<Player> hit = new ArrayList<>();
      double dmg = damage * mult * rageDamage(s);
      double[] f = fwd();
      for (Player p : new ArrayList<>(level.getPlayers().values())) {
         if (!p.isAlive() || !p.isSurvival() && !p.isAdventure()) continue;
         double dx = p.x - x, dz = p.z - z;
         double along = dx * f[0] + dz * f[1], side = Math.abs(-dx * f[1] + dz * f[0]);
         if (along < -0.5 || along > len || side > width / 2 + 0.4 || Math.abs(p.y - y) > 3) continue;
         hurt(p, dmg, kb);
         hit.add(p);
      }
      return hit;
   }

   private void bleed(Player p) {
      double sec = S.bleedSec;
      if (sec <= 0 || !p.isAlive()) return;
      try {
         p.addEffect(cn.nukkit.entity.effect.Effect.get(cn.nukkit.entity.effect.EffectType.WITHER).setDuration(ticks(sec)).setAmplifier(0));
      } catch (Throwable ignored) { }
      level.addParticleEffect(p.add(0, 1, 0), "minecraft:critical_hit_emitter");
   }

   private void pin(Player p, double sec) {
      if (sec <= 0 || !p.isAlive()) return;
      try {
         p.addEffect(cn.nukkit.entity.effect.Effect.get(cn.nukkit.entity.effect.EffectType.SLOWNESS).setDuration(ticks(sec)).setAmplifier(3));
      } catch (Throwable ignored) { }
   }

   /** шаг вперёд (неистовство) */
   private void step(double dist) {
      if (dist <= 0 || !grounded()) return;
      double[] f = fwd();
      Player t = target();
      if (t != null && t.distance(this) < 2.2) return;   // не наезжаем на цель
      motionX = f[0] * dist * 0.5;
      motionZ = f[1] * dist * 0.5;
   }

   /** след разреза: дуга частиц перед боссом. dir 1/-1 - направление взмаха, tilt 1 - диагональный */
   private void slashFx(double r, int dir, int tilt) {
      double[] f = fwd();
      double base = Math.atan2(f[1], f[0]);
      for (int i = 0; i <= 12; i++) {
         double a = base + dir * (-1.0 + i / 6.0);
         double hgt = 1.4 + (tilt == 0 ? 0.25 * Math.sin(i / 12.0 * Math.PI) : dir * (0.9 - i * 0.15));
         Vector3 v = add(Math.cos(a) * r * 0.8, hgt, Math.sin(a) * r * 0.8);
         level.addParticleEffect(v, "minecraft:basic_crit_particle");
         if (i % 3 == 0) level.addParticleEffect(v, "minecraft:basic_flame_particle");
      }
   }

   private void rakeFx(double len) {
      double[] f = fwd();
      for (double d = 1; d <= len; d += 0.7) {
         Vector3 v = add(f[0] * d, 0.2, f[1] * d);
         level.addParticleEffect(v, "minecraft:basic_flame_particle");
         level.addParticleEffect(v.add(0, 0.4, 0), "minecraft:lava_particle");
      }
   }

   private void sparks(double fwdDist, double up, int n, String particle) {
      double[] f = fwd();
      for (int i = 0; i < n; i++) {
         level.addParticleEffect(add(f[0] * fwdDist + RND.nextDouble() * 0.8 - 0.4, up + RND.nextDouble() * 0.5, f[1] * fwdDist + RND.nextDouble() * 0.8 - 0.4), particle);
      }
   }

   private void clawSfx() {
      Settings s = S;
      if (!s.customSounds) { level.addSound(this, Sound.MOB_IRONGOLEM_THROW, 1f, 1f); return; }
      float v = (float) s.soundVolume;
      layer("item.trident.throw", v, 0.75f);
      layer("mob.ravager.bite", v * 0.7f, 0.9f);
      layer("item.trident.hit", v * 0.6f, 0.6f);
   }

   /** заточка прерывается, если подошли или ударили */
   private void cancelSharpen() {
      if (cur != Kind.SHARPEN) return;
      stopAnim("sharpen");
      cur = null;
      tl.clear();
      gcd = Math.max(gcd, 6);
   }

   private boolean grounded() { return onGround; }

   /** своя физика: гравитация, прыжки, инерция (сущность наследует EntityLiving и сама не падает) */
   private void physics(int diff) {
      for (int i = 0; i < Math.min(diff, 4); i++) {
         motionY -= GRAVITY;
         if (motionY < -2.5) motionY = -2.5;
         move(motionX, motionY, motionZ);
         if (onGround) {
            if (motionY < 0) motionY = 0;
            double friction = recoilT > 0 ? 0.65 : 0.5;
            motionX *= friction;
            motionZ *= friction;
            if (Math.abs(motionX) < 0.003) motionX = 0;
            if (Math.abs(motionZ) < 0.003) motionZ = 0;
         }
      }
   }

   /** рывок в точку за n тиков: ровно столько, чтобы приземлиться к моменту удара */
   private void jump(double toX, double toZ, int n, double maxHoriz) {
      n = Math.max(4, n);
      double dx = toX - x, dz = toZ - z, len = Math.sqrt(dx * dx + dz * dz);
      double hv = len < 0.01 ? 0 : Math.min(maxHoriz, len / n);
      double vy = GRAVITY / 2 * (n + 1);
      setMotion(new Vector3(len < 0.01 ? 0 : dx / len * hv, vy, len < 0.01 ? 0 : dz / len * hv));
   }

   /** если босс ещё в воздухе к моменту удара, быстро прижимаем к земле */
   private void forceLand() {
      if (!grounded()) { motionX *= 0.3; motionZ *= 0.3; motionY = Math.min(motionY, -0.9); }
   }

   // ---------- умения ----------

   private void ev(int at, Runnable r) { tl.add(new Evt(at, r)); }

   private void cast(Kind k, Player t) {
      Settings s = S;
      Skill sk = s.sk[k.ordinal()];
      if (raging) stopAnim("rage_loop");
      cur = k;
      st = 0;
      stLen = ticks(k.len);
      tl.clear();
      trackWhileCast = false;
      double cdMult = raging ? s.rageCd : 1;
      cd[k.ordinal()] = ticks(sk.cd * cdMult);
      gcd = ticks(s.gcd * cdMult);
      if (t != null) { lastTx = t.x; lastTz = t.z; hasLast = true; face(yawTo(t.x - x, t.z - z)); }
      String an = k.anim;
      if (k == Kind.ATTACK && s.attackAlt) {   // чередуем прямой и обратный удар
         if (atkAlt) an = "attack_b";
         atkAlt = !atkAlt;
      }
      boolean leftSwipe = false;
      if (k == Kind.SWIPE) {   // лапы чередуются
         leftSwipe = swipeAlt;
         if (swipeAlt) an = "claw_swipe_l";
         swipeAlt = !swipeAlt;
      }
      play(an);

      switch (k) {
         case ATTACK -> {
            for (double h : sk.hits) ev(ticks(h), () -> aoe(sk.radius, sk.dmg, sk.kb));
         }
         case SLAM -> {
            for (double h : sk.hits) ev(ticks(h), () -> { aoe(sk.radius, sk.dmg, sk.kb); ring(Math.min(sk.radius, 6), Sound.RANDOM_EXPLODE); });
         }
         case ROAR -> {
            for (double h : sk.hits) ev(ticks(h), () -> {
               for (Player p : aoe(sk.radius, sk.dmg, sk.kb)) p.setOnFire((int) Math.max(0, s.roarFire));
               ring(Math.min(sk.radius, 8), Sound.MOB_RAVAGER_ROAR);
            });
         }
         case SPIN -> {
            for (double h : sk.hits) ev(ticks(h), () -> { aoe(sk.radius, sk.dmg, sk.kb); ring(sk.radius, Sound.MOB_IRONGOLEM_THROW); });
         }
         case FLIP -> {
            trackWhileCast = false;
            int launch = ticks(s.flipLaunch), land = Math.max(launch + 6, ticks(sk.hits.length > 0 ? sk.hits[0] : 1.1));
            ev(launch, () -> {
               if (!grounded()) return;
               Player tt = target();
               double tx = tt != null ? tt.x : lastTx, tz = tt != null ? tt.z : lastTz;
               jump(tx, tz, land - launch, s.flipDrift);
            });
            ev(land - 3, this::forceLand);
            ev(land, () -> {
               motionX = 0;
               motionZ = 0;
               aoe(sk.radius, sk.dmg, sk.kb);
               ring(sk.radius, Sound.RANDOM_EXPLODE);
            });
         }
         case LEAP -> {
            int launch = ticks(s.leapLaunch), hit = Math.max(launch + 6, ticks(sk.hits.length > 0 ? sk.hits[0] : 0.95));
            ev(launch, () -> {
               if (!grounded()) return;
               Player tt = target();
               double tx = tt != null ? tt.x : lastTx, tz = tt != null ? tt.z : lastTz;
               double dx = tx - x, dz = tz - z, len = Math.sqrt(dx * dx + dz * dz);
               face(yawTo(dx, dz));
               // не прыгаем дальше max-range и останавливаемся чуть не доходя до цели
               double want = Math.max(0, Math.min(len, sk.max) - 1.0);
               double k2 = len < 0.01 ? 0 : want / len;
               jump(x + dx * k2, z + dz * k2, hit - launch, 1.6);
            });
            ev(hit - 3, this::forceLand);
            ev(hit, () -> {
               motionX = 0;
               motionZ = 0;
               aoe(sk.radius, sk.dmg, sk.kb);
               ring(sk.radius, Sound.RANDOM_EXPLODE);
            });
         }
         case COMBO -> {
            trackWhileCast = true;
            double[] h = sk.hits;
            for (int i = 0; i < h.length; i++) {
               boolean last = i == h.length - 1 && h.length > 1;
               int at = ticks(h[i]);
               if (last) {
                  // последний удар с прыжком: подпрыгиваем так, чтобы приземлиться в момент удара
                  int launch = Math.max(1, at - 8);
                  ev(launch, () -> {
                     if (!grounded()) return;
                     Player tt = target();
                     jump(tt != null ? tt.x : lastTx, tt != null ? tt.z : lastTz, at - launch, 0.12);
                  });
                  ev(at - 2, this::forceLand);
                  ev(at, () -> {
                     motionX = 0;
                     motionZ = 0;
                     aoe(s.comboLastRadius, sk.dmg * s.comboLastMult, s.comboLastKb);
                     ring(s.comboLastRadius, Sound.RANDOM_EXPLODE);
                  });
               } else {
                  ev(at, () -> { aoe(sk.radius, sk.dmg, sk.kb); ring(sk.radius * 0.6, Sound.MOB_IRONGOLEM_THROW); });
               }
            }
         }
         case SPAWN -> {
            ev(0, () -> sfx(Sound.MOB_WARDEN_EMERGE, 1.6f, 0.7f));
            ev(ticks(1.72), () -> sfx(Sound.MOB_RAVAGER_ROAR, 1.6f, 0.7f));
            ev(ticks(2.12), () -> ring(5, Sound.RANDOM_EXPLODE));   // топот в конце
         }
         case SWIPE -> {
            final boolean lft = leftSwipe;
            ev(ticks(0.25), () -> layer("mob.ravager.roar", (float) (0.5 * s.soundVolume), 1.3f));
            for (double h : sk.hits) ev(ticks(h), () -> { cone(sk.radius, s.coneAngle, sk.dmg, sk.kb, true); slashFx(sk.radius * 0.8, lft ? -1 : 1, 0); clawSfx(); });
         }
         case CROSS -> {
            ev(ticks(0.4), () -> layer("mob.warden.angry", (float) (0.8 * s.soundVolume), 0.9f));
            for (double h : sk.hits) ev(ticks(h), () -> {
               cone(sk.radius, s.coneAngle, sk.dmg, sk.kb, true);
               slashFx(sk.radius * 0.8, 1, 1);
               slashFx(sk.radius * 0.8, -1, 1);
               clawSfx();
               sfx(Sound.RANDOM_EXPLODE, 0.6f, 1f);
            });
         }
         case POUNCE -> {
            double[] h = sk.hits;
            int launch = ticks(s.pounceLaunch), land = Math.max(launch + 6, ticks(h.length > 0 ? h[0] : 1.05));
            ev(0, () -> layer("mob.warden.sonic_charge", (float) (0.8 * s.soundVolume), 1.1f));
            ev(launch, () -> {
               if (!grounded()) return;
               Player tt = target();
               double tx = tt != null ? tt.x : lastTx, tz = tt != null ? tt.z : lastTz;
               double dx = tx - x, dz = tz - z, len = Math.sqrt(dx * dx + dz * dz);
               face(yawTo(dx, dz));
               double want = Math.max(0, Math.min(len, sk.max) - 1.2);
               double k2 = len < 0.01 ? 0 : want / len;
               jump(x + dx * k2, z + dz * k2, land - launch, 1.7);
               layer("mob.ravager.roar", (float) s.soundVolume, 1.0f);
            });
            ev(land - 3, this::forceLand);
            ev(land, () -> {
               motionX = 0;
               motionZ = 0;
               for (Player p : aoe(sk.radius, sk.dmg, sk.kb)) {
                  bleed(p);
                  pin(p, s.pouncePin);
               }
               ring(sk.radius, Sound.RANDOM_EXPLODE);
               clawSfx();
            });
            for (int i = 1; i < h.length; i++) {
               final int n = i;
               ev(ticks(h[i]), () -> { cone(Math.min(sk.radius, 3.0), 200, sk.dmg * s.pounceRip, 0.05, true); slashFx(2.2, n % 2 == 0 ? -1 : 1, 1); clawSfx(); });
            }
         }
         case FRENZY -> {
            trackWhileCast = true;
            ev(0, () -> sfx(Sound.MOB_RAVAGER_ROAR, 1.2f, 1f));
            double[] h = sk.hits;
            for (int i = 0; i < h.length; i++) {
               final int n = i;
               boolean last = i == h.length - 1 && h.length > 1;
               ev(ticks(h[i]), () -> {
                  if (last) {
                     for (Player p : aoe(s.frenzyLastRadius, sk.dmg * s.frenzyLastMult, s.frenzyLastKb)) bleed(p);
                     ring(s.frenzyLastRadius, Sound.RANDOM_EXPLODE);
                     slashFx(3.5, 1, 1);
                     slashFx(3.5, -1, 1);
                  } else {
                     step(s.frenzyStep);
                     cone(sk.radius, s.coneAngle, sk.dmg, sk.kb, true);
                     slashFx(sk.radius * 0.75, n % 2 == 0 ? 1 : -1, 0);
                  }
                  clawSfx();
               });
            }
         }
         case RAKE -> {
            ev(ticks(0.5), () -> { layer("dig.stone", (float) s.soundVolume, 0.5f); sparks(1.5, 0.3, 12, "minecraft:lava_particle"); });
            for (double hh : sk.hits) ev(ticks(hh), () -> {
               for (Player p : line(sk.radius, s.rakeWidth, sk.dmg, sk.kb)) if (s.rakeFire > 0) p.setOnFire((int) s.rakeFire);
               rakeFx(sk.radius);
               sfx(Sound.MOB_RAVAGER_ROAR, 0.8f, 1f);
               sfx(Sound.RANDOM_EXPLODE, 0.8f, 1f);
            });
         }
         case SHARPEN -> {
            for (double tt = 0.5; tt <= 1.76; tt += 0.25) ev(ticks(tt), () -> {
               sparks(1.6, 2.2, 5, "minecraft:basic_crit_particle");
               layer("random.anvil_use", (float) (0.35 * s.soundVolume), 1.7f);
            });
         }
         case STAGGER -> ev(0, () -> sfx(Sound.MOB_RAVAGER_STUN, 1.2f, 0.8f));
         case TAUNT -> ev(ticks(0.5), () -> sfx(Sound.MOB_RAVAGER_CELEBRATE, 1.4f, 0.8f));
         case RAGE -> {
            ev(0, () -> sfx(Sound.MOB_ENDERDRAGON_GROWL, 1.5f, 0.7f));
            ev(ticks(s.stompSec), () -> {
               if (s.stompDmg > 0) aoe(s.stompRadius, s.stompDmg, s.stompKb);
               ring(Math.min(s.stompRadius, 9), Sound.RANDOM_EXPLODE);
            });
         }
      }
   }

   private void endCast() {
      Kind k = cur;
      cur = null;
      tl.clear();
      if (k == Kind.RAGE) raging = true;
      startLoop();
   }

   private Kind pick(double len, Settings s) {
      if (gcd > 0) return null;
      List<Kind> list = new ArrayList<>();
      int total = 0;
      for (Kind k : Kind.values()) {
         if (!k.pick || k != Kind.ATTACK && exhausted()) continue;
         Skill sk = s.sk[k.ordinal()];
         if (!sk.enabled || sk.chance <= 0 || cd[k.ordinal()] > 0 || len < sk.min || len > sk.max) continue;
         if (k == Kind.FRENZY && s.frenzyRageOnly && !raging) continue;
         list.add(k);
         total += sk.chance;
      }
      if (list.isEmpty()) return null;
      int r = RND.nextInt(total);
      for (Kind k : list) {
         r -= s.sk[k.ordinal()].chance;
         if (r < 0) return k;
      }
      return list.get(list.size() - 1);
   }

   // ---------- основной цикл ----------

   @Override public boolean onUpdate(int tick) {
      if (closed) return false;
      if (dying) return dyingTick();
      if (!isAlive()) { close(); return false; }
      int diff = Math.max(1, tick - lastUpdate);
      boolean up = super.onUpdate(tick);
      if (!isAlive()) return true;
      Settings s = S;
      age += diff;
      hurtCdT -= diff;
      staggerCdT -= diff;
      tauntCdT -= diff;

      for (int i = 0; i < cd.length; i++) if (cd[i] > 0) cd[i] -= diff;
      gcd -= diff;
      turnCd -= diff;
      Player t = target();
      if (t != null) { lastTx = t.x; lastTz = t.z; hasLast = true; }

      // насмешка: игрок, за которым охотился босс, погиб
      if (lastTarget != null && !lastTarget.isAlive()) {
         if (s.tauntOn && !exhausted() && cur == null && !turning && tauntCdT <= 0 && hasLast) {
            tauntCdT = ticks(s.tauntCd);
            face(yawTo(lastTarget.x - x, lastTarget.z - z));
            cast(Kind.TAUNT, null);
         }
         lastTarget = null;
      }
      if (t != null) lastTarget = t;

      // появление: один раз, когда босс впервые увидел игрока
      if (!introDone) {
         if (!s.introOn) introDone = true;
         else if (t != null && cur == null && !turning) { introDone = true; cast(Kind.SPAWN, t); }
      }

      // ярость: один раз, когда HP ниже порога; ждём, пока закончится текущее умение
      if (!raged && s.rageOn && !exhausted() && cur == null && !turning && getHealth() <= getMaxHealth() * s.ragePct / 100.0) {
         raged = true;
         cast(Kind.RAGE, t);
      }

      if (cur == Kind.SHARPEN && t != null && t.distance(this) < 9) cancelSharpen();
      if (cur != null) {
         st += diff;
         if (trackWhileCast && t != null) rotateTo(yawTo(t.x - x, t.z - z), s.rotate);
         Kind running = cur;
         List<Evt> due = new ArrayList<>();
         for (Evt e : tl) if (st >= e.at()) due.add(e);
         tl.removeAll(due);
         for (Evt e : due) if (isAlive() && cur == running) e.run().run();
         if (isAlive() && cur == running && st >= stLen) endCast();
      } else if (turning) {
         if (t != null) {
            // плавный доворот: каждый тик закрываем долю оставшегося угла, к концу анимации смотрим на цель
            double diffYaw = wrap(yawTo(t.x - x, t.z - z) - yaw);
            face(yaw + diffYaw / Math.max(1, turnLeft));
         }
         turnLeft -= diff;
         if (turnLeft <= 0) { turning = false; startLoop(); }
      } else if (raging && (loopT -= diff) <= 0) {
         startLoop();
      }

      physics(diff);
      if (recoilT > 0) recoilT -= diff;
      recoilCdT -= diff;

      sharpenCdT -= diff;
      if (s.sharpenOn && cur == null && !turning && !raging && introDone && sharpenCdT <= 0 && !getViewers().isEmpty()
         && (t == null || t.distance(this) > 12)) {
         sharpenCdT = ticks(Math.max(4, s.sharpenCd));
         cast(Kind.SHARPEN, null);
      }

      if (t != null && cur == null && !turning) {
         double dx = t.x - x, dz = t.z - z, len = Math.sqrt(dx * dx + dz * dz);
         double want = yawTo(dx, dz);
         double ad = wrap(want - yaw);

         Kind k = pick(len, s);
         if (k != null) {
            cast(k, t);
         } else if (s.turnOn && !exhausted() && turnCd <= 0 && Math.abs(ad) >= s.turnAngle && len > 1.5) {
            turnCd = ticks(s.turnCd) + 14;
            if (RND.nextInt(100) < s.turnChance) {
               // цель слева или справа: положительная разница = поворот вправо
               if (raging) stopAnim("rage_loop");
               play(ad > 0 ? "turn_r" : "turn_l");
               turning = true;
               turnLeft = 14; // 0.7 с
            } else {
               rotateTo(want, s.rotate);
            }
         } else {
            rotateTo(want, s.rotate);
            if (recoilT <= 0 && len > 2.5 && Math.abs(ad) < 100) {
               double sp = s.move * (raging ? s.rageSpeed : 1) * (exhausted() ? 0.5 : 1) * diff;
               move(dx / len * sp, 0, dz / len * sp);
            }
         }
      }
      // голова следит за целью (клиентская анимация look читает разницу headYaw - yaw)
      if (s.lookOn && cur == null && !turning && t != null) {
         double dx = t.x - x, dz = t.z - z;
         double want = Math.max(-70, Math.min(70, wrap(yawTo(dx, dz) - yaw)));
         double have = wrap(headYaw - yaw);
         have += Math.max(-9, Math.min(9, want - have));
         headYaw = yaw + have;
         double dy = (t.y + t.getEyeHeight()) - (y + 2.7), dh = Math.max(0.5, Math.sqrt(dx * dx + dz * dz));
         pitch = Math.max(-30, Math.min(30, -Math.toDegrees(Math.atan2(dy, dh))));
      } else if (headYaw != yaw || pitch != 0) {
         headYaw = yaw;
         pitch = 0;
      }
      keepInZone();
      updateMovement();
      return true;
   }
}
