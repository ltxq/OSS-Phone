package dev.ossphone.os.apps;

import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Tones;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.util.List;
import java.util.UUID;

/** Settings, Sounds: how the phone rings, for whom, how loud, or that it only shakes or keeps quiet. */
final class SoundsPage {
   private static final String[] MODES = {"Ring", "Vibrate", "Silent"};
   private static final String[] LOUD = {"ring", "alert", "tap"};
   private static final String[] LOUD_NAMES = {"Ringtone", "Alerts", "Taps"};
   private static final float TOP = 146.0F;
   private static final float LOUD_Y = 266.0F;
   private static final float LOUD_H = 74.0F;
   private static final float TRACK_X = Ui.INSET + 24.0F;
   private static final float TRACK_W = PhoneOS.W - TRACK_X * 2.0F;
   private static final float LIST_Y = 160.0F;
   private static final int LIST_ROWS = 14;
   private final Hits hits;
   /** "main", "ring", "message", "alert", "tap", "people", "person" or "mic". */
   private String page = "main";
   private UUID person;
   private int first;
   private int held = -1;
   private int changes;

   SoundsPage(Hits hits) {
      this.hits = hits;
   }

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   static String summary() {
      return cfg().soundMode() == OssConfig.RING ? cfg().tone("ring").label() : MODES[cfg().soundMode()];
   }

   private static List<CommsStore.Contact> people() {
      CommsStore store = Comms.get().store();
      return store == null ? List.of() : store.contacts();
   }

   private static String name(UUID id) {
      CommsStore store = Comms.get().store();
      return id == null || store == null ? "" : store.name(id);
   }

   String title() {
      return switch (this.page) {
         case "ring" -> "Ringtone";
         case "message" -> "Messages";
         case "alert" -> "Other Alerts";
         case "tap" -> "Taps";
         case "people" -> "People";
         case "mic" -> "Microphone";
         case "person" -> name(this.person);
         default -> "Sounds";
      };
   }

   String backTo() {
      return switch (this.page) {
         case "main" -> "Settings";
         case "person" -> "People";
         default -> "Sounds";
      };
   }

   /** False if this was the first page: the settings show again then. */
   boolean back() {
      Device.get().hear(null, 0.0F);
      if (this.page.equals("main")) {
         return false;
      }

      this.go(this.page.equals("person") ? "people" : "main");
      return true;
   }

   void open() {
      this.go("main");
   }

   /** Right to one of its pages. */
   void open(String page) {
      this.go(page);
   }

   private void go(String page) {
      this.page = page;
      this.first = 0;
      this.changes++;
   }

   void render(Graphics2D g, PhoneOS os) {
      switch (this.page) {
         case "main" -> this.main(g, os);
         case "people" -> this.peoplePage(g, os);
         case "mic" -> this.micPage(g, os);
         case "person" -> this.tones(g, os, Tones.RINGS, cfg().ownRingtone(this.person), "Same as Everyone", "ring");
         case "ring" -> this.tones(g, os, Tones.RINGS, cfg().tone("ring").id(), null, "ring");
         case "tap" -> this.tones(g, os, Tones.TAPS, cfg().tone("tap").id(), null, "tap");
         default -> this.tones(g, os, Tones.ALERTS, cfg().tone(this.page).id(), null, "alert");
      }
   }

   private void main(Graphics2D g, PhoneOS os) {
      int mode = cfg().soundMode();
      float w = PhoneOS.W - Ui.INSET * 2.0F;
      float part = (w - 8.0F) / 3.0F;
      g.setColor(Ui.TRACK);
      g.fill(Ui.round(Ui.INSET, TOP, w, 48.0F, 14.0F));
      g.setColor(Ui.CHOSEN);
      g.fill(Ui.round(Ui.INSET + 4.0F + part * mode, TOP + 4.0F, part, 40.0F, 11.0F));
      for (int i = 0; i < 3; i++) {
         int which = i;
         Ui.center(g, i == mode ? os.fonts.semibold(19.0F) : os.fonts.regular(19.0F), Ui.LABEL, MODES[i], Ui.INSET + 4.0F + part * (i + 0.5F), TOP + 31.0F);
         this.hits.add(Ui.INSET + part * i, TOP - 6.0F, part, 60.0F, () -> {
            Device.get().hear(null, 0.0F);
            cfg().setSoundMode(which);
         });
      }

      String about = mode == OssConfig.RING ? "Calls ring and messages make a sound." : mode == OssConfig.VIBRATE ? "The phone shakes in your hand and buzzes softly." : "No sound and no shaking.";
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, about, Ui.INSET + 18.0F, TOP + 76.0F);

