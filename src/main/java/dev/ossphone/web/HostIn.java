package dev.ossphone.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;

/** In a page process: what the game wants, one JSON object in a line on the standard input. The first are the options. */
final class HostIn {
   final JsonObject options;
   private final ConcurrentLinkedQueue<JsonObject> commands = new ConcurrentLinkedQueue<>();

   /** @param end runs when the game closed the page or is gone */
   HostIn(Runnable end) throws IOException {
      BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
      String first = in.readLine();
      if (first == null) {
         throw new IOException("no options");
      }

      this.options = JsonParser.parseString(first).getAsJsonObject();
      Thread.ofPlatform().daemon(true).name("in").start(() -> {
         try {
            String line;
            while ((line = in.readLine()) != null) {
               this.commands.add(JsonParser.parseString(line).getAsJsonObject());
            }
         } catch (IOException | RuntimeException e) {
            // As good as closed.
         }

         end.run();
      });
   }

   JsonObject next() {
      return this.commands.poll();
   }

   static double number(JsonObject o, String key) {
      return o.has(key) ? o.get(key).getAsDouble() : 0.0;
   }

   static String text(JsonObject o, String key) {
      return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
   }

   static boolean flag(JsonObject o, String key) {
      return o.has(key) && o.get(key).getAsBoolean();
   }
}
