package ru.events;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.data.BlockData;

/** Снимок области блоков: палитра строк BlockData + индексы (x быстрее всего, потом z, потом y). Сундуки сохраняются пустыми. */
final class Structure {
   private static final int MAGIC = 0x52505354;

   final int sx;
   final int sy;
   final int sz;
   final String[] palette;
   final short[] data;
   private BlockData[] cache;
   private boolean[] cont;

   Structure(int sx, int sy, int sz, String[] palette, short[] data) {
      this.sx = sx;
      this.sy = sy;
      this.sz = sz;
      this.palette = palette;
      this.data = data;
   }

   int total() {
      return this.sx * this.sy * this.sz;
   }

   BlockData bd(int idx) {
      if (this.cache == null) {
         this.cache = new BlockData[this.palette.length];
      }
      BlockData b = this.cache[idx];
      if (b == null) {
         try {
            b = Bukkit.createBlockData(this.palette[idx]);
         } catch (IllegalArgumentException e) {
            b = Material.AIR.createBlockData();
         }
         this.cache[idx] = b;
      }
      return b;
   }

   /** индекс палитры - контейнер с лутом (сундук, бочка, шалкер) */
   boolean isContainer(int idx) {
      if (this.cont == null) {
         this.cont = new boolean[this.palette.length];
         for (int i = 0; i < this.palette.length; i++) {
            this.cont[i] = containerType(this.bd(i).getMaterial());
         }
      }
      return this.cont[idx];
   }

   static boolean containerType(Material m) {
      return m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL || Tag.SHULKER_BOXES.isTagged(m);
   }

   /** структура из одного блока */
   static Structure single(BlockData b) {
      return new Structure(1, 1, 1, new String[]{b.getAsString()}, new short[]{0});
   }

   static Structure read(File f) throws IOException {
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(f.toPath()))))) {
         if (in.readInt() != MAGIC) {
            throw new IOException("не структура: " + f.getName());
         }
         int sx = in.readInt();
         int sy = in.readInt();
         int sz = in.readInt();
         int pn = in.readInt();
         String[] pal = new String[pn];
         for (int i = 0; i < pn; i++) {
            pal[i] = in.readUTF();
         }
         int total = sx * sy * sz;
         short[] d = new short[total];
         for (int i = 0; i < total; i++) {
            d[i] = in.readShort();
         }
         return new Structure(sx, sy, sz, pal, d);
      }
   }

   void write(File f) throws IOException {
      File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
      try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp.toPath()))))) {
         out.writeInt(MAGIC);
         out.writeInt(this.sx);
         out.writeInt(this.sy);
         out.writeInt(this.sz);
         out.writeInt(this.palette.length);
         for (String s : this.palette) {
            out.writeUTF(s);
         }
         for (short s : this.data) {
            out.writeShort(s);
         }
      }
      Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
   }

   /** Сборщик снимка: блоки добавляются по индексу. */
   static final class Builder {
      final int sx;
      final int sy;
      final int sz;
      final short[] data;
      private final Map<BlockData, Integer> ids = new HashMap<>();
      private final List<String> pal = new ArrayList<>();

      Builder(int sx, int sy, int sz) {
         this.sx = sx;
         this.sy = sy;
         this.sz = sz;
         this.data = new short[sx * sy * sz];
      }

      void set(int i, BlockData b) {
         Integer id = this.ids.get(b);
         if (id == null) {
            if (this.pal.size() >= Short.MAX_VALUE) {
               throw new IllegalStateException("слишком много разных блоков");
            }
            id = this.pal.size();
            this.pal.add(b.getAsString());
            this.ids.put(b, id);
         }
         this.data[i] = (short)(int)id;
      }

      Structure build() {
         return new Structure(this.sx, this.sy, this.sz, this.pal.toArray(new String[0]), this.data);
      }
   }
}
