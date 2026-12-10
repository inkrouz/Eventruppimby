package ru.events;

import cn.nukkit.network.protocol.ContainerClosePacket;

final class MenuClosePacket extends ContainerClosePacket {
   public void encode() {
      this.reset();
      this.putByte((byte)this.windowId);
      if (this.protocol >= 685) {
         this.putByte((byte)this.type.getId());
         this.putBoolean(this.wasServerInitiated);
      }
   }
}
