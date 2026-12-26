package dev.ossphone.translate;

import java.util.Locale;

/** The languages of the browser's translator. */
public enum Language {
   ARABIC("ar", "Arabic", "العربية", Script.ARABIC),
   BENGALI("bn", "Bengali", "বাংলা", Script.BENGALI),
   BULGARIAN("bg", "Bulgarian", "Български", Script.CYRILLIC),
   CHINESE("zh", "Chinese", "简体中文", Script.CHINESE),
   CHINESE_OLD("zh-Hant", "Chinese (Traditional)", "繁體中文", Script.CHINESE),
   CROATIAN("hr", "Croatian", "Hrvatski", Script.LATIN),
   CZECH("cs", "Czech", "Čeština", Script.LATIN),
   DANISH("da", "Danish", "Dansk", Script.LATIN),
   DUTCH("nl", "Dutch", "Nederlands", Script.LATIN),
   ENGLISH("en", "English", "English", Script.LATIN),
   FINNISH("fi", "Finnish", "Suomi", Script.LATIN),
   FRENCH("fr", "French", "Français", Script.LATIN),
   GERMAN("de", "German", "Deutsch", Script.LATIN),
   GREEK("el", "Greek", "Ελληνικά", Script.GREEK),
   HEBREW("he", "Hebrew", "עברית", Script.HEBREW),
   HINDI("hi", "Hindi", "हिन्दी", Script.DEVANAGARI),
   HUNGARIAN("hu", "Hungarian", "Magyar", Script.LATIN),
   INDONESIAN("id", "Indonesian", "Bahasa Indonesia", Script.LATIN),
   ITALIAN("it", "Italian", "Italiano", Script.LATIN),
   JAPANESE("ja", "Japanese", "日本語", Script.JAPANESE),
   KANNADA("kn", "Kannada", "ಕನ್ನಡ", Script.KANNADA),
   KOREAN("ko", "Korean", "한국어", Script.KOREAN),
   LITHUANIAN("lt", "Lithuanian", "Lietuvių", Script.LATIN),
   MARATHI("mr", "Marathi", "मराठी", Script.DEVANAGARI),
   NORWEGIAN("no", "Norwegian", "Norsk", Script.LATIN),
   POLISH("pl", "Polish", "Polski", Script.LATIN),
   PORTUGUESE("pt", "Portuguese", "Português", Script.LATIN),
   ROMANIAN("ro", "Romanian", "Română", Script.LATIN),
   RUSSIAN("ru", "Russian", "Русский", Script.CYRILLIC),
   SLOVAK("sk", "Slovak", "Slovenčina", Script.LATIN),
   SLOVENIAN("sl", "Slovenian", "Slovenščina", Script.LATIN),
   SPANISH("es", "Spanish", "Español", Script.LATIN),
   SWEDISH("sv", "Swedish", "Svenska", Script.LATIN),
   TAMIL("ta", "Tamil", "தமிழ்", Script.TAMIL),
   TELUGU("te", "Telugu", "తెలుగు", Script.TELUGU),
   THAI("th", "Thai", "ไทย", Script.THAI),
   TURKISH("tr", "Turkish", "Türkçe", Script.LATIN),
   UKRAINIAN("uk", "Ukrainian", "Українська", Script.CYRILLIC),
   VIETNAMESE("vi", "Vietnamese", "Tiếng Việt", Script.LATIN);

   private enum Script {
      LATIN, CYRILLIC, GREEK, ARABIC, HEBREW, THAI, KOREAN, JAPANESE, CHINESE, DEVANAGARI, BENGALI, TAMIL, TELUGU, KANNADA
   }

   public final String code;
   public final String label;
   /** What its speakers call it. */
   public final String own;
   private final Script script;

   Language(String code, String label, String own, Script script) {
      this.code = code;
      this.label = label;
      this.own = own;
      this.script = script;
   }

   public static Language of(String code) {
      for (Language l : values()) {
         if (l.code.equals(code)) {
            return l;
         }
      }

      return null;
   }

   /** The one the computer is set to, or English. */
   public static Language ofComputer() {
      Locale at = Locale.getDefault();
      String code = at.getLanguage();
      Language found = of(code.equals("iw") ? "he" : code.equals("nb") || code.equals("nn") ? "no" : code.equals("in") ? "id" : code);
      return found == null ? ENGLISH : found == CHINESE && ("TW".equals(at.getCountry()) || "HK".equals(at.getCountry())) ? CHINESE_OLD : found;
   }

   /** Written from right to left. */
   public boolean leftwards() {
      return this.script == Script.ARABIC || this.script == Script.HEBREW;
   }

   /** Whether the text can be in this language, going by its letters. One without letters can be in any. */
   public boolean fits(String text) {
      int[] n = new int[Script.values().length];
      boolean kana = false;
      int all = 0;
      for (int c : text.codePoints().toArray()) {
         Script s = script(c);
         if (s != null) {
            kana |= s == Script.JAPANESE;
            n[s.ordinal()]++;
            all++;
         }
      }

      int mine = n[this.script.ordinal()];
      if (this.script == Script.JAPANESE) {
         mine += n[Script.CHINESE.ordinal()];
      } else if (this.script == Script.CHINESE && kana) {
         return false;
      }

      return mine * 2 >= all;
   }

   private static Script script(int c) {
      // Vowels above and below a letter count, too. Digits and signs belong to no script.
      return switch (Character.UnicodeScript.of(c)) {
         case LATIN -> Script.LATIN;
         case CYRILLIC -> Script.CYRILLIC;
         case GREEK -> Script.GREEK;
         case ARABIC -> Script.ARABIC;
         case HEBREW -> Script.HEBREW;
         case THAI -> Script.THAI;
         case HANGUL -> Script.KOREAN;
         case HIRAGANA, KATAKANA -> Script.JAPANESE;
         case HAN -> Script.CHINESE;
         case DEVANAGARI -> Script.DEVANAGARI;
         case BENGALI -> Script.BENGALI;
         case TAMIL -> Script.TAMIL;
         case TELUGU -> Script.TELUGU;
         case KANNADA -> Script.KANNADA;
         default -> null;
      };
   }
}
