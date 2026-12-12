package ru.events;

import cn.nukkit.Player;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Мини-табло в правом верхнем углу: название (tip с меткой TAG) и координаты (actionbar без цветовых кодов),
 * ресурспак RuppimHud рисует их двумя отдельными полупрозрачными плашками; прочие tip-сообщения - как обычно.
 * Чтобы убрать табло, достаточно перестать его слать.
 */
public final class Hud {
   /** Должна совпадать с меткой в resourcepack/RuppimHud/ui/hud_screen.json */
   public static final String TAG = "§0§1§2§r";
   /** служебный разделитель в строке координат: после него идут секунды до открытия (дописываются на плашку) */
   public static final String SECS = "\u0001";
   /** максимальная длина названия на табло (символов без цветовых кодов); столько плашек в паке */
   static final int MAXN = 48;

   /** метка + половина ширины плашки в двух hex-цифрах: по ней пак включает плашку нужной ширины */
   static String tag(int units) {
      String hex = "0123456789abcdef";
      int k = Math.max(5, Math.min(102, units / 2));
      return TAG + "§" + hex.charAt(k / 16) + "§" + hex.charAt(k % 16);
   }

   /** ширина символа в единицах интерфейса при шрифте 0.9: кириллица шире латиницы, цифр и скобок */
   private static final double CYR = 4.10;
   private static final double ASC = 2.93;

   /** ширина плашки под видимый текст (без цветовых кодов), чётное число единиц */
   static int plateUnits(String visible) {
      double sum = 0;
      for (int i = 0; i < visible.length(); i++) {
         sum += visible.charAt(i) < 0x80 ? ASC : CYR;
      }
      int w = (int) Math.ceil(sum) + 4;
      return Math.max(10, Math.min(204, (w + 1) / 2 * 2));
   }

