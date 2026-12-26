package dev.ossphone.os.apps;

import dev.ossphone.music.Lyrics;
import dev.ossphone.music.LyricsBook;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;

/** The words of a song, line below line. With times they move along by themselves, until somebody scrolls. */
final class LyricsView {
   static final float TOP = 224.0F;
   private static final float LONG = 838.0F;
   private static final float SHORT = 766.0F;
   private static final float X = 36.0F;
   private static final float WIDE = PhoneOS.W - X * 2.0F;
   private static final float GAP = 20.0F;
   private static final float END = 60.0F;
   /** Where the line that is sung stands, from the top. */
   private static final float PLACE = 0.36F;
   private static final long REST_NANOS = 4_000_000_000L;
   private static final Color DIM = new Color(255, 255, 255, 105);

   private record Row(List<String> text, float y, float h) {
   }

   private float bottom = LONG;
   private Lyrics shown;
   private double shift;
   private List<Row> rows = List.of();
   private float high;
   private float scroll;
   private boolean fresh;
   private boolean moving;
   private boolean touched;
   private long touchedNanos;
   private long nanos;
   /** The letters that the lines were broken for. */
   private int letters;

   private void measure(Graphics2D g, PhoneOS os, Lyrics l) {
      this.shown = l;
      this.letters = os.fonts.revision();
      this.fresh = true;
      this.scroll = 0.0F;
      this.touched = false;
      Font f = font(os, l);
      float line = l.timed() ? 41.0F : 34.0F;
      float y = 8.0F;
      List<Row> out = new ArrayList<>();
      for (Lyrics.Line x : l.lines()) {
         List<String> text = x.text().isEmpty() ? List.of(l.timed() ? "\u2022 \u2022 \u2022" : "") : Ui.lines(g, f, x.text(), WIDE);
         float h = text.size() * line;
         out.add(new Row(text, y, h));
         y += h + (l.timed() ? GAP : 4.0F);
      }

      this.rows = out;
      this.high = y;
   }

   private static Font font(PhoneOS os, Lyrics l) {
      return l.timed() ? os.fonts.thaiBold(29.0F) : os.fonts.thai(23.0F);
   }

   private float most() {
      return Math.max(0.0F, this.high + END - (this.bottom - TOP));
   }

   float bottom() {
      return this.bottom;
   }

   /** @param time of the song, in seconds  @param room something is shown below the words */
   void draw(Graphics2D g, PhoneOS os, LyricsBook.Page page, double time, boolean room) {
      this.bottom = room ? SHORT : LONG;
      Lyrics l = page.lyrics();
      if (l != this.shown || this.letters != os.fonts.revision()) {
         this.measure(g, os, l);
      }

      this.shift = page.shift();
      long now = System.nanoTime();
      float dt = Math.min(0.1F, (now - this.nanos) / 1.0E9F);
      this.nanos = now;
      int at = l.at(time - page.shift());
      if (this.touched && l.timed() && now - this.touchedNanos > REST_NANOS) {
         this.touched = false;
      }

      this.moving = false;
      if (l.timed() && !this.touched) {
         Row r = at < 0 ? null : this.rows.get(at);
         float to = r == null ? 0.0F : Math.max(0.0F, Math.min(this.most(), r.y + r.h * 0.5F - (this.bottom - TOP) * PLACE));
         float by = to - this.scroll;
         this.moving = !this.fresh && Math.abs(by) > 0.6F;
         this.scroll = this.moving ? this.scroll + by * (1.0F - (float)Math.exp(-dt * 9.0F)) : to;
         this.fresh = false;
      }

      this.scroll = Math.max(0.0F, Math.min(this.most(), this.scroll));
      Font f = font(os, l);
      float line = l.timed() ? 41.0F : 34.0F;
      Shape clip = g.getClip();
      g.clipRect(0, (int)TOP, PhoneOS.W, (int)(this.bottom - TOP));
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         float y = TOP + r.y - this.scroll;
         if (y > this.bottom || y + r.h < TOP) {
            continue;
         }

         Color c = !l.timed() || i == at ? Color.WHITE : DIM;
         for (int k = 0; k < r.text.size(); k++) {
            Ui.text(g, f, c, r.text.get(k), X, y + line * (k + 0.76F));
         }
      }

      Ui.text(g, os.fonts.regular(16.0F), DIM, page.own() ? "Your own lyrics" : "Lyrics: LRCLIB, or the song's own file", X, TOP + this.high - this.scroll + 24.0F);
      g.setClip(clip);
   }

   void scroll(float by) {
      this.touched = true;
      this.touchedNanos = System.nanoTime();
      this.scroll += by;
   }

   /** Goes along with the song again. */
   void follow() {
      this.touched = false;
   }

   /** The second of the song at which the line there is sung, or -1. */
   double timeAt(float y) {
      if (this.shown == null || !this.shown.timed() || y < TOP || y > this.bottom) {
         return -1.0;
      }

      float in = y - TOP + this.scroll;
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         if (in >= r.y - GAP * 0.5F && in < r.y + r.h + GAP * 0.5F) {
            return Math.max(0.0, this.shown.lines().get(i).at() + this.shift);
         }
      }

      return -1.0;
   }

   /** It is on its way to the next line, or waits to go along again. */
   boolean moving() {
      return this.moving || this.touched;
   }
}
