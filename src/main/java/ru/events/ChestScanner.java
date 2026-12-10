package ru.events;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChestScanner {
   public static List<EventPoint> scan(Structure s) {
      Map<String, int[]> cells = new LinkedHashMap<>();

      for (int i = 0; i < s.count(); i++) {
         int k = i * 5;
         int id = s.blocks[k + 3];
         int kind = EventPoint.kindOf(id);
         if (kind != 0) {
            cells.put(
               s.blocks[k] + "," + s.blocks[k + 1] + "," + s.blocks[k + 2], new int[]{s.blocks[k], s.blocks[k + 1], s.blocks[k + 2], id, s.blocks[k + 4], kind}
            );
         }
      }

      int[][] dirs = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      Set<String> used = new HashSet<>();
      List<EventPoint> res = new ArrayList<>();

      for (int[] c : cells.values()) {
         String key = c[0] + "," + c[1] + "," + c[2];
         if (!used.contains(key)) {
            used.add(key);
            if (c[5] == 1) {
               for (int[] d : dirs) {
                  String nk = c[0] + d[0] + "," + c[1] + "," + (c[2] + d[1]);
                  int[] n = cells.get(nk);
                  if (n != null && !used.contains(nk) && n[5] == 1 && n[3] == c[3]) {
                     used.add(nk);
                     break;
                  }
               }
            }

            res.add(new EventPoint(c[0], c[1], c[2], c[3], c[4], c[5]));
         }
      }

      return res;
   }
}
