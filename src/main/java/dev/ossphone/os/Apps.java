package dev.ossphone.os;

import dev.ossphone.os.apps.AirApp;
import dev.ossphone.os.apps.AppStoreApp;
import dev.ossphone.os.apps.BeatApp;
import dev.ossphone.os.apps.BrowserApp;
import dev.ossphone.os.apps.CalculatorApp;
import dev.ossphone.os.apps.CalendarApp;
import dev.ossphone.os.apps.CameraApp;
import dev.ossphone.os.apps.ChessApp;
import dev.ossphone.os.apps.ClockApp;
import dev.ossphone.os.apps.ConvertApp;
import dev.ossphone.os.apps.MapsApp;
import dev.ossphone.os.apps.MeTubeApp;
import dev.ossphone.os.apps.MessagesApp;
import dev.ossphone.os.apps.MusicApp;
import dev.ossphone.os.apps.NotesApp;
import dev.ossphone.os.apps.PhoneCallApp;
import dev.ossphone.os.apps.PhotosApp;
import dev.ossphone.os.apps.PoolApp;
import dev.ossphone.os.apps.RushApp;
import dev.ossphone.os.apps.SettingsApp;
import dev.ossphone.os.apps.SportsApp;
import dev.ossphone.os.apps.TikTokPhoneApp;
import dev.ossphone.os.apps.TranslateApp;
import dev.ossphone.os.apps.WeatherApp;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Every app of the phone, in the order in which a new phone has them. A new one needs a line here, its icon in
 * {@link dev.ossphone.os.icons} (one for each look) and its texts in the menus' languages; nothing else has a list of its own.
 */
public final class Apps {
   /** What an app is for: the library's groups, in their order. */
   public enum Group {
      TALK("Stay in Touch"), WATCH("Watch and Listen"), GAMES("Games"), DAILY("Every Day"), PHONE("The Phone");

      public final String title;

      Group(String title) {
         this.title = title;
      }
   }

   /**
    * @param place where it is in its group
    * @param about what the Store says of it, or null: it is always there and can not be removed
    * @param kind what the Store calls such apps
    */
   public record Info(String id, String name, Group group, int place, String about, String kind, Supplier<PhoneApp> maker) {
      public boolean optional() {
         return this.about != null;
      }
   }

   private static Info own(String id, String name, Group group, int place, Supplier<PhoneApp> maker) {
      return new Info(id, name, group, place, null, "", maker);
   }

   public static final List<Info> ALL = List.of(
      own("weather", "Weather", Group.DAILY, 8, WeatherApp::new),
      own("maps", "Maps", Group.DAILY, 9, MapsApp::new),
      own("clock", "Clock", Group.DAILY, 6, ClockApp::new),
      own("calendar", "Calendar", Group.DAILY, 7, CalendarApp::new),
      own("notes", "Notes", Group.DAILY, 3, NotesApp::new),
      own("calculator", "Calculator", Group.DAILY, 4, CalculatorApp::new),
      own("translate", "Translate", Group.DAILY, 5, TranslateApp::new),
      own("phone", "Phone", Group.TALK, 1, PhoneCallApp::new),
      own("contacts", "Contacts", Group.TALK, 2, () -> new PhoneCallApp(true)),
      own("messages", "Messages", Group.TALK, 3, MessagesApp::new),
      new Info("tiktok", "TokTok", Group.WATCH, 1, "Short videos, made for you", "Entertainment", TikTokPhoneApp::new),
      new Info("metube", "MeTube", Group.WATCH, 2, "Search and watch videos", "Entertainment", MeTubeApp::new),
      new Info("browser", "Browser", Group.WATCH, 4, "The web, right in your hand", "Utilities", BrowserApp::new),
      own("air", "Air", Group.TALK, 4, AirApp::new),
      new Info("music", "Music", Group.WATCH, 3, "Your songs, and a remote", "Music", MusicApp::new),
      new Info("rush", "Rush", Group.GAMES, 1, "Run the rails as yourself", "Games", RushApp::new),
      new Info("pool", "Cue Sports", Group.GAMES, 2, "Pool, snooker and billiards", "Games", PoolApp::new),
      new Info("chess", "Chess", Group.GAMES, 3, "Your move, or a friend's", "Games", ChessApp::new),
      new Info("sports", "Sports Hub", Group.GAMES, 4, "Bowling, archery, golf, tennis", "Games", SportsApp::new),
      new Info("niamania", "NiaMania", Group.GAMES, 5, "Hit the notes of your songs", "Games", BeatApp::new),
      new Info("brain", "Brain Box", Group.GAMES, 6, "Eight games for the head", "Games", dev.ossphone.brain.BrainApp::new),
      new Info("convert", "Converter", Group.DAILY, 10, "Every unit into every other", "Utilities", ConvertApp::new),
      new Info("atelier", "Atelier", Group.DAILY, 11, "Draw, with all that it takes", "Utilities", dev.ossphone.draw.DrawApp::new),
      new Info("recorder", "Recorder", Group.DAILY, 12, "Record, cut and send your voice", "Utilities", dev.ossphone.voice.RecorderApp::new),
      own("store", "Store", Group.PHONE, 1, AppStoreApp::new),
      own("camera", "Camera", Group.DAILY, 1, CameraApp::new),
      own("photos", "Photos", Group.DAILY, 2, PhotosApp::new),
      own("settings", "Settings", Group.PHONE, 2, SettingsApp::new)
   );

   private static final Set<String> GAMES = Set.copyOf(in(Group.GAMES));

   private Apps() {
   }

   /** Null if there is no such app. */
   public static Info of(String id) {
      return ALL.stream().filter(i -> i.id.equals(id)).findFirst().orElse(null);
   }

   public static boolean optional(String id) {
      Info i = of(id);
      return i != null && i.optional();
   }

   public static boolean game(String id) {
      return GAMES.contains(id);
   }

   static List<String> in(Group group) {
      return ALL.stream().filter(i -> i.group == group).sorted(Comparator.comparingInt(Info::place)).map(Info::id).collect(Collectors.toUnmodifiableList());
   }
}
