package dev.ossphone.comms;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;

/** Reading and writing pictures that come from, or go to, other people. */
public final class Pictures {
   private static final long MAX_PIXELS = 64_000_000L;

   /** {@code type}: "png" or "jpeg". */
   public record Picture(BufferedImage image, String type) {
   }

   private Pictures() {
   }

   /** Null if it is no PNG or JPEG, or enormous. */
   public static Picture read(byte[] data) {
      try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
         Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
         if (!readers.hasNext()) {
            return null;
         }

         ImageReader r = readers.next();
         try {
            String type = r.getFormatName().toLowerCase(Locale.ROOT);
            r.setInput(in);
            // The size first: a small file can unpack to an enormous picture.
            if (!type.equals("png") && !type.equals("jpeg") || (long)r.getWidth(0) * r.getHeight(0) > MAX_PIXELS) {
               return null;
            }

            BufferedImage image = r.read(0);
            return image == null ? null : new Picture(image, type);
         } finally {
            r.dispose();
         }
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   /** A picture that came along with a message; null if it is none, or larger than it may be. */
   public static BufferedImage small(byte[] data, int side) {
      try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
         Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
         if (!readers.hasNext()) {
            return null;
         }

         ImageReader r = readers.next();
         try {
            r.setInput(in);
            return !r.getFormatName().equalsIgnoreCase("jpeg") || r.getWidth(0) > side || r.getHeight(0) > side ? null : r.read(0);
         } finally {
            r.dispose();
         }
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   /** Our own small pictures, with what is see-through in them; null if it is none. */
   static BufferedImage whole(byte[] png) {
      Picture p = read(png);
      return p == null ? null : p.image();
   }

   /** At most so wide and high; never made bigger. */
   public static BufferedImage fit(BufferedImage from, int side) {
      double k = Math.min(1.0, side / (double)Math.max(from.getWidth(), from.getHeight()));
      int w = Math.max(1, (int)Math.round(from.getWidth() * k));
      int h = Math.max(1, (int)Math.round(from.getHeight() * k));
      BufferedImage at = from;
      // By halves, so that nothing is skipped.
      while (at.getWidth() / 2 >= w && at.getHeight() / 2 >= h) {
         at = scaled(at, at.getWidth() / 2, at.getHeight() / 2);
      }

      return scaled(at, w, h);
   }

   private static BufferedImage scaled(BufferedImage from, int w, int h) {
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(from, 0, 0, w, h, Color.WHITE, null);
      g.dispose();
      return out;
   }

   public static byte[] jpeg(BufferedImage image, float quality) throws IOException {
      BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB ? image : scaled(image, image.getWidth(), image.getHeight());
      ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
      ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
      try (var to = ImageIO.createImageOutputStream(out)) {
         w.setOutput(to);
         ImageWriteParam p = w.getDefaultWriteParam();
         p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
         p.setCompressionQuality(quality);
         w.write(null, new IIOImage(rgb, null, null), p);
      } finally {
         w.dispose();
      }

      return out.toByteArray();
   }
}
