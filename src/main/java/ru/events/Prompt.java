package ru.events;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Ввод текста через чат: следующее сообщение игрока уходит в обработчик, а не в общий чат. */
final class Prompt implements Listener {
   private final EventsPlugin pl;
   private final Map<UUID, Consumer<String>> waiting = new ConcurrentHashMap<>();

   Prompt(EventsPlugin pl) {
      this.pl = pl;
   }

   void ask(Player p, String question, Consumer<String> cb) {
      this.waiting.put(p.getUniqueId(), cb);
      p.closeInventory();
      p.sendMessage(T.c("§e" + question + " §7(напиши в чат или команду §f/event i <текст>§7, «отмена» - выйти)"));
   }

   /** Ответ командой /event i <текст>: работает, даже когда чат у Bedrock-игрока отключён. */
   boolean answer(Player p, String text) {
      Consumer<String> cb = this.waiting.remove(p.getUniqueId());
      if (cb == null) {
         return false;
      }
      String t = text.trim();
      boolean cancel = t.equalsIgnoreCase("отмена") || t.equalsIgnoreCase("cancel");
      cb.accept(cancel ? null : t);
      return true;
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onChat(AsyncChatEvent e) {
      Consumer<String> cb = this.waiting.remove(e.getPlayer().getUniqueId());
      if (cb == null) {
         return;
      }
      e.setCancelled(true);
      String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
      boolean cancel = text.equalsIgnoreCase("отмена") || text.equalsIgnoreCase("cancel");
      Bukkit.getScheduler().runTask(this.pl, () -> cb.accept(cancel ? null : text));
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.waiting.remove(e.getPlayer().getUniqueId());
   }
}
