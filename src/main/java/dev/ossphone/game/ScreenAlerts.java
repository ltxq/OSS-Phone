package dev.ossphone.game;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.PhoneRenderer;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Calls and messages on the game's own screen (Settings, Notifications, On Screen): a small card at the right edge
 * while the phone is put away. With the phone in the hand they show on the phone.
 */
public final class ScreenAlerts {
   private static final long STAY_MS = 6000L;
   private static final int GREEN = 0xFF34C759;
   private static final int BLUE = 0xFF0A84FF;

   /** What each version of the game draws with. */
   public interface Painter {
      void fill(int x0, int y0, int x1, int y1, int color);

      void text(String text, int x, int y, int color);
   }

   private record Note(String title, String body, UUID with, long at) {
   }

   private static volatile Note note;

   private ScreenAlerts() {
   }

   /** True if this belongs on the game's screen now. */
   public static boolean on() {
      return OssConfig.get().alerts() == 1 && !PhoneRenderer.state().held();
   }

   /** What is being answered in its card, and what is written so far. Game thread. */
   private static Note answered;
   private static String draft = "";

   /** Any thread; {@code with}: who wrote it and can be answered, or null. */
   public static void show(String title, String body, UUID with) {
      note = new Note(title, body, with, System.currentTimeMillis());
   }

   /** Alarms, timers and events: on the phone if it is out, else on the game's screen. Loud ones do not care for Do Not Disturb. */
   public static void remind(String app, String title, String body, boolean loud) {
      if (!app.equals("clock")) {
         dev.ossphone.os.Badges.add(app, null);
      }

      if (!loud && Quiet.holds(app, title, body, null)) {
         return;
      }

      if (PhoneRenderer.state().held()) {
         PhoneRenderer.os().notify(app, title, body);
      } else {
         show(title, body, null);
         reminder = note;
         dev.ossphone.os.Device.get().alert(app);
      }
   }

   /** A card that shows whatever is set for messages. */
   private static volatile Note reminder;

   /** The card of a message shows now. */
   public static boolean canReply() {
      Note n = note;
      Comms comms = Comms.get();
      return on() && n != null && n.with != null && comms.store() != null && System.currentTimeMillis() - n.at <= STAY_MS
         && (comms.callState() == Comms.CallState.IDLE || comms.hushed());
   }

   /** False if the message is gone already. */
   public static boolean startReply() {
      answered = canReply() ? note : null;
      draft = "";
      return answered != null;
   }

   public static void write(String text) {
      if (draft.length() < 2000) {
         draft += text;
      }
   }

   public static void erase() {
      draft = dev.ossphone.os.apps.MessagesApp.shorter(draft);
   }

   /** False if there is nothing to send yet. */
   public static boolean sendReply() {
      Note n = answered;
      if (n == null || draft.isBlank()) {
         return false;
      }

      Comms.get().reach(n.with);
      Comms.get().send(n.with, draft);
      if (note == n) {
         // A moment longer, to see that it went out.
         note = new Note(Lang.f(Comms.get().verified(n.with) ? "Sent to {}" : "Goes out later: {}", n.title), draft.strip(), null, System.currentTimeMillis() - STAY_MS + 1800L);
      }

      return true;
   }

   public static void endReply() {
      Note n = note;
      if (n != null && n == answered) {
         note = null;
      } else if (n != null && n.with != null) {
         // Came in meanwhile: now it can be read.
         note = new Note(n.title, n.body, n.with, System.currentTimeMillis());
      }

      answered = null;
      draft = "";
   }

   /** Render thread, with the rest of the game's display. */
   public static void draw(Painter g, int width) {
      dev.ossphone.maps.Places.Place to = dev.ossphone.maps.Places.guide();
      if (to != null) {
         net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
         String name = fit(font, to.name, 140);
         String way = dev.ossphone.maps.Places.way(to, dev.ossphone.os.Device.get().world());
         int w = Math.max(font.width(name), font.width(way)) + 17;
         g.fill(4, 4, 4 + w, 32, 0xB0101318);
         g.fill(4, 4, 7, 32, dev.ossphone.maps.PinLook.color(to).getRGB());
         g.text(name, 12, 8, 0xFFFFFFFF);
         g.text(way, 12, 20, 0xFFC7CBD4);
      }

      Note only = reminder;
      if (!on()) {
         if (only != null && only == note && !PhoneRenderer.state().held() && System.currentTimeMillis() - only.at <= STAY_MS) {
            card(g, width, BLUE, only.title, only.body, key(OssPhone.openKey, "Open phone"), "");
         }

         return;
      }

      if (answered != null) {
         reply(g, width);
         return;
      }

      Comms comms = Comms.get();
      Comms.CallState state = comms.callState();
      UUID peer = comms.callPeer();
      if (state != Comms.CallState.IDLE && !comms.hushed()) {
         String name = peer == null || comms.store() == null ? "OSS Phone" : comms.callName();
         if (state == Comms.CallState.RINGING) {
            boolean keys = !OssPhone.answerKey.isUnbound();
            card(g, width, GREEN, name, comms.callGroup() != null ? "Incoming group call" : comms.incomingVideo() ? "Incoming video call" : "Incoming call", keys ? key(OssPhone.answerKey, "Answer") : key(OssPhone.openKey, "Open phone"),
               OssPhone.hangUpKey.isUnbound() ? "" : key(OssPhone.hangUpKey, "Decline"));
         } else {
            int s = comms.callSeconds();
            card(g, width, GREEN, name, state == Comms.CallState.ACTIVE ? dev.ossphone.os.Lang.f("In a call  {}", String.format("%d:%02d", s / 60, s % 60)) : "Calling...", key(OssPhone.openKey, "Open phone"),
               OssPhone.hangUpKey.isUnbound() ? "" : key(OssPhone.hangUpKey, "Hang up"));
         }

         return;
      }

      Note n = note;
      if (n != null) {
         if (System.currentTimeMillis() - n.at > STAY_MS) {
            note = null;
         } else {
            boolean reply = n.with != null && !OssPhone.replyKey.isUnbound();
            card(g, width, BLUE, n.title, n.body, reply ? key(OssPhone.replyKey, "Reply") : key(OssPhone.openKey, "Open phone"), "");
         }
      }
   }

