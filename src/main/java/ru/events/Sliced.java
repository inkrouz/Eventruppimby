package ru.events;

import java.util.logging.Level;
import org.bukkit.scheduler.BukkitRunnable;

/** Тяжёлая работа порциями: за тик тратится не больше заданного числа миллисекунд, сервер не подвисает. */
final class Sliced {
   interface Step {
      /** @return true, когда всё сделано */
      boolean run(long deadlineNanos);
   }

   private Sliced() {
   }

   static void run(EventsPlugin pl, Step step, Runnable done, Runnable fail) {
      new BukkitRunnable() {
         @Override
         public void run() {
            boolean fin;
            try {
               fin = step.run(System.nanoTime() + pl.budgetNs());
            } catch (Throwable t) {
               this.cancel();
               pl.getLogger().log(Level.SEVERE, "Ошибка в порционной задаче", t);
               if (fail != null) {
                  fail.run();
               }
               return;
            }
            if (fin) {
               this.cancel();
               if (done != null) {
                  done.run();
               }
            }
         }
      }.runTaskTimer(pl, 1L, 1L);
   }
}
