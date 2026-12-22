package dev.ossphone.air;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.maps.Places;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;

/** Something to send with Air: a photo, a note, a place on the map or a contact. (Not items of the game.) */
public final class AirItem {
   /** The most one item may weigh; a phone refuses anything larger. */
   public static final int MAX_BYTES = 40 << 20;
   /** Photos above this go as JPEG. */
   private static final long BIG_PHOTO = 8L << 20;
   private static final int MAX_TEXT = 100_000;
   private static final Gson GSON = new Gson();

   public enum Kind {
      PHOTO("a photo"), NOTE("a note"), PLACE("a place"), CONTACT("a contact");

      /** "Alex would like to share ...". */
      public final String words;

      Kind(String words) {
         this.words = words;
      }

      String id() {
         return this.name().toLowerCase(Locale.ROOT);
      }

      static Kind of(String id) {
         for (Kind k : values()) {
            if (k.id().equals(id)) {
               return k;
            }
         }

         return null;
      }
   }

   public final Kind kind;
   public final String title;
   /** The photo, or null for the other kinds. */
   public final Path file;
   private final byte[] data;

   private AirItem(Kind kind, String title, byte[] data, Path file) {
      this.kind = kind;
      this.title = title;
      this.data = data;
      this.file = file;
   }

   public static AirItem photo(Path file) {
      return new AirItem(Kind.PHOTO, "Photo", null, file);
   }

   public static AirItem note(String text) {
      String t = text.strip();
      String cut = t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
      return new AirItem(Kind.NOTE, cut.lines().findFirst().orElse("Note"), cut.getBytes(StandardCharsets.UTF_8), null);
   }

   public static AirItem place(Places.Place p) {
      JsonObject o = new JsonObject();
      o.addProperty("name", p.name);
      o.addProperty("x", p.x);
      o.addProperty("y", p.y);
      o.addProperty("z", p.z);
      o.addProperty("dimension", p.dimension);
      return new AirItem(Kind.PLACE, p.name, GSON.toJson(o).getBytes(StandardCharsets.UTF_8), null);
   }

   public static AirItem contact(CommsStore.Contact c) {
      JsonObject o = new JsonObject();
      o.addProperty("uuid", c.uuid);
      o.addProperty("name", c.name);
      return new AirItem(Kind.CONTACT, c.name, GSON.toJson(o).getBytes(StandardCharsets.UTF_8), null);
   }

   /** What goes over the wire. Reads the photo, so not on the game's or the phone's thread. */
   byte[] bytes() throws IOException {
      if (this.file == null) {
         return this.data;
      }

      if (Files.size(this.file) <= BIG_PHOTO) {
         return Files.readAllBytes(this.file);
      }

      BufferedImage img = ImageIO.read(this.file.toFile());
      if (img == null) {
         throw new IOException("not a picture");
      }

      BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = rgb.createGraphics();
      g.drawImage(img, 0, 0, null);
      g.dispose();
      ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
      ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
      try (var to = ImageIO.createImageOutputStream(out)) {
         w.setOutput(to);
         ImageWriteParam p = w.getDefaultWriteParam();
         p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
         p.setCompressionQuality(0.92F);
         w.write(null, new IIOImage(rgb, null, null), p);
      } finally {
         w.dispose();
      }

      return out.toByteArray();
   }
}