   /** обрезает видимый текст до max символов, цветовые коды не считаются */
   static String cut(String s, int max) {
      StringBuilder sb = new StringBuilder();
      int vis = 0;
      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         if (c == '§' && i + 1 < s.length()) {
            sb.append(c).append(s.charAt(++i));
         } else if (vis < max) {
            sb.append(c);
            vis++;
         }
      }
      return sb.toString();
   }

   private final Set<UUID> shown = new HashSet<>();

   /**
    * Таймера на табло нет: {time} подставляется пустым, а остаток вида "§8| §e" в конце строки
    * (из старых config.yml / decay.yml) вырезается, чтобы остались только координаты.
    */
   public static String clean(String s) {
      if (s == null) {
         return "";
      }
      return s.replaceAll("\\s*(?:§.)*\\|(?:\\s*§.)*\\s*$", "");
   }

   /** убирает цветовые коды § и & (клиент считает их в ширине плашки): цвет текста задаёт ресурспак */
   private static String stripCodes(String s) {
      return s.replaceAll("[§&][0-9a-fk-orA-FK-OR]", "");
   }


   /** Цвета для выбора в настройках ивента: коды и названия. */
   static final String[] COLOR_CODES = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "a", "b", "c", "d", "e", "f"};
   static final String[] COLOR_NAMES = {
      "§0Чёрный", "§1Тёмно-синий", "§2Тёмно-зелёный", "§3Бирюзовый", "§4Тёмно-красный", "§5Фиолетовый", "§6Золотой", "§7Серый",
      "§8Тёмно-серый", "§9Синий", "§aЗелёный", "§bГолубой", "§cКрасный", "§dРозовый", "§eЖёлтый", "§fБелый"
   };

   /** Из строки вида «5 6 c» оставляет только допустимые коды цвета. */
   static String parseWords(String s) {
      StringBuilder sb = new StringBuilder();
      for (String t : s.replace("&", " ").replace("§", " ").replace(",", " ").trim().split("\\s+")) {
         if (t.length() == 1 && "0123456789abcdefABCDEF".indexOf(t.charAt(0)) >= 0) {
            sb.append(sb.length() > 0 ? " " : "").append(Character.toLowerCase(t.charAt(0)));
         }
      }
      return sb.toString();
   }

   /**
    * Красит название по словам. words - коды по порядку слов (последний повторяется); если пусто,
    * слова вне скобок красятся в main, а слова в скобках - в rarity.
    */
   static String colorize(String plain, String words, String main, String rarity) {
      String[] w = words.isEmpty() ? new String[0] : words.split(" ");
      StringBuilder out = new StringBuilder();
      int i = 0;
      boolean bracket = false;
      for (String tok : plain.split(" ")) {
         if (tok.startsWith("(")) {
            bracket = true;
         }
         String code = w.length > 0 ? w[Math.min(i, w.length - 1)] : (bracket ? rarity : main);
         out.append("§").append(code).append(tok).append(" ");
         if (tok.endsWith(")")) {
            bracket = false;
         }
         i++;
      }
      return out.toString().trim();
   }

   private static final class Seg {
      String style = "";
      String color = "f";
      StringBuilder text = new StringBuilder();
   }

   /**
    * Приводит название к ровно 4 цветовым отрезкам (1 в начале + 3 внутри строки).
    * Клиент считает каждый код внутри строки в ширину плашки, а плашка вычитает ровно 3 таких кода:
    * при другом числе кодов плашка вышла бы шире или уже текста.
    */
   static String normalize(String s) {
      java.util.List<Seg> segs = new java.util.ArrayList<>();
      String color = "f";
      String style = "";
      Seg cur = null;
      for (int i = 0; i < s.length(); i++) {
         char ch = s.charAt(i);
         if (ch == '§' && i + 1 < s.length()) {
            char c = Character.toLowerCase(s.charAt(++i));
            if (c == 'r') {
               color = "f";
               style = "";
            } else if ("klmno".indexOf(c) >= 0) {
               if (!style.contains("§" + c)) {
                  style += "§" + c;
               }
            } else if ("0123456789abcdef".indexOf(c) >= 0) {
               color = String.valueOf(c);
            }
            cur = null;
            continue;
         }
         if (cur == null || !cur.color.equals(color) || !cur.style.equals(style)) {
            cur = new Seg();
            cur.color = color;
            cur.style = style;
            segs.add(cur);
         }
         cur.text.append(ch);
      }
      // соседние отрезки одного цвета склеиваем
      for (int i = segs.size() - 1; i > 0; i--) {
         Seg a = segs.get(i - 1);
         Seg b = segs.get(i);
         if (a.color.equals(b.color)) {
            a.text.append(b.text);
            segs.remove(i);
         }
      }
      if (segs.isEmpty()) {
         return "";
      }
      // лишние отрезки (больше 4) сливаем в четвёртый
      while (segs.size() > 4) {
         Seg a = segs.get(3);
         a.text.append(segs.get(4).text);
         segs.remove(4);
      }
      // недостающие добираем: отщепляем первый символ самого длинного отрезка с тем же цветом
      while (segs.size() < 4) {
         int best = -1;
         for (int i = 0; i < segs.size(); i++) {
            if (segs.get(i).text.length() >= 2 && (best < 0 || segs.get(i).text.length() > segs.get(best).text.length())) {
               best = i;
            }
         }
         if (best < 0) {
            break;
         }
         Seg a = segs.get(best);
         Seg head = new Seg();
         head.color = a.color;
         head.style = a.style;
         head.text.append(a.text.charAt(0));
         a.text.deleteCharAt(0);
         segs.add(best, head);
      }
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < segs.size(); i++) {
         Seg g = segs.get(i);
         if (i == 0) {
            out.append(g.style);
         }
         out.append("§").append(g.color).append(g.text);
      }
      return out.toString();
   }

   /** убирает пробелы и пустые цветовые коды по краям, иначе текст съезжает от центра плашки */
   private static String trim(String s) {
      String text = s.replaceFirst("(?:\\s|§.)+$", "");
      int i = 0;
      StringBuilder style = new StringBuilder();
      while (i < text.length()) {
         if (Character.isWhitespace(text.charAt(i))) {
            i++;
         } else if (text.charAt(i) == '§' && i + 1 < text.length()) {
            style.append(text, i, i + 2);
            i += 2;
         } else {
            break;
         }
      }
      return i == text.length() ? "" : style.toString() + text.substring(i);
   }

   /**
    * показать/обновить табло; text - «название\nкоординаты».
    * Название - tip'ом с меткой TAG, координаты - actionbar'ом: пак RuppimHud рисует их
    * двумя отдельными плашками в правом верхнем углу (название сверху, координаты под ним).
    */
   public void show(Player p, String text) {
      String[] part = text.split("\n", 2);
      String title = cut(trim(part[0].replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1")), MAXN);
      if (!title.isEmpty()) {
         // метка несёт ширину названия: пак показывает плашку нужной ширины (цвета любые и в любом числе)
         p.sendTip(tag(plateUnits(title.replaceAll("§.", ""))) + title);
      }
      if (part.length > 1) {
         String raw = trim(part[1].replace('\n', ' '));
         // в координатах остаётся один цвет в самом начале, остальные коды вырезаются
         String lead = raw.matches("(?s)^§[0-9a-fA-F].*") ? raw.substring(0, 2) : "";
         String coords = raw.isEmpty() ? "" : lead + trim(stripCodes(raw));
         if (!coords.isEmpty()) {
            p.sendActionBar(coords);
         }
      }
      this.shown.add(p.getUniqueId());
   }

   /** перестать показывать табло игроку: пак сам гасит последнее сообщение */
   public void hide(Player p) {
      this.shown.remove(p.getUniqueId());
   }

   /** то же для всех, кроме перечисленных */
   public void hideAllExcept(Collection<Player> keep) {
      Set<UUID> k = new HashSet<>();
      for (Player p : keep) {
         k.add(p.getUniqueId());
      }
      this.shown.retainAll(k);
   }

   public void forget(Player p) {
      this.shown.remove(p.getUniqueId());
   }
}
