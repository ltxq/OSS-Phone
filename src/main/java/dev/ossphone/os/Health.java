package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.Updates;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.tiktok.web.WebEngine;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * What the phone needs to work, one thing after the other, and what can be done if one is missing. The internet and the
 * disk are only tried when somebody asks; the rest is as it is at this moment, so a repair shows at once.
 */
public final class Health {
   public enum State { GOOD, WAIT, WARN, BAD, OFF }

   /** What helps: {@link #act} does it. */
   public enum Fix {
      NONE(""), BROWSER("Download Chrome"), AGAIN("Try Again"), AIR("Turn On"), SHOWN("Change"), REPAIR("Repair"), FAULTS("Show"), UPDATE("Open Page");

      public final String label;

      Fix(String label) {
         this.label = label;
      }
   }

   public record Check(String title, State state, String says, Fix fix) {
      Check(String title, State state, String says) {
         this(title, state, says, Fix.NONE);
      }
   }

   private static final List<String> HOSTS = List.of("https://0.peerjs.com/", "https://api.github.com/", "https://www.google.com/generate_204");
   private static final long ROOM = 300L << 20;
   private static volatile boolean trying;
   /** Null: not tried yet. */
   private static volatile Boolean internet;
   private static volatile Boolean disk;

   private Health() {
   }

   public static boolean trying() {
      return trying;
   }

   /** Tries the internet and the disk; the answers come while the page is looked at. */
   public static synchronized void look() {
      if (trying) {
         return;
      }

      trying = true;
      Path data = Device.get().dataDir();
      Thread.ofVirtual().name("ossphone-health").start(() -> {
         try {
            disk = writes(data);
            internet = reaches();
         } finally {
            trying = false;
         }
      });
      Updates.ask();
   }

