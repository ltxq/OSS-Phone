package dev.ossphone.web;

import com.google.gson.JsonObject;
import java.util.List;

/** Keyboard input as Chromium's DevTools protocol wants it, for WebView2 and the hidden Chrome. */
public final class CdpInput {
   private CdpInput() {
   }

   public static JsonObject text(String text) {
      JsonObject o = new JsonObject();
      o.addProperty("text", text);
      return o;
   }

   /** Parameters for Input.dispatchKeyEvent, pressed and let go; empty for a key pages do not get. */
   public static List<JsonObject> key(String name) {
      int code = switch (name) {
         case "Backspace" -> 8;
         case "Enter" -> 13;
         case "ArrowLeft" -> 37;
         case "ArrowUp" -> 38;
         case "ArrowRight" -> 39;
         case "ArrowDown" -> 40;
         default -> 0;
      };
      if (code == 0) {
         return List.of();
      }

      JsonObject down = new JsonObject();
      down.addProperty("type", code == 13 ? "keyDown" : "rawKeyDown");
      if (code == 13) {
         down.addProperty("text", "\r");
      }

      JsonObject up = new JsonObject();
      up.addProperty("type", "keyUp");
      for (JsonObject o : List.of(down, up)) {
         o.addProperty("key", name);
         o.addProperty("code", name);
         o.addProperty("windowsVirtualKeyCode", code);
      }

      return List.of(down, up);
   }
}
