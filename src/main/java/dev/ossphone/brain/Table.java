package dev.ossphone.brain;

import dev.ossphone.os.Device;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.Random;

/**
 * One of the brain games on the screen: draws its rules' state, and turns fingers and keys into moves. The rules are in
 * a class of their own and know nothing of this one. The app around it has the title, the score and the end.
 */
abstract class Table {
   static final float LEFT = 21.0F;
   static final float TOP = 216.0F;
   static final float WIDE = PhoneOS.W - LEFT * 2.0F;
   static final float END = 1050.0F;

   final Fx fx = new Fx();
   final Random random = new Random();
   Hits hits;
   Color accent;
   private long shakenAt;
   private float shaking;

   /** A new game. {@code level}: one of the app's levels for it, or how far the player has come. */
   abstract void start(int level);

   /** Goes on with what {@link #keep} gave; false if that is nothing it knows. */
   boolean load(String kept) {
      return false;
   }

   /** The game as text, or null if there is nothing to go on with. */
   String keep() {
      return null;
   }

   int level() {
      return 0;
   }

   /** @param dt seconds since the last picture; long after the phone was away */
   abstract void render(Graphics2D g, PhoneOS os, float mx, float my, double dt);

   void press(float x, float y) {
   }

   void drag(float x, float y) {
   }

   void release(float x, float y) {
   }

   /** One of {@link dev.ossphone.os.Keys}: pressed. */
   boolean key(int key) {
      return false;
   }

   void held(int key, boolean down) {
   }

   /** The keys that move the player are for this game while it is played. */
   boolean walks() {
      return false;
   }

   boolean writes() {
      return false;
   }

   boolean typed(String text) {
      return false;
   }

   /** The right button. */
   boolean other(float x, float y) {
      return false;
   }

   abstract long score();

   /** How the score is written. */
   String shown(long score) {
      return Long.toString(score);
   }

   abstract boolean over();

   /** It ended well: there is something to celebrate. */
   abstract boolean won();

   /** It may be a best one. */
   boolean record() {
      return true;
   }

   /** The word beside the score. */
   String counts() {
      return "Score";
   }

   /** A second number for the top, or null: its name and what it is. */
   String[] also() {
      return null;
   }

   /** Something moves, so there is a new picture to draw. */
   boolean moving() {
      return this.fx.busy() || this.shakes();
   }

   /** Changes when something looks different that does not move: what is chosen or held down. */
   int fingers() {
      return 0;
   }

   /** Nobody looks: time stands still. */
   void rest() {
   }

   // ------------------------------------------------------------ for all of them

   static void sound(String name, double loud, double pitch) {
      Device.get().sound(name, (float)Math.min(1.0, loud), (float)Math.max(0.5, Math.min(2.0, pitch)));
   }

   static String time(double seconds) {
      int s = (int)seconds;
      return s < 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
   }

   /** Something heavy hit: the board trembles, less and less. */
   void shake(double hard) {
      this.shakenAt = System.nanoTime();
      this.shaking = (float)hard;
   }

   private boolean shakes() {
      return this.shakenAt != 0L && Fx.since(this.shakenAt) < 0.5;
   }

   void tremble(Graphics2D g) {
      if (this.shakes()) {
         double t = Fx.since(this.shakenAt);
         double k = this.shaking * Math.exp(-9.0 * t);
         g.translate(Math.sin(t * 71.0) * k, Math.cos(t * 59.0) * k);
      }
   }

   static double ago(long at) {
      return at == 0L ? 1.0E9 : Fx.since(at);
   }

   /** A round tile with a symbol and a word, which goes down under the finger. */
   void button(Graphics2D g, PhoneOS os, float x, float y, float w, float h, Icons.Glyph glyph, String label, boolean on, Runnable run) {
      long[] down = this.pressed.computeIfAbsent(label, k -> new long[1]);
      double t = ago(down[0]) / 0.28;
      float s = t < 1.0 ? 1.0F - 0.1F * (float)(Math.exp(-3.0 * t) * Math.cos(t * 7.0) * (1.0 - t)) : 1.0F;
      Object[] still = Motion.scale(g, x + w * 0.5F, y + h * 0.5F, s, s, 1.0F);
      g.setColor(on ? this.accent : Ui.CARD);
      g.fill(Ui.round(x, y, w, h, 18.0F));
      Color ink = on ? Color.WHITE : Ui.LABEL;
      String says = Lang.t(label);
      Font f = Ui.smaller(g, os.fonts.regular(15.0F), says, w - 10.0F);
      glyph.draw(g, x + w * 0.5F, y + h * 0.5F - (says.isEmpty() ? 0.0F : 10.0F), 28.0F, on ? Color.WHITE : this.accent);
      Ui.center(g, f, ink, says, x + w * 0.5F, y + h - 12.0F);
      Motion.back(g, still);
      this.hits.add(x, y, w, h, () -> {
         down[0] = System.nanoTime();
         this.lastPress = down[0];
         run.run();
      });
   }

   private final java.util.Map<String, long[]> pressed = new java.util.HashMap<>();
   private long lastPress;

   boolean buttonMoves() {
      return ago(this.lastPress) < 0.35;
   }
}
