package dev.ossphone.air;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * The screen of a phone that is held out to others. It is no film: a small picture goes out when something on the screen
 * changed, and a sharp one as soon as the screen rests. Each who looks gets it sealed with a key that only the two phones
 * have, since the notes of {@link Air} go through servers that could read them.
 */
public final class Glimpse {
   /** Bytes of a picture that fit into one note. */
   static final int PART = 6800;
   static final int MOST_PARTS = 4;
   /** For those without a link of their own, whose notes have to be small and few. */
   static final int LEAN = 2200;
   private static final int SHARP_W = 384;
   private static final int SHARP_H = 819;
   private static final int QUICK_W = 216;
   private static final int QUICK_H = 461;
   /** Not more often than this is the screen looked at, and so long it has to rest for a sharp picture. */
   private static final long EVERY_NANOS = 400_000_000L;
   private static final long REST_NANOS = 900_000_000L;

   private Glimpse() {
   }

   /** A finished picture that others get; {@code number} grows. */
   record Shot(long number, byte[] jpeg, byte[] lean) {
      int parts(boolean link) {
         return link ? (this.jpeg.length + PART - 1) / PART : (this.lean.length + LEAN - 1) / LEAN;
      }

      byte[] part(int i, boolean link) {
         byte[] all = link ? this.jpeg : this.lean;
         int n = link ? PART : LEAN;
         return Arrays.copyOfRange(all, i * n, Math.min(all.length, (i + 1) * n));
      }
   }

   /** Somebody else's screen, ready for the graphics card: RGBA in memory, each level half as large as the one before. */
   public record Seen(long number, int w, int h, int[][] levels) {
   }

   // ------------------------------------------------------------ this player's

   /** This player's screen, as long as somebody looks at it. */
   public static final class Mine {
      private volatile boolean on;
      private volatile long tookAt;
      private volatile BufferedImage now;
      private volatile long changedAt;
      private volatile Shot quick;
      private volatile Shot sharp;
      private volatile BufferedImage sharpOf;
      private long number = System.currentTimeMillis() * 1000L;

      private volatile int time;
      private volatile boolean fresh;

      synchronized void on(boolean on) {
         if (on && !this.on) {
            // Nothing from the last time: only what is on the screen from now on.
            this.time++;
            this.now = null;
            this.quick = null;
            this.sharp = null;
            this.sharpOf = null;
            this.tookAt = 0L;
            this.fresh = true;
         }

         this.on = on;
      }

      /** It wants a picture even if nothing changed. */
      public boolean fresh() {
         return this.fresh;
      }

      /** The thread that paints the screen: is a new picture of it wanted? */
      public boolean wants() {
         return this.on && System.nanoTime() - this.tookAt > EVERY_NANOS || this.on && this.fresh;
      }

      /** That thread, after the screen changed. The pixels are only good until this returns. */
      public void picture(int[] argb, int w, int h) {
         this.fresh = false;
         int then = this.time;
         this.tookAt = System.nanoTime();
         BufferedImage from = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         System.arraycopy(argb, 0, ((DataBufferInt)from.getRaster().getDataBuffer()).getData(), 0, w * h);
         this.changedAt = this.tookAt;
         Thread.ofVirtual().start(() -> {
            BufferedImage small = scaled(from, SHARP_W, SHARP_H);
            BufferedImage less = scaled(small, QUICK_W, QUICK_H);
            byte[] all = jpeg(less, PART);
            byte[] lean = jpeg(less, LEAN * 2);
            synchronized (this) {
               if (then == this.time) {
                  this.now = small;
                  this.quick = new Shot(++this.number, all, lean);
               }
            }
         });
      }

      /** What others should have now, or null. Never waits. */
      Shot shot() {
         BufferedImage of = this.now;
         if (of != null && this.sharpOf != of && System.nanoTime() - this.changedAt > REST_NANOS) {
            this.sharpOf = of;
            Thread.ofVirtual().start(() -> {
               byte[] all = jpeg(of, PART * MOST_PARTS);
               byte[] lean = jpeg(of, LEAN * MOST_PARTS);
               synchronized (this) {
                  if (this.now == of) {
                     this.sharp = new Shot(++this.number, all, lean);
                  }
               }
            });
         }

         Shot q = this.quick;
         Shot s = this.sharp;
         return s != null && q != null && s.number > q.number ? s : q;
      }
   }

   private static BufferedImage scaled(BufferedImage from, int w, int h) {
      BufferedImage to = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(from, 0, 0, w, h, null);
      g.dispose();
      return to;
   }

   /** As good as it can be in so many bytes. */
   static byte[] jpeg(BufferedImage img, int most) {
      byte[] out = null;
      for (float q : new float[]{0.85F, 0.72F, 0.58F, 0.44F, 0.32F, 0.2F, 0.1F, 0.02F}) {
         out = jpeg(img, q);
         if (out.length <= most) {
            return out;
         }
      }

      return jpeg(scaled(img, img.getWidth() / 2, img.getHeight() / 2), most);
   }