   /** The name on the key itself: with a Thai (or other) layout chosen, the game calls Y by the letter it would type. */
   public static String keyName(KeyMapping key) {
      String shown = key.getTranslatedKeyMessage().getString();
      String id = key.saveString();
      String own = id.startsWith("key.keyboard.") ? id.substring("key.keyboard.".length()) : "";
      if (own.length() == 1) {
         return own.toUpperCase(java.util.Locale.ROOT);
      }

      boolean foreign = !own.isEmpty() && shown.length() == 1 && shown.charAt(0) > 126;
      return foreign ? Character.toUpperCase(own.charAt(0)) + own.substring(1).replace('.', ' ') : shown;
   }

   private static String key(KeyMapping key, String what) {
      return "[" + keyName(key) + "] " + Lang.t(what);
   }

   private static void card(Painter g, int width, int color, String title, String body, String left, String right) {
      net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
      int most = Math.max(120, Math.min(220, width / 2));
      String[] own = new String[2];
      Lang.written(() -> {
         own[0] = Lang.t(title);
         own[1] = Lang.t(body);
      });
      String t = fit(font, own[0], most);
      String b = fit(font, own[1], most);
      int gap = right.isEmpty() ? 0 : 10;
      int w = Math.max(110, Math.max(Math.max(font.width(t), font.width(b)), font.width(left) + gap + font.width(right)));
      int x = width - w - 18;
      // Below the potion icons.
      int y = 56;
      g.fill(x - 8, y, width - 4, y + 48, 0xD0101318);
      g.fill(x - 8, y, x - 5, y + 48, color);
      g.text(t, x, y + 7, 0xFFFFFFFF);
      g.text(b, x, y + 19, 0xFFC7CBD4);
      g.text(left, x, y + 34, color);
      if (!right.isEmpty()) {
         g.text(right, x + font.width(left) + gap, y + 34, 0xFFFF6B60);
      }
   }

   /** The message with a field below it. */
   private static void reply(Painter g, int width) {
      net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
      int w = Math.max(150, Math.min(220, width / 2));
      int x = width - w - 18;
      int y = 56;
      g.fill(x - 8, y, width - 4, y + 66, 0xE0101318);
      g.fill(x - 8, y, x - 5, y + 66, BLUE);
      Note newest = note;
      boolean more = newest != null && answered.with.equals(newest.with);
      g.text(fit(font, answered.title, w), x, y + 7, 0xFFFFFFFF);
      g.text(fit(font, more ? newest.body : answered.body, w), x, y + 19, 0xFFC7CBD4);
      g.fill(x - 1, y + 32, x + w + 5, y + 48, 0xFF2C3038);
      String line = draft.replace('\n', ' ');
      // The end of it, as much as fits.
      String shown = font.width(line) <= w - 8 ? line : font.plainSubstrByWidth(line, w - 8, true);
      if (draft.isEmpty()) {
         g.text(Lang.t("Reply..."), x + 3, y + 36, 0xFF7C828F);
      } else {
         g.text(shown, x + 3, y + 36, 0xFFFFFFFF);
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         int cx = x + 3 + (draft.isEmpty() ? 0 : font.width(shown));
         g.fill(cx, y + 34, cx + 1, y + 46, 0xFFFFFFFF);
      }

      g.text("[Enter] " + Lang.t("Send"), x, y + 53, draft.isBlank() ? 0xFF7C828F : BLUE);
      g.text("[Esc] " + Lang.t("Close"), x + font.width("[Enter] " + Lang.t("Send")) + 10, y + 53, 0xFFC7CBD4);
   }

   private static String fit(net.minecraft.client.gui.Font font, String text, int most) {
      String line = text.replace('\n', ' ');
      return font.width(line) <= most ? line : font.plainSubstrByWidth(line, most - font.width("...")) + "...";
   }
}
