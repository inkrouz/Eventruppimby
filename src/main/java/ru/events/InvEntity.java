package ru.events;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.entity.custom.EntityManager;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.registry.Registries;

public final class InvEntity extends Entity implements CustomEntity {
   public static final String IDENTIFIER = "inventoryui:inventoryui";

   private InvEntity(FullChunk var1, CompoundTag var2) {
      super(var1, var2);
   }

   public static EntityDefinition register() {
      EntityDefinition var0 = Registries.ENTITY.getCustomEntityDefinition("inventoryui:inventoryui");
      if (var0 == null) {
         var0 = EntityDefinition.builder().identifier("inventoryui:inventoryui").implementation(InvEntity.class).build();
         EntityManager.get().registerDefinition(var0);
      }

      if (Registries.ENTITY.getCustomEntityDefinition("inventoryui:inventoryui") != var0) {
         throw new IllegalStateException("Включите features.enable-experiment-mode в настройках Lumi");
      } else {
         Registries.ENTITY.buildNetworkIdentifiersCache();
         return var0;
      }
   }

   public EntityDefinition getEntityDefinition() {
      return Registries.ENTITY.getCustomEntityDefinition("inventoryui:inventoryui");
   }

   public int getNetworkId() {
      return this.getEntityDefinition().getRuntimeId();
   }
}