      Ui.card(g, LOUD_Y - 10.0F, LOUD_H * 3.0F + 10.0F, Ui.CARD);
      boolean on = mode == OssConfig.RING;
      for (int i = 0; i < 3; i++) {
         float y = LOUD_Y + i * LOUD_H;
         int loud = cfg().loud(LOUD[i]);
         Ui.text(g, os.fonts.regular(20.0F), on ? Ui.LABEL : Ui.TERTIARY, LOUD_NAMES[i], TRACK_X - 6.0F, y + 22.0F);
         Ui.right(g, os.fonts.regular(19.0F), on ? Ui.SECONDARY : Ui.TERTIARY, loud == 0 ? "Off" : loud * 10 + "%", PhoneOS.W - TRACK_X + 6.0F, y + 22.0F);
         float knob = TRACK_X + TRACK_W * loud / 10.0F;
         g.setColor(Ui.TRACK);
         g.fill(Ui.round(TRACK_X, y + 41.0F, TRACK_W, 6.0F, 6.0F));
         g.setColor(on ? Ui.BLUE : Ui.TERTIARY);
         g.fill(Ui.round(TRACK_X, y + 41.0F, knob - TRACK_X, 6.0F, 6.0F));
         g.setColor(new Color(0, 0, 0, 40));
         g.fill(new Ellipse2D.Float(knob - 14.0F, y + 31.0F, 28.0F, 28.0F));
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(knob - 13.0F, y + 30.0F, 26.0F, 26.0F));
      }

      float y = LOUD_Y + LOUD_H * 3.0F + 30.0F;
      Ui.card(g, y, Ui.ROW * 5.0F, Ui.CARD);
      this.row(g, os, y, Ui.GREEN, Icons.HANDSET, "Ringtone", cfg().tone("ring").label(), "ring", true);
      int own = 0;
      for (CommsStore.Contact c : people()) {
         own += cfg().ownRingtone(UUID.fromString(c.uuid)) == null ? 0 : 1;
      }

      this.row(g, os, y + Ui.ROW, Ui.ORANGE, Icons.PERSON, "Ringtones for People", own == 0 ? "None" : String.valueOf(own), "people", true);
      this.row(g, os, y + Ui.ROW * 2.0F, Ui.BLUE, Icons.BUBBLE, "Messages", cfg().tone("message").label(), "message", true);
      this.row(g, os, y + Ui.ROW * 3.0F, Ui.RED, Icons.ALARM, "Other Alerts", cfg().tone("alert").label(), "alert", true);
      this.row(g, os, y + Ui.ROW * 4.0F, Ui.GRAY, Icons.HAND, "Taps", cfg().tone("tap").label(), "tap", false);
      y += Ui.ROW * 5.0F + 30.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      String mic = Comms.get().mic();
      this.row(g, os, y, Ui.INDIGO, Icons.MIC, "Microphone", mic.isEmpty() ? "Automatic" : fit(g, os, mic, 200.0F), "mic", false);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "The sounds are those of your own Minecraft.", Ui.INSET + 18.0F, y + Ui.ROW + 32.0F);
   }

   private void row(Graphics2D g, PhoneOS os, float y, Color color, Icons.Glyph glyph, String title, String value, String target, boolean line) {
      Ui.row(g, os, y, color, glyph, title, value, true, line, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> this.go(target));
   }

   private void tones(Graphics2D g, PhoneOS os, List<Tones.Tone> tones, String chosen, String usual, String loud) {
      int extra = usual == null ? 0 : 1;
      int n = tones.size() + extra;
      Ui.card(g, LIST_Y, Ui.ROW * n, Ui.CARD);
      for (int i = 0; i < n; i++) {
         float y = LIST_Y + i * Ui.ROW;
         Tones.Tone tone = i < extra ? null : tones.get(i - extra);
         Ui.row(g, os, y, null, null, tone == null ? usual : tone.label(), tone != null && tone.disc() != null ? "Music Disc" : null, false, i < n - 1, false);
         if (tone == null ? chosen == null : tone.id().equals(chosen)) {
            g.setColor(Ui.BLUE);
            SettingsApp.check(g, PhoneOS.W - Ui.INSET - (tone != null && tone.disc() != null ? 152.0F : 30.0F), y + Ui.ROW * 0.5F);
         }

         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> {
            if (this.page.equals("person")) {
               cfg().setRingtone(this.person, tone == null ? null : tone.id());
            } else {
               cfg().setTone(this.page, tone.id());
            }

            this.changes++;
            Device.get().hear(tone == null ? cfg().tone("ring") : tone, Math.max(0.1F, cfg().loudness(loud)));
         });
      }

      if (cfg().soundMode() != OssConfig.RING) {
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Only heard with Ring on.", Ui.INSET + 18.0F, LIST_Y + Ui.ROW * n + 30.0F);
      }
   }

   private static String fit(Graphics2D g, PhoneOS os, String text, float width) {
      java.awt.FontMetrics m = g.getFontMetrics(os.fonts.regular(20.0F));
      if (m.stringWidth(text) <= width) {
         return text;
      }

      int n = text.length();
      while (n > 1 && m.stringWidth(text.substring(0, n) + "…") > width) {
         n--;
      }

      return text.substring(0, n).trim() + "…";
   }

   private static final int MIC_ROWS = 6;

   private void micPage(Graphics2D g, PhoneOS os) {
      Comms comms = Comms.get();
      if (comms.store() == null) {
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Join a world first: calls start there.", PhoneOS.W * 0.5F, 430.0F);
         return;
      }

      // How loud it is now.
      float y = TOP;
      float level = comms.micLevel();
      Ui.card(g, y, 156.0F, Ui.CARD);
      Ui.text(g, os.fonts.regular(20.0F), Ui.LABEL, "Say something", TRACK_X - 6.0F, y + 34.0F);
      Ui.right(g, os.fonts.regular(17.0F), level < 0.0F ? Ui.RED : Ui.SECONDARY, level < 0.0F ? "No microphone" : level > 0.92F ? "Too loud" : level > 0.4F ? "Good" : "Quiet", PhoneOS.W - TRACK_X + 6.0F, y + 34.0F);
      int bars = 24;
      float step = TRACK_W / bars;
      for (int i = 0; i < bars; i++) {
         boolean lit = level > (i + 0.5F) / bars;
         g.setColor(!lit ? Ui.TRACK : i >= bars * 0.92F ? Ui.RED : i >= bars * 0.4F ? Ui.GREEN : Ui.ORANGE);
         g.fill(Ui.round(TRACK_X + i * step, y + 50.0F, step - 5.0F, 20.0F, 5.0F));
      }

      String test = comms.micTest();
      g.setColor(test.isEmpty() ? Ui.BLUE : test.equals("recording") ? Ui.RED : Ui.GREEN);
      g.fill(Ui.round(TRACK_X, y + 88.0F, TRACK_W, 50.0F, 14.0F));
      Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, test.isEmpty() ? "Hear Yourself" : test.equals("recording") ? "Speak now…" : "This is what friends hear", PhoneOS.W * 0.5F, y + 120.0F);
      if (test.isEmpty()) {
         this.hits.add(TRACK_X, y + 88.0F, TRACK_W, 50.0F, comms::hearMic);
      }

      // Which one.
      y += 156.0F + 40.0F;
      Ui.caption(g, os, "Microphone", y, false);
      y += 14.0F;
      List<String> mics = comms.mics();
      String chosen = comms.mic();
      this.first = Math.max(0, Math.min(this.first, mics.size() - MIC_ROWS));
      int n = Math.min(MIC_ROWS, mics.size());
      Ui.card(g, y, Ui.ROW * (n + 1), Ui.CARD);
      this.micRow(g, os, y, "Automatic", chosen.isEmpty() || !mics.contains(chosen), "", n > 0);
      for (int i = 0; i < n; i++) {
         String name = mics.get(this.first + i);
         this.micRow(g, os, y + Ui.ROW * (i + 1), name, name.equals(chosen), name, i < n - 1);
      }

      y += Ui.ROW * (n + 1) + 30.0F;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "In use: " + fit(g, os, comms.micUsed().isEmpty() ? "…" : comms.micUsed(), 330.0F), Ui.INSET + 18.0F, y);
      y += 28.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      Ui.row(g, os, y, null, null, "Reduce Noise", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, comms.quietNoise());
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> this.useMic(comms.mic(), !comms.quietNoise()));
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Headphones keep the game out of your microphone.", Ui.INSET + 18.0F, y + Ui.ROW + 30.0F);
   }

   private void micRow(Graphics2D g, PhoneOS os, float y, String title, boolean on, String name, boolean line) {
      Ui.row(g, os, y, null, null, fit(g, os, title, 380.0F), null, false, line, false);
      if (on) {
         SettingsApp.check(g, PhoneOS.W - Ui.INSET - 30.0F, y + Ui.ROW * 0.5F);
      }

      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> this.useMic(name, Comms.get().quietNoise()));
   }

   private void useMic(String name, boolean quiet) {
      Comms.get().setMic(name, quiet);
      this.changes++;
   }

   private void peoplePage(Graphics2D g, PhoneOS os) {
      List<CommsStore.Contact> people = people();
      if (people.isEmpty()) {
         Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, "No Contacts Yet", PhoneOS.W * 0.5F, 430.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "People you add in Contacts show here.", PhoneOS.W * 0.5F, 462.0F);
         return;
      }

      this.first = Math.max(0, Math.min(this.first, people.size() - LIST_ROWS));
      int n = Math.min(LIST_ROWS, people.size());
      Ui.card(g, LIST_Y, Ui.ROW * n, Ui.CARD);
      for (int i = 0; i < n; i++) {
         CommsStore.Contact c = people.get(this.first + i);
         UUID id = UUID.fromString(c.uuid);
         float y = LIST_Y + i * Ui.ROW;
         Ui.row(g, os, y, Ui.GRAY, Icons.PERSON, c.name, cfg().ownRingtone(id) == null ? "Same" : cfg().ringtone(id).label(), true, i < n - 1, false);
         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> {
            this.person = id;
            this.go("person");
         });
      }

      if (people.size() > n) {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Scroll for more", PhoneOS.W * 0.5F, LIST_Y + Ui.ROW * n + 28.0F);
      }
   }

   void scroll(double amount) {
      if (this.page.equals("people") || this.page.equals("mic")) {
         this.first = Math.max(0, this.first - (int)Math.signum(amount));
         this.changes++;
      }
   }

   // ------------------------------------------------------------ dragging the bars

   /** True if a bar was taken hold of. */
   boolean press(float x, float y) {
      this.held = -1;
      if (this.page.equals("main") && y >= LOUD_Y && y < LOUD_Y + LOUD_H * 3.0F) {
         this.held = (int)((y - LOUD_Y) / LOUD_H);
         this.drag(x);
         return true;
      }

      return false;
   }

   void drag(float x) {
      if (this.held >= 0) {
         cfg().setLoud(LOUD[this.held], Math.max(0, Math.min(10, Math.round((x - TRACK_X) / TRACK_W * 10.0F))), false);
         this.changes++;
      }
   }

   void release() {
      if (this.held >= 0) {
         String what = LOUD[this.held];
         this.held = -1;
         cfg().save();
         if (cfg().soundMode() == OssConfig.RING) {
            Tones.Tone tone = cfg().tone(what);
            // With no sound for taps there is still something to hear while setting the bar.
            Device.get().hear(tone == Tones.NONE ? Tones.TAPS.get(1) : tone, cfg().loudness(what));
         }
      }
   }

   void closed() {
      this.release();
      Device.get().hear(null, 0.0F);
      this.go("main");
   }

   int stateHash() {
      if (this.page.equals("mic")) {
         Comms c = Comms.get();
         c.watchMic();
         return java.util.Objects.hash(this.changes, c.micLevel(), c.micTest(), c.mics(), c.micUsed(), c.quietNoise(), c.store() == null);
      }

      return (this.changes * 31 + this.page.hashCode()) * 31 + cfg().soundMode() + (this.page.startsWith("pe") ? people().size() : 0);
   }
}
