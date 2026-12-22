package dev.ossphone.maps;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.OssPhone;
import dev.ossphone.os.Device;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Pins on the map, kept for each world in {@code maps/<world>/places.json}. */
public final class Places {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final int MAX = 500;
   private static String world;
   private static List<Place> list = List.of();

   public static final class Place {
      public String name;
      public int x;
      public int y;
      public int z;
      public String dimension;
      /** Who sent it, or null for the player's own. */
      public String from;

      public Place() {
      }

      public Place(String name, int x, int y, int z, String dimension, String from) {
         this.name = name;
         this.x = x;
         this.y = y;
         this.z = z;
         this.dimension = dimension;
         this.from = from;
      }
   }

   private Places() {
   }

   private static Path file(String world) {
      return Device.get().dataDir().resolve("maps").resolve(Atlas.folder(world)).resolve("places.json");
   }

   /** The pins of the world the player is in. The list itself never changes; a new one replaces it. */
   public static synchronized List<Place> all() {
      String now = Device.get().worldName();
      if (!java.util.Objects.equals(now, world)) {
         world = now;
         list = List.of();
         if (now != null) {
            try {
               Path f = file(now);
               if (Files.exists(f)) {
                  List<Place> read = GSON.fromJson(Files.readString(f), new TypeToken<List<Place>>() {}.getType());
                  if (read != null) {
                     list = read.stream().filter(p -> p != null && p.name != null && p.dimension != null).toList();
                  }
               }
            } catch (IOException | RuntimeException e) {
               OssPhone.LOGGER.warn("OSS Phone: could not read the places", e);
            }
         }
      }

      return list;
   }

   /** False outside a world, or when there are too many. */
   public static synchronized boolean add(Place p) {
      List<Place> next = new ArrayList<>(all());
      if (world == null || next.size() >= MAX) {
         return false;
      }

      next.add(p);
      list = List.copyOf(next);
      save();
      return true;
   }

   public static synchronized void remove(Place p) {
      list = all().stream().filter(o -> o != p).toList();
      save();
   }

   public static synchronized void rename(Place p, String name) {
      p.name = name;
      save();
   }

   private static void save() {
      if (world == null) {
         return;
      }

      try {
         Path f = file(world);
         Files.createDirectories(f.getParent());
         Files.writeString(f, GSON.toJson(list));
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: could not save the places", e);
      }
   }
}
