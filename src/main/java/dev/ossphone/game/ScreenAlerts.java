package dev.ossphone.game;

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

   private record Note(String title, String body, long at) {
   }

   private static volatile Note note;

   private ScreenAlerts() {
   }

   /** True if this belongs on the game's screen now. */
   public static boolean on() {
      return OssConfig.get().alerts() == 1 && !PhoneRenderer.state().held();
   }

   /** Any thread. */
   public static void show(String title, String body) {
      note = new Note(title, body, System.currentTimeMillis());
   }

   /** Render thread, with the rest of the game's display. */
   public static void draw(Painter g, int width) {
      if (!on()) {
         return;
      }

      Comms comms = Comms.get();
      Comms.CallState state = comms.callState();
      UUID peer = comms.callPeer();
      if (state != Comms.CallState.IDLE && !comms.hushed()) {
         String name = peer == null || comms.store() == null ? "OSS Phone" : comms.store().name(peer);
         if (state == Comms.CallState.RINGING) {
            boolean keys = !OssPhone.answerKey.isUnbound();
            card(g, width, GREEN, name, comms.incomingVideo() ? "Incoming video call" : "Incoming call", keys ? key(OssPhone.answerKey, "Answer") : key(OssPhone.openKey, "Open phone"),
               OssPhone.hangUpKey.isUnbound() ? "" : key(OssPhone.hangUpKey, "Decline"));
         } else {
            int s = comms.callSeconds();
            card(g, width, GREEN, name, state == Comms.CallState.ACTIVE ? String.format("In a call  %d:%02d", s / 60, s % 60) : "Calling...", key(OssPhone.openKey, "Open phone"),
               OssPhone.hangUpKey.isUnbound() ? "" : key(OssPhone.hangUpKey, "Hang up"));
         }

         return;
      }

      Note n = note;
      if (n != null) {
         if (System.currentTimeMillis() - n.at > STAY_MS) {
            note = null;
         } else {
            card(g, width, BLUE, n.title, n.body, key(OssPhone.openKey, "Open phone"), "");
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
      return "[" + keyName(key) + "] " + what;
   }

   private static void card(Painter g, int width, int color, String title, String body, String left, String right) {
      net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
      int most = Math.max(120, Math.min(220, width / 2));
      String t = fit(font, title, most);
      String b = fit(font, body, most);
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

   private static String fit(net.minecraft.client.gui.Font font, String text, int most) {
      String line = text.replace('\n', ' ');
      return font.width(line) <= most ? line : font.plainSubstrByWidth(line, most - font.width("...")) + "...";
   }
}
