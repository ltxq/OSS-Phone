package dev.ossphone.os;

import java.awt.image.BufferedImage;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Emoji in colour. Java draws them in colour only on some computers, so the browser that runs the calls paints each one
 * once, with the computer's own emoji, and hands over the picture: nothing to download, and nothing in the mod's file.
 */
public final class Emoji {
   private static final Map<String, BufferedImage> PICTURES = new ConcurrentHashMap<>();
   private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
   private static final AtomicInteger MADE = new AtomicInteger();
   private static volatile Consumer<String> painter;

   /** A piece of a text: one emoji, or letters. */
   public record Part(String text, boolean emoji) {
   }

   private Emoji() {
   }

   /** Who paints them, from now on. */
   public static void paintedBy(Consumer<String> by) {
      painter = by;
   }

   static boolean on() {
      return painter != null;
   }

   /** Counts the pictures that came in; the screen is drawn again then. */
   public static int made() {
      return MADE.get();
   }

   public static void put(String emoji, BufferedImage picture) {
      if (picture != null && ASKED.containsKey(emoji)) {
         PICTURES.put(emoji, picture);
         MADE.incrementAndGet();
      }
   }

   /** Null until it is painted. */
   static BufferedImage picture(String emoji) {
      BufferedImage img = PICTURES.get(emoji);
      Consumer<String> by = painter;
      if (img == null && by != null) {
         long now = System.currentTimeMillis();
         Long before = ASKED.get(emoji);
         // Asked again now and then: the page may not have been there yet.
         if (before == null ? ASKED.size() < 4000 : now - before > 3000L) {
            ASKED.put(emoji, now);
            by.accept(emoji);
         }
      }

      return img;
   }

   /** A quick look: false for nearly every text. */
   static boolean maybe(String s) {
      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         if (c >= 0x203C && (Character.isSurrogate(c) || c == 0xFE0F || c == 0x20E3 || Character.isEmojiPresentation(c))) {
            return true;
         }
      }

      return false;
   }

   /** One emoji, with everything joined to it. */
   public static boolean is(String cluster) {
      if (cluster.isEmpty() || cluster.length() > 32) {
         return false;
      }

      int c = cluster.codePointAt(0);
      if (Character.isEmojiPresentation(c)) {
         return true;
      }

      return cluster.indexOf(0xFE0F) > 0 && Character.isEmoji(c) || cluster.length() == 4 && c >= 0x1F1E6 && c <= 0x1F1FF;
   }

   /** What a reader sees as one letter each. */
   public static List<String> letters(String s) {
      List<String> out = new ArrayList<>();
      BreakIterator it = BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
      it.setText(s);
      int from = it.first();
      for (int to = it.next(); to != BreakIterator.DONE; from = to, to = it.next()) {
         out.add(s.substring(from, to));
      }

      return out;
   }

   static List<Part> parts(String s) {
      List<Part> out = new ArrayList<>();
      StringBuilder plain = new StringBuilder();
      for (String l : letters(s)) {
         if (is(l)) {
            if (!plain.isEmpty()) {
               out.add(new Part(plain.toString(), false));
               plain.setLength(0);
            }

            out.add(new Part(l, true));
         } else {
            plain.append(l);
         }
      }

      if (!plain.isEmpty()) {
         out.add(new Part(plain.toString(), false));
      }

      return out;
   }

   /** How many emoji a text is made of, if of nothing else; otherwise 0. */
   public static int only(String s) {
      if (!maybe(s)) {
         return 0;
      }

      int n = 0;
      for (String l : letters(s)) {
         if (is(l)) {
            n++;
         } else if (!l.isBlank()) {
            return 0;
         }
      }

      return n;
   }
}
