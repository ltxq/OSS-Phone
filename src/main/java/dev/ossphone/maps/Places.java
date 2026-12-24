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
      /** How the weather is made there, seen when the player was near; null before. */
      public Device.Climate climate;
      /** See {@link PinLook}. */
      public int color;
      public String sign;
      /** The player is being led there. */
      boolean guide;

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
      if (p.climate == null && p.dimension.equals(Device.get().world().dimension())) {
         p.climate = Device.get().climate(p.x, p.y, p.z);
      }

      list = List.copyOf(next);
      save();
      return true;
   }

   /** The way back is in what it returns. */
   public static synchronized Runnable remove(Place p) {
      int at = all().indexOf(p);
      String in = world;
      list = all().stream().filter(o -> o != p).toList();
      save();
      return () -> {
         synchronized (Places.class) {
            List<Place> next = new ArrayList<>(all());
            if (java.util.Objects.equals(in, world) && at >= 0 && !next.contains(p)) {
               next.add(Math.min(at, next.size()), p);
               list = List.copyOf(next);
               save();
            }
         }
      };
   }

   public static synchronized void look(Place p, int color, String sign) {
      p.color = color;
      p.sign = sign;
      save();
   }

   /** The pin the player is led to, or null. */
   public static Place guide() {
      for (Place p : all()) {
         if (p.guide) {
            return p;
         }
      }

      return null;
   }

   /** Leads the player there; null stops it. */
   public static synchronized void guide(Place to) {
      for (Place p : all()) {
         p.guide = p == to;
      }

      save();
   }

   /** The game, now and then: tells when the player is there. */
   public static void tick(dev.ossphone.os.Reminders.Teller to) {
      Place p = guide();
      Device.World w = p == null ? null : Device.get().world();
      if (w != null && p.dimension.equals(w.dimension()) && Math.hypot(p.x - w.x(), p.z - w.z()) < 6.0) {
         guide(null);
         to.tell("maps", p.name, "You have arrived.", true);
      }
   }

   private static final String ARROWS = "\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196";

   /** How to get there from here: "↗ 230 blocks", or which dimension to go to. */
   public static String way(Place p, Device.World w) {
      if (!p.dimension.equals(w.dimension())) {
         return "In the " + p.dimension;
      }

      // Yaw 0 looks south (+Z), 90 west (-X).
      double to = Math.toDegrees(Math.atan2(-(p.x - w.x()), p.z - w.z()));
      int turn = (int)Math.floorMod(Math.round((to - w.yaw()) / 45.0), 8L);
      return ARROWS.charAt(turn) + "  " + String.format(java.util.Locale.ENGLISH, "%,d blocks", Math.round(Math.hypot(p.x - w.x(), p.z - w.z())));
   }

   /** The weather at a pin now, or null if nobody was near enough yet. */
   public static Device.World weather(Place p) {
      Device d = Device.get();
      Device.World here = d.world();
      boolean same = p.dimension.equals(here.dimension());
      Device.Climate seen = same ? d.climate(p.x, p.y, p.z) : null;
      if (seen != null && !seen.equals(p.climate)) {
         p.climate = seen;
         synchronized (Places.class) {
            if (list.contains(p)) {
               save();
            }
         }
      }

      return p.climate == null ? null : p.climate.at(here, same ? d.storm() : 0, p.dimension, p.x, p.y, p.z);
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
