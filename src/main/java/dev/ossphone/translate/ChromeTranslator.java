package dev.ossphone.translate;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.SafeFile;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The translator that is part of Chrome (138 and later). It works on this computer: only the languages are loaded from
 * the internet, once, and no text is sent anywhere. It runs in a hidden browser of its own, because the one for calls
 * must not load parts of Chrome, and that is closed again when nobody translates.
 */
public final class ChromeTranslator implements Translator {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-translate");
   private static final Gson GSON = new Gson();
   private static final long SECOND = 1_000_000_000L;
   private static final long REST = 120L * SECOND;
   private static final ChromeTranslator ONE = new ChromeTranslator();
   private final Path folder = WebEngineOptions.defaultDataDir().resolveSibling("OssPhone");
   private volatile State state = State.IDLE;
   private volatile Set<String> have;
   private WebEngine engine;
   private LocalHttp http;
   private WebPage page;
   private boolean ready;
   private int id;
   /** When something last happened. */
   private long last;
   private boolean hooked;

   private ChromeTranslator() {
   }

   public static Translator get() {
      return ONE;
   }

   /** Closes its browser; the next text starts another. */
   public static void restart() {
      ONE.stop(false);
      synchronized (ONE) {
         ONE.state = State.IDLE;
         ONE.have = null;
      }
   }

   @Override
   public State state() {
      return this.state;
   }

   @Override
   public synchronized void ask(Language from, Language to, String text) {
      this.id++;
      this.last = System.nanoTime();
      this.state = new State(this.ready ? Stage.WORKING : Stage.STARTING, from, to, text, "", 0.0F, null);
      if (this.engine == null) {
         this.start();
      } else if (this.ready) {
         this.send();
      }
   }

   private void start() {
      try {
         Path data = this.folder.resolve("Translate");
         if (!WebEngine.free(data)) {
            // Another game is translating.
            data = this.folder.resolve("Translate-2");
         }

         this.http = new LocalHttp();
         WebEngine e = new WebEngine(new WebEngineOptions(data, "", List.of(), true));
         this.engine = e;
         e.addStatusListener(s -> this.onEngine(e, s));
         e.start();
         this.page = e.createPage(new WebPage.Options("translate", 64, 64, 1.0, WebPage.Format.JPEG, 88, "", this.http.url("translate.html")));
         this.page.onMessage(m -> this.onPage(e, m));
         this.page.setFrameRate(1);
         if (!this.hooked) {
            this.hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> this.stop(false), "ossphone-translate-shutdown"));
         }
      } catch (IOException | RuntimeException e) {
         LOGGER.error("The translator could not start", e);
         this.fail(Trouble.OTHER);
         this.stop(true);
      }
   }

   private void send() {
      State s = this.state;
      this.page.evalTouched("tr.ask(" + this.id + "," + GSON.toJson(s.from().code) + "," + GSON.toJson(s.to().code) + "," + GSON.toJson(s.text()) + ")");
   }

   private boolean waiting() {
      Stage s = this.state.stage();
      return s == Stage.STARTING || s == Stage.GETTING || s == Stage.WORKING;
   }

   private void fail(Trouble why) {
      State s = this.state;
      this.state = new State(Stage.FAILED, s.from(), s.to(), s.text(), "", 0.0F, why);
   }

   private synchronized void onEngine(WebEngine of, WebEngine.Status status) {
      if (of == this.engine && (status == WebEngine.Status.NO_BROWSER || status == WebEngine.Status.FAILED)) {
         if (this.waiting()) {
            this.fail(status == WebEngine.Status.NO_BROWSER ? Trouble.NO_BROWSER : Trouble.OTHER);
         }

         this.stop(true);
      }
   }

   private synchronized void onPage(WebEngine of, String message) {
      if (of != this.engine) {
         return;
      }

      JsonObject o = JsonParser.parseString(message).getAsJsonObject();
      String what = o.get("t").getAsString();
      if (what.equals("ready")) {
         this.ready = true;
         if (this.waiting()) {
            this.last = System.nanoTime();
            this.state = this.state.at(Stage.WORKING, 0.0F);
            this.send();
         }

         return;
      }

      if (what.equals("here")) {
         this.keep(o.get("from").getAsString(), o.get("to").getAsString());
         return;
      }

      if (o.get("id").getAsInt() != this.id || !this.waiting()) {
         return;
      }

      this.last = System.nanoTime();
      switch (what) {
         case "got" -> {
            float got = o.get("p").getAsFloat();
            this.state = this.state.at(got < 1.0F ? Stage.GETTING : Stage.WORKING, got);
         }
         case "done" -> {
            State s = this.state;
            this.state = new State(Stage.DONE, s.from(), s.to(), s.text(), o.get("text").getAsString(), 1.0F, null);
         }
         case "fail" -> {
            LOGGER.warn("Not translated: {}", o.get("more").getAsString());
            this.fail(switch (o.get("why").getAsString()) {
               case "old" -> Trouble.OLD_BROWSER;
               case "pair" -> Trouble.LANGUAGES;
               case "load" -> Trouble.NOT_LOADED;
               default -> Trouble.OTHER;
            });
         }
         default -> {
         }
      }
   }

   // ------------------------------------------------------------ the languages that are here

   private Path list() {
      return this.folder.resolve("Translate").resolve("languages.json");
   }

   @Override
   public boolean has(Language language) {
      Set<String> now = this.have;
      if (now == null) {
         now = SafeFile.read(this.list(), s -> GSON.fromJson(s, new TypeToken<Set<String>>() {}));
         this.have = now = now == null ? Set.of() : now;
      }

      // Every other language comes with English.
      return language == Language.ENGLISH || now.contains(language.code);
   }

   private void keep(String from, String to) {
      this.has(Language.ENGLISH);
      Set<String> next = new HashSet<>(this.have);
      if (next.add(from) | next.add(to)) {
         this.have = next;
         try {
            Files.createDirectories(this.list().getParent());
            SafeFile.write(this.list(), GSON.toJson(next));
         } catch (IOException e) {
            LOGGER.warn("The list of languages could not be saved", e);
         }
      }
   }

   // ------------------------------------------------------------ the end

   @Override
   public void tick() {
      if (this.engine == null) {
         return;
      }

      synchronized (this) {
         long quiet = System.nanoTime() - this.last;
         Stage s = this.state.stage();
         if (this.waiting() && quiet > (s == Stage.WORKING ? 60L : 90L) * SECOND) {
            // A language that does not come: the page only ever hears of what arrives.
            this.fail(s == Stage.STARTING ? Trouble.OTHER : Trouble.NOT_LOADED);
            this.stop(true);
         } else if (!this.waiting() && quiet > REST) {
            this.stop(true);
         }
      }
   }

   @Override
   public void quit() {
      if (this.engine != null && !this.waiting()) {
         this.stop(true);
      }
   }

   private void stop(boolean aside) {
      WebEngine e;
      LocalHttp h;
      synchronized (this) {
         e = this.engine;
         h = this.http;
         this.engine = null;
         this.http = null;
         this.page = null;
         this.ready = false;
      }

      Runnable close = () -> {
         if (e != null) {
            e.close();
         }

         if (h != null) {
            h.close();
         }
      };
      if (aside) {
         Thread.ofPlatform().daemon(true).name("ossphone-translate-stop").start(close);
      } else {
         close.run();
      }
   }
}