   private static boolean reaches() {
      try (dev.ossphone.web.Once http = new dev.ossphone.web.Once(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6L)))) {
         for (String host : HOSTS) {
            try {
               // Any answer will do.
               http.send(HttpRequest.newBuilder(URI.create(host)).timeout(Duration.ofSeconds(8L)).header("User-Agent", "OSS-Phone").method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
               return true;
            } catch (java.io.IOException e) {
               // The next one.
            }
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      } catch (RuntimeException e) {
         OssPhone.LOGGER.debug("OSS Phone: could not try the internet", e);
      }

      return false;
   }

   static boolean writes(Path data) {
      Path t = null;
      try {
         Files.createDirectories(data);
         t = Files.createTempFile(data, "try", ".part");
         Files.writeString(t, "OK");
         return Files.readString(t).equals("OK") && Files.getFileStore(data).getUsableSpace() > ROOM;
      } catch (java.io.IOException | RuntimeException e) {
         return false;
      } finally {
         try {
            if (t != null) {
               Files.deleteIfExists(t);
            }
         } catch (java.io.IOException e) {
            // It is as good as empty.
         }
      }
   }

   // ------------------------------------------------------------ the list

   public static List<Check> all(PhoneOS os) {
      List<Check> out = new ArrayList<>();
      Comms c = Comms.get();
      boolean online = c.net() == Comms.Net.ONLINE;
      out.add(internet(online ? Boolean.TRUE : internet));
      out.add(browser(c.browser(), c.browserComes()));
      out.add(network(c.net()));
      Air air = c.air();
      OssConfig cfg = OssConfig.get();
      out.add(seeing(online, c.inWorld(), air.mode() == Air.Mode.OFF, cfg.shownTo() == 2, air.around(), air.seen().size()));
      out.add(disk == null ? new Check("Storage", State.WAIT, "Checking\u2026") : disk ? new Check("Storage", State.GOOD, "Your things can be saved")
         : new Check("Storage", State.BAD, "The disk is full, or the game's folder can't be written to"));
      List<String> broken = os.broken();
      out.add(broken.isEmpty() ? new Check("Apps", State.GOOD, "All of them work")
         : new Check("Apps", State.WARN, Lang.f("Stopped since the start: {}", String.join(", ", broken.stream().map(Lang::t).toList())), Fix.REPAIR));
      int grave = dev.ossphone.Troubles.get().grave();
      out.add(grave == 0 ? new Check("Problems", State.GOOD, "None noted", Fix.FAULTS) : new Check("Problems", State.WARN, Lang.f("Noted: {}", grave), Fix.FAULTS));
      out.add(version(Updates.state(), Updates.newer()));
      return out;
   }

   static Check internet(Boolean there) {
      return there == null ? new Check("Internet", State.WAIT, "Checking\u2026") : there ? new Check("Internet", State.GOOD, "Connected")
         : new Check("Internet", State.BAD, "Nothing answers. Check the computer's connection or its firewall.", Fix.AGAIN);
   }

   static Check browser(WebEngine.Status s, float comes) {
      String title = "Browser Inside";
      if (s == null) {
         return new Check(title, State.OFF, "Starts as soon as you are in a world");
      }

      return switch (s) {
         case NO_BROWSER -> new Check(title, State.BAD, "This computer has neither Chrome nor Edge. Calls, messages and seeing each other need one.", Fix.BROWSER);
         case FAILED -> new Check(title, State.BAD, "It did not start", Fix.AGAIN);
         case INSTALLING -> new Check(title, State.WAIT, Lang.f("Downloading\u2026 {}%", (int)(Math.max(0.0F, comes) * 100.0F)));
         case STARTING, STOPPED -> new Check(title, State.WAIT, "Starting\u2026");
         default -> new Check(title, State.GOOD, "Runs");
      };
   }

   static Check network(Comms.Net n) {
      String title = "Calls & Messages";
      return switch (n) {
         case ONLINE -> new Check(title, State.GOOD, "Friends can reach you");
         case STARTING, CONNECTING -> new Check(title, State.WAIT, "Connecting\u2026");
         case ID_TAKEN -> new Check(title, State.WARN, "Your account is on the phone network from another game or device", Fix.AGAIN);
         case OFF -> new Check(title, State.OFF, "Starts as soon as you are in a world");
         case NO_BROWSER -> new Check(title, State.BAD, "Needs the browser above");
         case OFFLINE -> new Check(title, State.BAD, "The phone network does not answer", Fix.AGAIN);
      };
   }

   static Check seeing(boolean online, boolean inWorld, boolean airOff, boolean nobody, int around, int phones) {
      String title = "Seeing Each Other";
      if (!inWorld) {
         return new Check(title, State.OFF, "Starts as soon as you are in a world");
      }

      if (!online) {
         return new Check(title, State.BAD, "Needs the phone network above");
      }

      if (airOff) {
         return new Check(title, State.WARN, "Air is off, so phones near you are not looked for", Fix.AIR);
      }

      if (nobody) {
         return new Check(title, State.WARN, "You chose that nobody sees your phone", Fix.SHOWN);
      }

      return new Check(title, State.GOOD, around == 0 ? "Ready. No other player is near." : Lang.f("Players near: {}, with this phone: {}", around, phones));
   }

   static Check version(Updates.State s, String newer) {
      String title = "Phone Version";
      return switch (s) {
         case NEWER -> new Check(title, State.WARN, Lang.f("{} is out, you have {}", newer, Updates.version()), Fix.UPDATE);
         case NEWEST -> new Check(title, State.GOOD, Lang.f("{} is the newest", Updates.version()));
         case ASKING -> new Check(title, State.WAIT, "Checking\u2026");
         default -> new Check(title, State.OFF, Lang.f("You have {}", Updates.version()));
      };
   }

   /** Does what helps, as far as it can be done without a page of its own. */
   public static void act(Fix fix) {
      switch (fix) {
         case BROWSER -> Comms.get().getBrowser();
         case AGAIN -> {
            Comms.get().tryAgain();
            look();
         }
         case AIR -> Comms.get().air().setMode(Air.Mode.OPEN);
         case UPDATE -> Device.get().openLink(Updates.PAGE);
         default -> {
         }
      }
   }

   /** For somebody who is asked for help: only what is above, no names and no keys. In English whatever the menus speak. */
   public static String report(PhoneOS os) {
      Comms c = Comms.get();
      StringBuilder s = new StringBuilder("OSS Phone " + Updates.version() + ", Minecraft " + Updates.game() + ", " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + "\n");
      s.append("internet: ").append(internet).append(", disk: ").append(disk).append('\n');
      s.append("browser: ").append(c.browser()).append(", network: ").append(c.net()).append(' ').append(c.netHost()).append('\n');
      s.append("air: ").append(c.air().mode()).append(c.air().online() ? " online" : " offline").append(", near: ").append(c.air().around()).append(", phones: ").append(c.air().seen().size()).append(", shown to: ").append(OssConfig.get().shownTo()).append('\n');
      s.append("stopped apps: ").append(os.broken());
      return s.toString();
   }
}
