package dev.ossphone.air;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Pictures;
import dev.ossphone.maps.Places;
import dev.ossphone.os.Device;
import dev.ossphone.os.apps.NotesApp;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/** Puts what arrived with Air into the app it belongs to. Nothing the sender wrote is used as a file name or trusted. */
public final class AirInbox {
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ENGLISH);
   private static final int WORLD_EDGE = 30_000_000;

   private AirInbox() {
   }

   public static boolean keep(CommsStore store, UUID me, AirItem.Kind kind, byte[] data, String from) {
      try {
         return switch (kind) {
            case PHOTO -> savePhoto(data, "air_") != null;
            case NOTE -> note(data);
            case PLACE -> place(data, from);
            case CONTACT -> contact(store, me, data);
         };
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: what arrived with Air could not be kept", e);
         return false;
      }
   }

   /** Puts a picture with the phone's photos; null if it is none. */
   public static Path savePhoto(byte[] data, String prefix) throws java.io.IOException {
      Pictures.Picture p = Pictures.read(data);
      if (p == null) {
         return null;
      }

      Path dir = Device.get().photoDir();
      Files.createDirectories(dir);
      String name = prefix + LocalDateTime.now().format(TIME);
      String end = p.type().equals("png") ? ".png" : ".jpg";
      Path file = dir.resolve(name + end);
      for (int i = 2; Files.exists(file); i++) {
         file = dir.resolve(name + "_" + i + end);
      }

      return Files.write(file, data);
   }

   private static boolean note(byte[] data) {
      String text = new String(data, StandardCharsets.UTF_8).replace("\r", "").replaceAll("[\\p{Cntrl}&&[^\n\t]]", "");
      if (text.isBlank()) {
         return false;
      }

      NotesApp.add(text);
      return true;
   }

   private static String clean(String s, int max) {
      String t = s.replaceAll("\\p{Cntrl}", " ").strip();
      return t.length() > max ? t.substring(0, max) : t;
   }

   private static boolean place(byte[] data, String from) {
      JsonObject o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
      String name = clean(o.get("name").getAsString(), 40);
      int x = o.get("x").getAsInt();
      int y = o.get("y").getAsInt();
      int z = o.get("z").getAsInt();
      if (Math.abs((long)x) > WORLD_EDGE || Math.abs((long)z) > WORLD_EDGE || Math.abs((long)y) > 10_000) {
         return false;
      }

      return Places.add(new Places.Place(name.isEmpty() ? "Place" : name, x, y, z, clean(o.get("dimension").getAsString(), 40), from));
   }

   private static boolean contact(CommsStore store, UUID me, byte[] data) {
      JsonObject o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
      UUID id = UUID.fromString(o.get("uuid").getAsString());
      String name = clean(o.get("name").getAsString(), 32);
      if (name.isEmpty()) {
         return false;
      }

      // Only who, never a key: the phone still checks them itself the first time they connect.
      if (!id.equals(me) && store.contact(id) == null) {
         store.ensure(id, name);
      }

      return true;
   }
}
