package dev.ossphone.web;

import java.util.Locale;

/** Addresses a page on the phone may open. Others would start programs on the computer (mail, stores, calls). */
final class Schemes {
   private static final String[] ALLOWED = {"https:", "http:", "about:", "data:", "blob:", "javascript:"};

   private Schemes() {
   }

   static boolean allowed(String url) {
      String lower = url.strip().toLowerCase(Locale.ROOT);
      for (String scheme : ALLOWED) {
         if (lower.startsWith(scheme)) {
            return true;
         }
      }

      return false;
   }
}
