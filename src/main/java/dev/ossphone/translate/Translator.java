package dev.ossphone.translate;

/** Turns text into another language; one text at a time, a new one replaces the one before. */
public interface Translator {
   enum Stage {
      IDLE, STARTING, GETTING, WORKING, DONE, FAILED
   }

   /** Why nothing came of it. */
   enum Trouble {
      NO_BROWSER, OLD_BROWSER, LANGUAGES, NOT_LOADED, OTHER
   }

   /** Where the last text is. {@code got}: how much of a language is here, 0 to 1. */
   record State(Stage stage, Language from, Language to, String text, String result, float got, Trouble trouble) {
      public static final State IDLE = new State(Stage.IDLE, null, null, "", "", 0.0F, null);

      State at(Stage to, float got) {
         return new State(to, this.from, this.to, this.text, "", got, null);
      }

      /** It is about this text. */
      public boolean about(Language from, Language to, String text) {
         return this.from == from && this.to == to && this.text.equals(text);
      }
   }

   void ask(Language from, Language to, String text);

   State state();

   /** The language was used on this computer before, so nothing has to be loaded for it. */
   boolean has(Language language);

   /** Now and then, also while nothing is asked. */
   void tick();

   /** The app was thrown out of the open ones: what runs for it can end. */
   default void quit() {
   }
}