   private static byte[] jpeg(BufferedImage img, float quality) {
      ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try (ImageOutputStream to = ImageIO.createImageOutputStream(out)) {
         ImageWriteParam p = writer.getDefaultWriteParam();
         p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
         p.setCompressionQuality(quality);
         writer.setOutput(to);
         writer.write(null, new IIOImage(img, null, null), p);
      } catch (IOException e) {
         throw new IllegalStateException(e);
      } finally {
         writer.dispose();
      }

      return out.toByteArray();
   }

   // ------------------------------------------------------------ somebody else's

   /** Puts the parts of a picture together again. */
   static final class Coming {
      private long number;
      private byte[][] parts;

      /** @return the whole picture once its last part is here, else null */
      byte[] take(long number, int part, int of, byte[] data) {
         if (of < 1 || of > MOST_PARTS || part < 0 || part >= of || data.length > PART || number < this.number) {
            return null;
         }

         if (number > this.number || this.parts == null || this.parts.length != of) {
            if (number == this.number) {
               return null;
            }

            this.number = number;
            this.parts = new byte[of][];
         }

         this.parts[part] = data;
         ByteArrayOutputStream all = new ByteArrayOutputStream();
         for (byte[] p : this.parts) {
            if (p == null) {
               return null;
            }

            all.writeBytes(p);
         }

         this.parts = null;
         return all.toByteArray();
      }
   }

   /** Null if it is not a small JPEG. */
   static Seen read(long number, byte[] jpeg) {
      ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
      try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
         reader.setInput(in, true, true);
         int w = reader.getWidth(0);
         int h = reader.getHeight(0);
         if (w < 16 || h < 16 || w > SHARP_W || h > SHARP_H) {
            return null;
         }

         BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = img.createGraphics();
         g.drawImage(reader.read(0), 0, 0, null);
         g.dispose();
         int[][] levels = new int[3][];
         for (int l = 0; l < levels.length; l++) {
            BufferedImage of = l == 0 ? img : scaled(img, Math.max(1, w >> l), Math.max(1, h >> l));
            int[] px = ((DataBufferInt)of.getRaster().getDataBuffer()).getData();
            int[] to = levels[l] = new int[px.length];
            for (int i = 0; i < px.length; i++) {
               int v = px[i];
               to[i] = 0xFF000000 | (v & 0xFF) << 16 | v & 0xFF00 | v >>> 16 & 0xFF;
            }
         }

         return new Seen(number, w, h, levels);
      } catch (IOException | RuntimeException e) {
         return null;
      } finally {
         reader.dispose();
      }
   }

   // ------------------------------------------------------------ sealed

   /** One phone's half of the keys, new each time the game starts. */
   static final class Seal {
      private final KeyPair mine;

      Seal() {
         try {
            this.mine = KeyPairGenerator.getInstance("X25519").generateKeyPair();
         } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
         }
      }

      String half() {
         return Base64.getEncoder().encodeToString(this.mine.getPublic().getEncoded());
      }

      /** The key of the two, or null if theirs is none. */
      SecretKeySpec with(String theirs) {
         try {
            byte[] other = Base64.getDecoder().decode(theirs);
            KeyAgreement a = KeyAgreement.getInstance("X25519");
            a.init(this.mine.getPrivate());
            a.doPhase(KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(other)), true);
            byte[] own = this.mine.getPublic().getEncoded();
            boolean first = Arrays.compareUnsigned(own, other) < 0;
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update("ossphone-screen|".getBytes(StandardCharsets.UTF_8));
            d.update(a.generateSecret());
            d.update(first ? own : other);
            d.update(first ? other : own);
            return new SecretKeySpec(d.digest(), "AES");
         } catch (GeneralSecurityException | IllegalArgumentException e) {
            return null;
         }
      }
   }

   private static final SecureRandom RANDOM = new SecureRandom();

   static String close(SecretKeySpec key, String about, byte[] plain) throws GeneralSecurityException {
      byte[] iv = new byte[12];
      RANDOM.nextBytes(iv);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
      c.updateAAD(about.getBytes(StandardCharsets.UTF_8));
      byte[] sealed = c.doFinal(plain);
      byte[] out = Arrays.copyOf(iv, iv.length + sealed.length);
      System.arraycopy(sealed, 0, out, iv.length, sealed.length);
      return Base64.getEncoder().encodeToString(out);
   }

   static byte[] open(SecretKeySpec key, String about, String sealed) throws GeneralSecurityException {
      byte[] in = Base64.getDecoder().decode(sealed);
      if (in.length < 28) {
         throw new GeneralSecurityException("too short");
      }

      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, in, 0, 12));
      c.updateAAD(about.getBytes(StandardCharsets.UTF_8));
      return c.doFinal(in, 12, in.length - 12);
   }
}
