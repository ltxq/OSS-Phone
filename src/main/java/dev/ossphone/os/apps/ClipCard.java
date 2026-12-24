package dev.ossphone.os.apps;

import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.tiktok.TikTokRenderer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A clip that was sent in a chat: its cover, whose it is, and a triangle to press. */
final class ClipCard {
   static final float W = 168.0F;
   static final float H = 236.0F;
   private static final BufferedImage NONE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
   private static final Pattern BY = Pattern.compile("tiktok\\.com/(@[A-Za-z0-9._]+)/");
   private static final Map<String, BufferedImage> COVERS = new LinkedHashMap<>(32, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
         return this.size() > 24;
      }
   };

   private ClipCard() {
   }

   /** The link, if there is nothing else in the message; or null. */
   static String only(CommsStore.Message m) {
      String link = m.photo != null ? null : TikTokApp.findLink(m.text);
      return link != null && link.equals(m.text.strip()) ? link : null;
   }

   private static synchronized BufferedImage cover(CommsStore.Message m) {
      return m.cover == null ? NONE : COVERS.computeIfAbsent((m.mine ? "a" : "b") + m.id, k -> {
         try {
            BufferedImage image = Pictures.small(Base64.getDecoder().decode(m.cover), 480);
            return image == null ? NONE : image;
         } catch (IllegalArgumentException e) {
            return NONE;
         }
      });
   }

   static void draw(Graphics2D g, PhoneOS os, CommsStore.Message m, String link, float x, float y) {
      Shape frame = Ui.round(x, y, W, H, 20);
      Shape clip = g.getClip();
      g.clip(frame);
      g.setColor(new Color(0x16161A));
      g.fillRect((int)x, (int)y, (int)W + 1, (int)H + 1);
      BufferedImage cover = cover(m);
      if (cover != NONE) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         double k = Math.max(W / cover.getWidth(), H / cover.getHeight());
         int w = (int)Math.ceil(cover.getWidth() * k);
         int h = (int)Math.ceil(cover.getHeight() * k);
         g.drawImage(cover, Math.round(x + (W - w) / 2), Math.round(y + (H - h) / 2), w, h, null);
      } else {
         TikTokRenderer.note(g, x + W / 2, y + H / 2 - 52, 0.9F);
      }

      g.setPaint(new java.awt.GradientPaint(0, y + H - 80, new Color(0, 0, 0, 0), 0, y + H, new Color(0, 0, 0, 190)));
      g.fillRect((int)x, (int)(y + H - 80), (int)W + 1, 81);
      g.setClip(clip);
      float cx = x + W / 2;
      float cy = y + H / 2 + (cover == NONE ? 22 : 0);
      g.setColor(new Color(0, 0, 0, 120));
      g.fill(new Ellipse2D.Float(cx - 27, cy - 27, 54, 54));
      Path2D.Float play = new Path2D.Float();
      play.moveTo(cx - 8, cy - 13);
      play.lineTo(cx - 8, cy + 13);
      play.lineTo(cx + 14, cy);
      play.closePath();
      g.setColor(Color.WHITE);
      g.fill(play);
      Matcher by = BY.matcher(link);
      Font f = os.fonts.semibold(15.0F);
      Ui.text(g, f, Color.WHITE, Ui.fit(g, f, by.find() ? by.group(1) : "TokTok", W - 24), x + 12, y + H - 14);
   }
}
