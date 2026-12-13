package ru.events;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Проверка "это Bedrock-игрок через Floodgate"; классы Floodgate трогаются только когда плагин реально включён. */
final class FormsGate {
   private FormsGate() {
   }

   static boolean usable(Player p) {
      if (!Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
         return false;
      }
      try {
         return Api.is(p);
      } catch (Throwable t) {
         return false;
      }
   }

   private static final class Api {
      static boolean is(Player p) {
         return org.geysermc.floodgate.api.FloodgateApi.getInstance().isFloodgatePlayer(p.getUniqueId());
      }
   }
}
