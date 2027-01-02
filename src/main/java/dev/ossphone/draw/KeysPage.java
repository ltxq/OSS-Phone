package dev.ossphone.draw;

import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

/** Which key and which mouse button does what, and how that is changed. */
final class KeysPage {
   private final Panels p;
   private final Shortcuts keys;
   /** The next key is for this. */
   private Shortcuts.Act waits;

   KeysPage(Panels p) {
      this.p = p;
      this.keys = p.e.kept.keys;
   }

   boolean waits() {
      return this.waits != null;
   }

   void stop() {
      this.waits = null;
   }

   float draw(Graphics2D g, float y) {
      y = this.p.pills(g, y, new String[]{"The App's Own", "Like on a Computer"}, this.keys.keys.isEmpty() ? this.keys.computer ? 1 : 0 : -1, i -> {
         this.keys.all(i == 1);
         this.waits = null;
         this.p.e.kept.save();
      });
      y = this.note(g, y, "Touch a line, then press the key. Backspace: no key.");
      y = this.p.caption(g, "Mouse", y);
      y = this.mouse(g, y, "Right Click", Shortcuts.RIGHT, this.keys.right, v -> this.keys.right = v);
      y = this.mouse(g, y, "Press the Wheel and Move", Shortcuts.MIDDLE, this.keys.middle, v -> this.keys.middle = v);
      y = this.mouse(g, y, "Turn the Wheel", Shortcuts.WHEEL, this.keys.wheel, v -> this.keys.wheel = v);
      for (Shortcuts.Part part : Shortcuts.Part.values()) {
         y = this.p.caption(g, part.title, y + 4.0F);
         for (Shortcuts.Act a : Shortcuts.Act.values()) {
            if (a.part == part) {
               y = this.row(g, y, a);
            }
         }
      }

      return y;
   }

   private float note(Graphics2D g, float y, String text) {
      return Ui.lines(g, this.p.os.fonts.regular(15.0F), Ui.SECONDARY, Lang.t(text), 22, y + 14, this.p.w - 44, 20.0F) + 8.0F;
   }

   private float mouse(Graphics2D g, float y, String name, String[] ways, int now, java.util.function.IntConsumer set) {
      return this.p.line(g, y, Marks.SWAP, name, Lang.t(ways[now]), false, () -> {
         set.accept((now + 1) % ways.length);
         this.p.e.kept.save();
      });
   }

   private float row(Graphics2D g, float y, Shortcuts.Act a) {
      boolean on = this.waits == a;
      Panels.box(g, 21, y, this.p.w - 42, 44, on);
      Font f = this.p.os.fonts.regular(18.0F);
      String k = on ? Lang.t("Press a key…") : this.keys.of(a).isEmpty() ? "–" : Lang.t(this.keys.of(a));
      Font kf = this.p.os.fonts.semibold(15.5F);
      float kw = Math.max(38.0F, Ui.width(g, kf, k) + 22.0F);
      g.setColor(on ? Editor.ACCENT : Ui.BUTTON);
      g.fill(Ui.round(this.p.w - 31 - kw, y + 7, kw, 30, 8));
      Ui.center(g, kf, on ? Color.WHITE : Ui.LABEL, k, this.p.w - 31 - kw * 0.5F, y + 27.5F);
      String t = Lang.t(a.title);
      Ui.text(g, Ui.smaller(g, f, t, this.p.w - 92 - kw), Ui.LABEL, t, 36, y + 28.5F);
      this.p.touch.tap(21, y, this.p.w - 42, 44, () -> this.waits = on ? null : a);
      return y + 49.0F;
   }

   /** A key went down or up while one is waited for. */
   void key(int key, boolean down) {
      Shortcuts.Act a = this.waits;
      String said;
      if (key == Keys.BACKSPACE) {
         said = down ? "" : null;
      } else if (Shortcuts.modifier(key)) {
         // By itself only when it is let go again, as others may follow.
         said = !down && a.held() ? Keys.label(key) : null;
      } else {
         said = !down ? null : a.held() ? Keys.label(key) : this.keys.said(key);
      }

      if (said == null) {
         return;
      }

      this.waits = null;
      Shortcuts.Act other = this.keys.set(a, said);
      this.p.e.kept.save();
      if (other != null) {
         this.p.os.undo(Lang.f("{} was for {}: they changed places", said, Lang.t(other.title)), null);
      }
   }
}
