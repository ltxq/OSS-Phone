package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Keys;

import dev.ossphone.air.AirInbox;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Groups;
import dev.ossphone.comms.Presence;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Device;
import dev.ossphone.os.Emoji;
import dev.ossphone.os.EmojiPanel;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
import dev.ossphone.os.Motion;
import dev.ossphone.os.Spring;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import dev.ossphone.tiktok.TikTokApp;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/**
 * Messages: chats with contacts. A message is saved on this computer first and goes out as soon as both players are
 * online (the other side's game sends back a receipt: Waiting, Sent, Delivered).
 */
public final class MessagesApp implements PhoneApp {
   private static final Color THEIRS = Ui.shade(0xFFE9E9EB, 0xFF2C2C2E);
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Lang.Dates DAY = new Lang.Dates("d MMM");
   private static final float ROW = 88.0F;
   private static final float BAR_LOW = 962.0F;
   private static final String[] MARKS = {"❤️", "👍", "👎", "😂", "😮", "😢", "🔥"};
   private static final float BUBBLE_MAX = PhoneOS.W * 0.7F;
   private static volatile UUID pending;
   private static volatile String pendingDraft = "";

   private final Hits hits = new Hits();
   private UUID thread;
   private static volatile UUID reading;

   /** The chats as the inbox of TokTok, or an app of their own. */
   private final boolean inbox;
   private final Color accent;
   private final Runnable leave;

   public MessagesApp() {
      this(null);
   }

   /** {@code leave}: goes back from the inbox to the clips; null for the app Messages. */
   MessagesApp(Runnable leave) {
      this.leave = leave;
      this.inbox = leave != null;
      this.accent = this.inbox ? Ui.PINK : Ui.BLUE;
   }

   /** This chat is on the screen now, in Messages or in the inbox. */
   public static boolean looksAt(PhoneOS os, UUID with) {
      return with.equals(reading) && (os.showing("messages") || os.showing("tiktok") && TikTokPhoneApp.inboxOpen());
   }

   private boolean picking;
   private final TextEdit draft = new TextEdit("", 2000);
   private float scrollY;
   /** Choosing a photo to send: the newest ones; null while not choosing. */
   private List<Path> choosing;
   private float chooseY;
   /** The message whose photo fills the screen. */
   private String viewing;
   private volatile String note;
   /** Where the bar to write in is: higher up while the emoji are open. */
   private float bar = BAR_LOW;
   private final EmojiPanel emoji = new EmojiPanel();
   private boolean emojiOpen;
   private float mouseX;
   private float pressX;
   private float mouseY;
   private final Map<Path, BufferedImage> pictures = new ConcurrentHashMap<>();
   private final Set<Path> asked = ConcurrentHashMap.newKeySet();
   private volatile int loaded;
   private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "ossphone-chat-photos");
      t.setDaemon(true);
      return t;
   });

   private static Comms comms() {
      return Comms.get();
   }

   /** Opens this chat the next time the app shows (from Phone ▸ contact ▸ Message). */
   public static void openThread(UUID id) {
      openThread(id, "");
   }

   /** The same, with something already written. */
   public static void openThread(UUID id, String draft) {
      pendingDraft = draft;
      pending = id;
   }

   @Override
   public void opened(PhoneOS os) {
      UUID p = pending;
      if (p != null) {
         pending = null;
         this.enter(p);
         this.draft.set(pendingDraft);
      }
   }

   @Override
   public void rest() {
      this.pictures.clear();
      this.asked.clear();
   }

   @Override
   public void closed() {
      if (this.thread != null) {
         comms().typing(this.thread, false);
      }

      comms().dropNote();
      comms().stopNote();
   }

   /** What the next message answers, and how far its strip above the bar has come up. */
   private CommsStore.Quote answers;
   private CommsStore.Quote strip;
   private final Spring stripUp = new Spring(0.32F, 0.8F, 0.002F);
   private long stripAt;
   private static final float STRIP = 58.0F;
   /** New messages come in with a move of their own. */
   private final Motion.Came came = new Motion.Came(Motion.COME);
   /** The message that is looked for, and the one that was found, which lights up. */
   private String seek;
   private String found;
   private long foundAt;
   private static final double GLOW = 1.1;
   private boolean dots;
   private long lookedAt;

   /** Where the messages end. */
   private float floor() {
      return this.bar - STRIP * Math.max(0.0F, Math.min(1.1F, this.stripUp.x));
   }

   private void answer(CommsStore.Quote to) {
      this.answers = to;
      if (to != null) {
         this.strip = to;
      }

      this.stripUp.target = to == null ? 0.0F : 1.0F;
      this.stripAt = System.nanoTime();
      this.hits.bump();
   }

   /** Something was written or taken away. */
   private void wrote() {
      if (this.thread != null) {
         comms().typing(this.thread, !this.draft.text().isBlank());
      }
   }

   private void leaveChat() {
      if (this.thread != null) {
         comms().typing(this.thread, false);
      }

      comms().dropNote();
      comms().stopNote();
      this.thread = null;
   }

   private void enter(UUID id) {
      if (this.thread != null) {
         comms().typing(this.thread, false);
      }

      this.answers = null;
      this.strip = null;
      this.stripUp.snap(0.0F);
      this.came.clear();
      this.seek = null;
      this.found = null;
      this.thread = id;
      this.picking = false;
      this.scrollY = 0;
      this.draft.set("");
      this.choosing = null;
      this.viewing = null;
      this.note = null;
      this.emojiOpen = false;
      this.pictures.clear();
      this.asked.clear();
      this.lookedAt = 0L;
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      this.marks.clear();
      this.panelShown = false;
      this.dots = false;
      this.mouseX = mx;
      this.mouseY = my;
      reading = this.thread;
      this.bar = this.emojiOpen ? PhoneOS.HOME_BAR_ZONE - EmojiPanel.HEIGHT - 72.0F : BAR_LOW;
      UUID p = this.inbox ? null : pending;
      if (p != null) {
         pending = null;
         this.enter(p);
         this.draft.set(pendingDraft);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      CommsStore store = comms().store();
      if (store == null) {
         this.title(g, os);
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "Join a world once to turn messages on.", PhoneOS.W * 0.5F, 480.0F);
         return;
      }

      if (this.thread != null && this.viewing != null) {
         this.viewer(g, os, store);
      } else if (this.thread != null) {
         if (looksAt(os, this.thread)) {
            dev.ossphone.os.Badges.seen("messages", this.thread);
         }

         this.chat(g, os, store);
         if (this.choosing != null) {
            this.chooser(g, os);
         }
      } else if (this.picking) {
         this.picker(g, os, store);
      } else {
         this.list(g, os, store);
      }
   }

   /** The time of today, or the day. */
   static String when(long millis) {
      var t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
      return t.toLocalDate().equals(LocalDate.now()) ? t.format(TIME) : DAY.format(t);
   }

   // ------------------------------------------------------------ list

   private void title(Graphics2D g, PhoneOS os) {
      Ui.largeTitle(g, os, this.inbox ? "Inbox" : "Messages", 162.0F, Ui.LABEL);
      if (this.inbox) {
         Ui.back(g, os, "For You", this.accent);
         this.hits.add(0, 66, 220, 58, this.leave);
      }
   }

   private void list(Graphics2D g, PhoneOS os, CommsStore store) {
      List<UUID> threads = store.threads();
      Groups groups = comms().groups();
      if (groups != null && !this.inbox) {
         // A group that nobody has written in yet is there, too.
         List<UUID> silent = new ArrayList<>();
         for (Groups.Group one : groups.all()) {
            if (one.joined) {
               UUID room = comms().groupRoom(one);
               if (!threads.contains(room)) {
                  silent.add(room);
               }
            }
         }

         threads = new ArrayList<>(threads);
         threads.addAll(silent);
      }

      dev.ossphone.os.Badges.keep("messages", threads);
      comms().showing(threads.stream().filter(t -> store.group(t) == null).toList());
      float y = 220.0F - this.scrollY;
      int asked = this.inbox ? 0 : comms().groupInvitations();
      if (asked > 0) {
         if (y + ROW > 220) {
            g.setColor(Ui.SOFT_BLUE);
            g.fill(Ui.round(Ui.MARGIN - 6, y + 8, PhoneOS.W - Ui.MARGIN * 2 + 12, ROW - 16, 18));
            Icons.PERSON.draw(g, Ui.MARGIN + 26, y + ROW / 2, 28, this.accent);
            Font af = os.fonts.semibold(19.0F);
            Ui.text(g, af, Ui.LABEL, Ui.fit(g, af, asked == 1 ? Lang.t("You are asked into a group") : Lang.f("You are asked into {} groups", asked), PhoneOS.W - 160), Ui.MARGIN + 60, y + ROW / 2 + 7);
            Icons.CHEVRON_RIGHT.draw(g, PhoneOS.W - Ui.MARGIN - 10, y + ROW / 2, 18, Ui.SECONDARY);
            this.hits.add(0, Math.max(y, 220), PhoneOS.W, ROW, () -> PhoneCallApp.openGroup(os, null, false));
         }

         y += ROW;
      }

      for (UUID id : threads) {
         if (y > 960) {
            break;
         }

         if (y + ROW > 220) {
            List<CommsStore.Message> msgs = store.messages(id);
            CommsStore.Message last = msgs.isEmpty() ? null : msgs.get(msgs.size() - 1);
            String name = store.name(id);
            String group = store.group(id);
            if (group != null) {
               GroupsPage.face(g, Ui.MARGIN + 30, y + ROW / 2, 28, group);
            } else {
               PhoneCallApp.avatar(g, os, name, Ui.MARGIN + 30, y + ROW / 2, 28, id);
            }

            if (dev.ossphone.os.Badges.of("messages", id) > 0) {
               g.setColor(this.accent);
               g.fill(new java.awt.geom.Ellipse2D.Float(5.0F, y + ROW / 2 - 6.0F, 12.0F, 12.0F));
            }

            Font nf = os.fonts.thaiBold(21.0F);
            Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, name, PhoneOS.W - 220), Ui.MARGIN + 72, y + 36);
            if (last != null) {
               Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, when(last.at), PhoneOS.W - Ui.MARGIN, y + 36);
            }

            Font pf = os.fonts.thai(18.0F);
            boolean writes = !comms().writing(id).isEmpty();
            this.dots |= writes;
            String preview = writes ? Lang.t("Writing\u2026") : last == null ? Lang.t("No messages yet") : (last.mine ? Lang.f("You: {}", "") : last.from != null ? comms().groups().name(UUID.fromString(last.from)) + ": " : "")
               + (ClipCard.only(last) != null ? Lang.t("Sent a clip") : last.text).replace('\n', ' ');
            Ui.text(g, pf, writes ? this.accent : Ui.SECONDARY, Ui.fit(g, pf, preview, PhoneOS.W - Ui.MARGIN * 2 - 80), Ui.MARGIN + 72, y + 64);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 72, (int)(y + ROW - 1), PhoneOS.W, 1);
            this.hits.add(0, Math.max(y, 220), PhoneOS.W, ROW, () -> this.enter(id));
            this.hits.hold(0, Math.max(y, 220), PhoneOS.W, ROW, () -> this.anyMenu(os, store, id));
         }

         y += ROW;
      }

      if (threads.isEmpty() && asked == 0) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Messages", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pencil to start a chat.", PhoneOS.W * 0.5F, 502.0F);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, 210);
      this.title(g, os);
      PhoneCallApp.netLine(g, os, Ui.MARGIN + 2, 200.0F);
      Icons.COMPOSE.draw(g, PhoneOS.W - 44.0F, 100.0F, 30.0F, this.accent);
      this.hits.add(PhoneOS.W - 90.0F, 66.0F, 90.0F, 64.0F, () -> {
         this.picking = true;
         this.scrollY = 0;
      });
   }

   private static String says(Presence.State s) {
      return switch (s) {
         case ONLINE -> "Online";
         case OFFLINE -> "Offline";
         case UNKNOWN -> "";
      };
   }

   private static Color color(Presence.State s) {
      return s == Presence.State.ONLINE ? Ui.GREEN : Ui.SECONDARY;
   }

   private void picker(Graphics2D g, PhoneOS os, CommsStore store) {
      Ui.back(g, os, this.inbox ? "Inbox" : "Messages", this.accent);
      this.hits.add(0, 66, 220, 58, () -> this.picking = false);
      Ui.largeTitle(g, os, "New Message", 170.0F, Ui.LABEL);
      float y = 200;
      List<CommsStore.Contact> all = store.friends();
      if (!this.inbox) {
         g.setColor(Ui.BUTTON);
         g.fill(new Ellipse2D.Float(Ui.MARGIN + 2, y + 10, 44, 44));
         Icons.BUBBLE.draw(g, Ui.MARGIN + 24, y + 32, 22.0F, this.accent);
         Ui.text(g, os.fonts.regular(22.0F), this.accent, "New Group", Ui.MARGIN + 60, y + 40);
         this.hits.add(0, y, PhoneOS.W, 64, () -> {
            this.picking = false;
            PhoneCallApp.openGroup(os, null, true);
         });
         y += 64;
      }

      comms().showing(all.stream().map(c -> UUID.fromString(c.uuid)).toList());
      for (CommsStore.Contact c : all) {
         UUID id = UUID.fromString(c.uuid);
         PhoneCallApp.avatar(g, os, c.shown(), Ui.MARGIN + 24, y + 32, 22, id);
         Ui.text(g, os.fonts.thai(22.0F), Ui.LABEL, Ui.fit(g, os.fonts.thai(22.0F), c.shown(), PhoneOS.W - 210), Ui.MARGIN + 60, y + 40);
         Presence.State there = comms().presence(id);
         Ui.right(g, os.fonts.regular(17.0F), color(there), says(there), PhoneOS.W - Ui.MARGIN, y + 39);
         this.hits.add(0, y, PhoneOS.W, 64, () -> this.enter(id));
         y += 64;
         if (y > 940) {
            break;
         }
      }

      if (y <= 940) {
         g.setColor(Ui.BUTTON);
         g.fill(new Ellipse2D.Float(Ui.MARGIN + 2, y + 10, 44, 44));
         Icons.PLUS.draw(g, Ui.MARGIN + 24, y + 32, 20.0F, this.accent);
         Ui.text(g, os.fonts.regular(22.0F), this.accent, "Add a friend", Ui.MARGIN + 60, y + 40);
         this.hits.add(0, y, PhoneOS.W, 64, () -> os.openApp("contacts"));
      }
   }

   // ------------------------------------------------------------ one chat

   /** The end of a text, as much as fits. */
   public static String tail(Graphics2D g, Font f, String text, float max) {
      if (Ui.width(g, f, text) <= max) {
         return text;
      }

      List<String> letters = Emoji.letters(text);
      String out = "";
      for (int i = letters.size() - 1; i >= 0; i--) {
         String more = letters.get(i) + out;
         if (Ui.width(g, f, more) > max) {
            break;
         }

         out = more;
      }

      return out;
   }

   /** Without its last letter: a whole emoji, but of a Thai letter only the vowel or tone on it. */
   public static String shorter(String text) {
      if (text.isEmpty()) {
         return text;
      }

      List<String> letters = Emoji.letters(text);
      String last = letters.get(letters.size() - 1);
      return text.substring(0, Emoji.is(last) ? text.length() - last.length() : text.offsetByCodePoints(text.length(), -1));
   }

   private static String status(int s) {
      return switch (s) {
         case CommsStore.PENDING -> "Waiting — sends when both are online";
         case CommsStore.SENT -> "Sent";
         default -> "Delivered";
      };
   }

   /** The picture once it is read (no larger than side), or null until then. */
   private BufferedImage picture(Path file, int side) {
      BufferedImage img = this.pictures.get(file);
      if (img == null && this.asked.add(file)) {
         LOADER.submit(() -> {
            BufferedImage t = side > 0 ? null : CameraApp.thumbnail(file);
            if (side > 0) {
               try {
                  t = Pictures.fit(ImageIO.read(file.toFile()), side);
               } catch (Exception | OutOfMemoryError e) {
                  Comms.LOGGER.debug("OSS Phone: could not show {}", file, e);
               }
            }

            if (t != null) {
               this.pictures.put(file, t);
            }

            this.loaded++;
         });
      }

      return img;
   }

   private static float[] photoSize(CommsStore.Photo p) {
      if (p.secs > 0) {
         return new float[]{306.0F, 66.0F};
      }

      float k = Math.min(300.0F / p.w, 340.0F / p.h);
      return new float[]{Math.max(90.0F, p.w * k), Math.max(70.0F, p.h * k)};
   }

   private static String time(float secs) {
      int s = (int)secs;
      return s / 60 + ":" + String.format("%02d", s % 60);
   }

   private static void wave(Graphics2D g, String wave, float x, float cy, float w, float part, Color done, Color rest) {
      int n = Math.max(1, wave.length());
      float step = w / n;
      for (int i = 0; i < n; i++) {
         float v = i < wave.length() ? Character.digit(wave.charAt(i), 16) / 15.0F : 0.0F;
         float h = 4.0F + v * 28.0F;
         g.setColor((i + 0.5F) / n <= part ? done : rest);
         g.fill(Ui.round(x + i * step, cy - h * 0.5F, Math.max(2.0F, step * 0.6F), h, 3.0F));
      }
   }

   private void voice(Graphics2D g, PhoneOS os, CommsStore.Message m, float x, float y, float w, float h) {
      Color ink = m.mine ? Color.WHITE : this.accent;
      g.setColor(m.mine ? (m.status == CommsStore.PENDING ? Ui.alpha(this.accent, 140) : this.accent) : THEIRS);
      g.fill(Ui.round(x, y, w, h, 24));
      float cy = y + h * 0.5F;
      boolean on = comms().notePlaying(m.id);
      float played = comms().notePlayed(m.id);
      g.setColor(ink);
      g.fill(new Ellipse2D.Float(x + 12, cy - 20, 40, 40));
      g.setColor(m.mine ? this.accent : Color.WHITE);
      if (!m.photo.here) {
         float part = comms().photoPart(this.thread, m);
         Ui.center(g, os.fonts.semibold(13.0F), g.getColor(), m.photo.broken ? "!" : (int)(Math.max(0.0F, part) * 100) + "%", x + 32, cy + 5);
      } else if (on) {
         g.fill(Ui.round(x + 24, cy - 9, 6, 18, 2));
         g.fill(Ui.round(x + 34, cy - 9, 6, 18, 2));
      } else {
         java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
         p.moveTo(x + 26, cy - 10);
         p.lineTo(x + 43, cy);
         p.lineTo(x + 26, cy + 10);
         p.closePath();
         g.fill(p);
      }

      Color rest = m.mine ? new Color(255, 255, 255, 120) : Ui.TERTIARY;
      wave(g, m.photo.wave == null ? "" : m.photo.wave, x + 64, cy, w - 64 - 58, played / m.photo.secs, ink, played > 0 ? rest : (m.mine ? new Color(255, 255, 255, 220) : new Color(0, 0, 0, 110)));
      Ui.right(g, os.fonts.regular(15.0F), m.mine ? Color.WHITE : Ui.SECONDARY, time(played > 0 ? played : m.photo.secs), x + w - 14, cy + 5);
      float top = Math.max(y, 151);
      float end = Math.min(y + h, this.floor());
      if (m.photo.here && end > top) {
         UUID with = this.thread;
         this.hits.add(x, top, w, end - top, () -> comms().playNote(with, m));
      }
   }

   private void photo(Graphics2D g, PhoneOS os, CommsStore store, CommsStore.Message m, float x, float y, float w, float h) {
      if (m.photo.secs > 0) {
         this.voice(g, os, m, x, y, w, h);
         return;
      }

      BufferedImage img = m.photo.here ? this.picture(store.photoFile(this.thread, m.id), 760) : null;
      java.awt.Shape frame = Ui.round(x, y, w, h, 20);
      g.setColor(THEIRS);
      g.fill(frame);
      if (img != null) {
         java.awt.Shape clip = g.getClip();
         g.clip(frame);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, (int)x, (int)y, (int)Math.ceil(w), (int)Math.ceil(h), null);
         g.setClip(clip);
      }

      float part = comms().photoPart(this.thread, m);
      String say = m.photo.broken ? "Didn't arrive" : (!m.photo.here ? (part > 0 ? (int)(part * 100) + "%" : "Loading...")
         : (m.mine && m.status == CommsStore.SENT && part >= 0 ? (int)(part * 100) + "%" : null));
      if (say != null) {
         Font f = os.fonts.semibold(16.0F);
         float tw = Ui.width(g, f, say) + 24;
         g.setColor(new Color(0, 0, 0, 130));
         g.fill(Ui.round(x + (w - tw) / 2, y + h / 2 - 16, tw, 32, 16));
         Ui.center(g, f, Color.WHITE, say, x + w / 2, y + h / 2 + 6);
      }

      float top = Math.max(y, 151);
      float end = Math.min(y + h, this.floor());
      if (img != null && end > top) {
         this.hits.add(x, top, w, end - top, () -> {
            this.note = null;
            this.viewing = m.id;
         });
      }
   }

   private void viewer(Graphics2D g, PhoneOS os, CommsStore store) {
      Path file = store.photoFile(this.thread, this.viewing);
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      BufferedImage img = this.picture(file, 760);
      if (img != null) {
         float k = Math.min((float)PhoneOS.W / img.getWidth(), 760.0F / img.getHeight());
         float w = img.getWidth() * k;
         float h = img.getHeight() * k;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, (int)((PhoneOS.W - w) / 2), (int)(546 - h / 2), (int)w, (int)h, null);
      }

      Icons.CHEVRON_LEFT.draw(g, 34.0F, 100.0F, 28.0F, Color.WHITE);
      this.hits.add(0, 66, 110, 70, () -> {
         this.viewing = null;
         this.note = null;
      });
      float bw = 230.0F;
      float bx = (PhoneOS.W - bw) / 2;
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(Ui.round(bx, 960, bw, 48, 24));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, this.note != null ? this.note : "Save to Photos", PhoneOS.W / 2.0F, 991);
      if (this.note == null) {
         this.hits.add(bx, 960, bw, 48, () -> {
            this.keep(file);
         });
      }
   }

   // ------------------------------------------------------------ emoji on a message

   /** What both put on a message, over its lower corner. */
   private void marked(Graphics2D g, PhoneOS os, CommsStore.Message m, float bx, float by, float bw, float bh) {
      String both = m.marks != null ? together(m.marks) : (m.theirMark == null ? "" : m.theirMark) + (m.myMark == null || m.myMark.equals(m.theirMark) ? "" : m.myMark);
      if (both.isEmpty()) {
         return;
      }

      Font f = os.fonts.regular(18.0F);
      float w = Ui.width(g, f, both) + 16;
      float x = m.mine ? bx + 10 : bx + bw - w - 10;
      float y = by + bh - 12;
      g.setColor(Ui.PAGE);
      g.fill(Ui.round(x - 2, y - 2, w + 4, 34, 17));
      g.setColor(m.myMark != null ? Ui.SOFT_BLUE : THEIRS);
      g.fill(Ui.round(x, y, w, 30, 15));
      Ui.text(g, f, Ui.LABEL, both, x + 8, y + 21);
   }

   /** The emoji of a whole group: each once, and how many there are if somebody put the same. */
   private static String together(Map<String, CommsStore.Mark> marks) {
      List<String> all = marks.values().stream().map(k -> k.e).filter(e -> !e.isEmpty()).toList();
      List<String> once = all.stream().distinct().toList();
      return String.join("", once) + (once.size() < all.size() ? " " + all.size() : "");
   }

   /** What can be done with a message. */
   private Menu messageMenu(PhoneOS os, CommsStore.Message m) {
      UUID with = this.thread;
      Menu menu = new Menu().faces(MARKS, m.myMark, e -> comms().mark(with, m, e));
      menu.add(m.photo == null, "Copy", Icons.COPY, () -> Device.get().copy(m.text));
      menu.add(comms().canWrite(with), "Reply", Icons.REPLY, () -> this.answer(CommsStore.Quote.to(m)));
      if (m.photo != null && m.photo.secs == 0 && m.photo.here) {
         menu.add("Save to Photos", Icons.PHOTO, () -> this.keep(comms().store().photoFile(with, m.id)));
      }

      return menu.red(m.mine && m.status == CommsStore.PENDING ? "Don't Send" : "Delete for Me", Icons.TRASH, () -> {
         comms().stopNote();
         if (m.status == CommsStore.PENDING) {
            comms().dropFromGroup(m);
         }

         os.undo("Message deleted", comms().store().delete(with, m));
      });
   }

   private Menu anyMenu(PhoneOS os, CommsStore store, UUID id) {
      return store.group(id) != null ? this.groupMenu(os, store, id) : this.chatMenu(os, store, id);
   }

   private Menu groupMenu(PhoneOS os, CommsStore store, UUID id) {
      Groups.Group one = comms().groupIn(id);
      Menu menu = new Menu();
      if (one != null) {
         menu.add("Call Group", Icons.HANDSET, () -> comms().callGroup(one.id));
         menu.add("People", Icons.PERSON, () -> PhoneCallApp.openGroup(os, one.id, false));
      }

      String name = store.name(id);
      return menu.red("Delete Chat", Icons.TRASH, () -> {
         this.leaveChat();
         os.undo(Lang.f("Chat with {} deleted", name), store.delete(id, null));
      });
   }

   private Menu chatMenu(PhoneOS os, CommsStore store, UUID id) {
      String name = store.name(id);
      Menu menu = new Menu().add("Call", Icons.HANDSET, () -> comms().call(id)).add("Video", Icons.VIDEO, () -> comms().call(id, true));
      menu.add("Change Name", Icons.LETTERS, () -> PhoneCallApp.rename(os, store, id));
      menu.add(store.blocked(id) ? "Unblock" : "Block", Icons.BLOCK, () -> PhoneCallApp.block(os, store, id));
      return menu.red("Delete Chat", Icons.TRASH, () -> {
         comms().stopNote();
         this.thread = null;
         os.undo(Lang.f("Chat with {} deleted", name), store.delete(id, null));
      });
   }

   private void keep(Path file) {
      this.note = "Saving...";
      LOADER.submit(() -> {
         try {
            this.note = AirInbox.savePhoto(Files.readAllBytes(file), "chat_") != null ? "Saved" : "Could not save";
         } catch (Exception e) {
            this.note = "Could not save";
         }

         this.loaded++;
      });
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.viewing != null || this.choosing != null ? null : this.hits.menu(x, y);
   }

   /** Where the mouse makes a face show beside a message: left, top, right, bottom. */
   private final List<float[]> marks = new java.util.ArrayList<>();

   @Override
   public int hover(float mx, float my) {
      int h = this.choosing != null ? this.emoji.hover(mx, my) : 0;
      for (int i = 0; i < this.marks.size(); i++) {
         float[] m = this.marks.get(i);
         if (mx >= m[0] && my >= m[1] && mx <= m[2] && my <= m[3]) {
            h = h * 31 + i + 1;
         }
      }

      return h * 8191 + (this.panelShown ? this.emoji.hover(mx, my) : 0);
   }

   private boolean panelShown;

   /** A small face beside the message under the mouse. */
   private void offerMark(Graphics2D g, PhoneOS os, CommsStore.Message m, float bx, float by, float bw, float bh) {
      float end = Math.min(by + bh, this.floor());
      float menuTop = Math.max(by, 151);
      if (end > menuTop) {
         this.hits.hold(bx, menuTop, bw, end - menuTop, () -> this.messageMenu(os, m));
      }

      if (this.choosing != null) {
         return;
      }

      float cx = m.mine ? bx - 24 : bx + bw + 24;
      boolean may = comms().canWrite(this.thread);
      float rx = may ? m.mine ? cx - 36 : cx + 36 : cx;
      this.marks.add(new float[]{Math.min(bx, Math.min(cx, rx) - 20), Math.max(by, 151), Math.max(bx + bw, Math.max(cx, rx) + 20), end});
      if (this.mouseY < Math.max(by, 151) || this.mouseY > end) {
         return;
      }

      if (this.mouseX < Math.min(bx, Math.min(cx, rx) - 20) || this.mouseX > Math.max(bx + bw, Math.max(cx, rx) + 20)) {
         return;
      }

      float cy = Math.max(170, Math.min(this.floor() - 20, by + bh / 2));
      face(g, cx, cy, 13.0F, Ui.GRAY);
      this.hits.add(cx - 20, cy - 20, 40, 40, () -> os.show(this.messageMenu(os, m), cx, cy - 40));
      if (may && rx > 14.0F && rx < PhoneOS.W - 14.0F) {
         Icons.REPLY.draw(g, rx, cy, 25.0F, Ui.GRAY);
         this.hits.add(rx - 17, cy - 20, 34, 40, () -> this.answer(CommsStore.Quote.to(m)));
      }
   }

   private static void face(Graphics2D g, float cx, float cy, float r, Color c) {
      g.setColor(c);
      g.setStroke(new java.awt.BasicStroke(r * 0.17F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      g.fill(new Ellipse2D.Float(cx - r * 0.48F, cy - r * 0.42F, r * 0.28F, r * 0.34F));
      g.fill(new Ellipse2D.Float(cx + r * 0.2F, cy - r * 0.42F, r * 0.28F, r * 0.34F));
      g.draw(new java.awt.geom.Arc2D.Float(cx - r * 0.55F, cy - r * 0.5F, r * 1.1F, r * 1.1F, 200, 140, java.awt.geom.Arc2D.OPEN));
   }

   // ------------------------------------------------------------ choosing a photo

   private void chooser(Graphics2D g, PhoneOS os) {
      // Nothing behind the sheet can be clicked.
      this.hits.clear();
      this.hits.add(0, 0, PhoneOS.W, PhoneOS.H, () -> this.choosing = null);
      g.setColor(new Color(0, 0, 0, 90));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float top = 400.0F;
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0, top, PhoneOS.W, PhoneOS.H - top + 40, 30));
      this.hits.add(0, top, PhoneOS.W, PhoneOS.H - top, () -> {
      });
      Ui.text(g, os.fonts.bold(26.0F), Ui.LABEL, "Send a photo", Ui.MARGIN, top + 52);
      Ui.right(g, os.fonts.semibold(20.0F), this.accent, "Cancel", PhoneOS.W - Ui.MARGIN, top + 50);
      this.hits.add(PhoneOS.W - 120, top, 120, 74, () -> this.choosing = null);
      float listTop = top + 78;
      float listEnd = PhoneOS.HOME_BAR_ZONE - 10.0F;
      float cell = (PhoneOS.W - 6.0F) / 3.0F;
      float all = (this.choosing.size() + 3) / 3 * (cell + 3);
      this.chooseY = Math.max(0, Math.min(this.chooseY, all - (listEnd - listTop)));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0, listTop, PhoneOS.W, listEnd - listTop));
      for (int i = 0; i <= this.choosing.size(); i++) {
         float x = i % 3 * (cell + 3);
         float y = listTop - this.chooseY + i / 3 * (cell + 3);
         if (y > listEnd || y + cell < listTop) {
            continue;
         }

         Path file = i == 0 ? null : this.choosing.get(i - 1);
         if (file == null) {
            AirApp.fromComputer(g, os, x, y, cell);
         } else {
            BufferedImage t = this.picture(file, 0);
            g.setColor(THEIRS);
            g.fillRect((int)x, (int)y, (int)Math.ceil(cell), (int)Math.ceil(cell));
            if (t != null) {
               g.drawImage(t, (int)x, (int)y, (int)Math.ceil(cell), (int)Math.ceil(cell), null);
            }
         }

         float hitY = Math.max(y, listTop);
         UUID to = this.thread;
         this.hits.add(x, hitY, cell, Math.min(y + cell, listEnd) - hitY, () -> {
            this.choosing = null;
            if (file != null) {
               this.sendPhoto(to, file);
            } else {
               PhotoRoll.bring(added -> {
                  if (added.isEmpty()) {
                     this.failed();
                  }

                  added.forEach(f -> this.sendPhoto(to, f));
               });
            }
         });
      }

      g.setClip(clip);
   }

   private void sendPhoto(UUID to, Path file) {
      this.note = null;
      this.scrollY = 0;
      comms().sendPhoto(to, file, this::failed);
   }

   private void failed() {
      this.note = "Could not read that picture";
      this.loaded++;
   }

   private void watch(PhoneOS os, String link, float x, float y, float w, float h) {
      float top = Math.max(y, 151);
      float end = Math.min(y + h, this.floor());
      if (end > top) {
         this.hits.add(x, top, w, end - top, () -> this.note = TikTokPhoneApp.watch(os, link) ? null : "Get TokTok in the Store to watch it");
      }
   }

   private static final float QUOTED = 50.0F;
   private static final float NAMED = 20.0F;

   /** Everybody in a group has a color of their own. */
   private static Color colorOf(String uuid) {
      return Color.getHSBColor(Math.floorMod(uuid.hashCode() * 47, 360) / 360.0F, 0.62F, Ui.dark() ? 0.92F : 0.66F);
   }

   private static String nameIn(CommsStore store, UUID chat, CommsStore.Quote q) {
      return q.mine ? Lang.t("You") : q.by == null ? store.name(chat) : comms().groups().name(UUID.fromString(q.by));
   }

   /** What a message answers, at the top of its bubble. */
   private void quoted(Graphics2D g, PhoneOS os, CommsStore store, CommsStore.Message m, float x, float y, float w) {
      Color ink = m.mine ? Color.WHITE : this.accent;
      g.setColor(m.mine ? new Color(255, 255, 255, 46) : Ui.FILL);
      g.fill(Ui.round(x, y, w, QUOTED - 6, 10));
      g.setColor(ink);
      g.fill(Ui.round(x + 6, y + 7, 3, QUOTED - 20, 1.5F));
      Font nf = os.fonts.thaiBold(14.0F);
      Font tf = os.fonts.thai(15.0F);
      Ui.text(g, nf, ink, Ui.fit(g, nf, nameIn(store, this.thread, m.re), w - 24), x + 16, y + 18);
      Ui.text(g, tf, m.mine ? new Color(255, 255, 255, 215) : Ui.SECONDARY, Ui.fit(g, tf, m.re.text, w - 24), x + 16, y + 37);
      float top = Math.max(y, 151);
      float end = Math.min(y + QUOTED, this.floor());
      if (end > top) {
         String to = m.re.id;
         this.hits.add(x, top, w, end - top, () -> this.seek = to);
      }
   }

   /** Three dots that rise one after the other: somebody writes. */
   private void writing(Graphics2D g, PhoneOS os, List<UUID> who, boolean group, float y) {
      this.dots = true;
      float x = Ui.MARGIN;
      if (group) {
         PhoneCallApp.avatar(g, os, comms().groups().name(who.get(0)), x + 15, y - 21, 15, who.get(0));
         x += 38;
      }

      float w = 74.0F;
      g.setColor(THEIRS);
      g.fill(Ui.round(x, y - 42, w, 42, 20));
      double t = System.nanoTime() / 1.0E9;
      for (int i = 0; i < 3; i++) {
         // Each follows the one before; a dot is stretched as it rises and flat as it comes down.
         double p = (t * 1.05 - i * 0.16) % 1.0;
         double up = p < 0.5 ? Math.sin(p * 2.0 * Math.PI) : 0.0;
         double lift = Math.max(0.0, up) * 8.0;
         float tall = (float)(1.0 + (up > 0.0 ? 0.16 * Math.cos(p * 4.0 * Math.PI) : 0.0));
         float r = 4.8F;
         g.setColor(Ui.alpha(Ui.GRAY, (int)(150 + 100 * Math.max(0.0, up))));
         g.fill(new Ellipse2D.Float(x + 20 + i * 17 - r / tall, (float)(y - 21 - lift - r * tall), r * 2 / tall, r * 2 * tall));
      }

      if (who.size() > 1) {
         Ui.text(g, os.fonts.regular(14.0F), Ui.SECONDARY, "+" + (who.size() - 1), x + w + 8, y - 15);
      }
   }

   /** What is being answered, above the bar to write in. */
   private void strip(Graphics2D g, PhoneOS os, CommsStore store) {
      long now = System.nanoTime();
      if (!this.stripUp.settled()) {
         this.stripUp.step(Math.min(0.05F, (now - this.stripAt) / 1.0E9F));
      }

      this.stripAt = now;
      if (this.strip == null || this.stripUp.x <= 0.001F) {
         return;
      }

      float top = this.floor();
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0, top, PhoneOS.W, this.bar - top + 1));
      g.setColor(Ui.BAR);
      g.fill(new java.awt.geom.Rectangle2D.Float(0, top, PhoneOS.W, STRIP + 10));
      g.setColor(Ui.SEPARATOR);
      g.fill(new java.awt.geom.Rectangle2D.Float(0, top, PhoneOS.W, 1));
      Icons.REPLY.draw(g, Ui.MARGIN + 14, top + 30, 26, this.accent);
      g.setColor(this.accent);
      g.fill(Ui.round(Ui.MARGIN + 40, top + 11, 3, 38, 1.5F));
      Font nf = os.fonts.thaiBold(16.0F);
      Font tf = os.fonts.thai(16.0F);
      float w = PhoneOS.W - Ui.MARGIN * 2 - 100;
      Ui.text(g, nf, this.accent, Ui.fit(g, nf, Lang.f("Reply to {}", nameIn(store, this.thread, this.strip)), w), Ui.MARGIN + 52, top + 26);
      Ui.text(g, tf, Ui.SECONDARY, Ui.fit(g, tf, this.strip.text, w), Ui.MARGIN + 52, top + 47);
      float cx = PhoneOS.W - Ui.MARGIN - 16;
      g.setColor(Ui.BUTTON);
      g.fill(new Ellipse2D.Float(cx - 14, top + 16, 28, 28));
      g.setColor(Ui.GRAY);
      g.setStroke(new java.awt.BasicStroke(2.6F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(cx - 5, top + 25, cx + 5, top + 35));
      g.draw(new java.awt.geom.Line2D.Float(cx - 5, top + 35, cx + 5, top + 25));
      g.setClip(clip);
      if (this.answers != null) {
         this.hits.add(cx - 30, top, 60, STRIP, () -> this.answer(null));
      }
   }

   private void chat(Graphics2D g, PhoneOS os, CommsStore store) {
      UUID id = this.thread;
      boolean grouped = store.group(id) != null;
      Groups.Group one = comms().groupIn(id);
      if (one != null) {
         comms().groupRoom(one);
      }

      if (System.currentTimeMillis() - this.lookedAt > 20_000L) {
         this.lookedAt = System.currentTimeMillis();
         comms().lookAt(id);
      }

      List<CommsStore.Message> msgs = store.messages(id);
      Font f = os.fonts.thai(20.0F);
      Font large = os.fonts.regular(58.0F);
      float lineH = 27.0F;
      // Lay out from the bottom up.
      float y = this.floor() - 14 + this.scrollY;
      int lastMine = -1;
      for (int i = msgs.size() - 1; i >= 0; i--) {
         if (msgs.get(i).mine) {
            lastMine = i;
            break;
         }
      }

      List<UUID> writers = comms().writing(id);
      if (!writers.isEmpty()) {
         this.writing(g, os, writers, grouped, y);
         y -= 54;
      }

      if (this.seek != null && msgs.stream().noneMatch(k -> k.id.equals(this.seek))) {
         this.note = "That message is not here any more";
         this.seek = null;
      }

      for (int i = msgs.size() - 1; i >= 0 && (y > 120 || this.seek != null); i--) {
         CommsStore.Message m = msgs.get(i);
         // What is new makes room for itself first and is there a moment later, from the side of whoever wrote it.
         double come = this.came.of(m.id);
         float foot = y;
         if (i == lastMine) {
            String how = m.people > 1 && m.gotBy() > 0 && m.gotBy() < m.people ? Lang.f("Delivered to {} of {}", m.gotBy(), m.people) : status(m.status);
            Ui.right(g, os.fonts.regular(14.0F), m.status == CommsStore.PENDING ? Ui.ORANGE : Ui.SECONDARY, how, PhoneOS.W - Ui.MARGIN - 4, y);
            y -= 20;
         }

         boolean first = m.from != null && (i == 0 || !m.from.equals(msgs.get(i - 1).from) || m.at - msgs.get(i - 1).at > 3_600_000L);
         boolean lastOf = m.from != null && (i == msgs.size() - 1 || !m.from.equals(msgs.get(i + 1).from));
         float left = Ui.MARGIN + (grouped ? 38 : 0);

         float[] size = m.photo == null ? null : photoSize(m.photo);
         String link = m.photo == null ? TikTokApp.findLink(m.text) : null;
         String clip = ClipCard.only(m);
         if (clip != null) {
            size = new float[]{ClipCard.W, ClipCard.H};
         }

         int only = size == null ? Emoji.only(m.text) : 0;
         if (only > 0 && only <= 3) {
            // Nothing but a few emoji: large, without a bubble.
            size = new float[]{Ui.width(g, large, m.text.strip()), 76.0F};
         } else {
            only = 0;
         }

         if (m.myMark != null || m.theirMark != null) {
            y -= 18;
         }

         List<String> lines = size != null ? List.of() : Ui.wrap(g, f, m.text, BUBBLE_MAX - 32);
         if (link != null && clip == null) {
            lines.add("▶ Watch in TokTok");
         }

         float w = 0;
         for (String l : lines) {
            w = Math.max(w, Ui.width(g, f, l));
         }

         float quote = m.re != null && size == null ? QUOTED : 0;
         if (quote > 0) {
            w = Math.max(w, Math.min(BUBBLE_MAX - 32, 60 + Math.max(Ui.width(g, os.fonts.thai(15.0F), m.re.text), Ui.width(g, os.fonts.thaiBold(14.0F), nameIn(store, id, m.re)))));
         }

         float bw = size != null ? size[0] : w + 32;
         float bh = size != null ? size[1] : lines.size() * lineH + 20 + quote;
         float bx = m.mine ? PhoneOS.W - Ui.MARGIN - bw : left;
         float by = y - bh;
         if (m.id.equals(this.seek)) {
            this.seek = null;
            this.found = m.id;
            this.foundAt = System.nanoTime();
            this.scrollY = Math.max(0, this.scrollY + 420 - by);
            this.hits.bump();
         }

         if (m.id.equals(this.found)) {
            double lit = Fx.since(this.foundAt) / GLOW;
            if (lit < 1.0) {
               g.setColor(Ui.alpha(this.accent, (int)(70 * (1.0F - Motion.ease(lit)))));
               g.fill(new java.awt.geom.Rectangle2D.Float(0, by - 6, PhoneOS.W, bh + 12));
            } else {
               this.found = null;
            }
         }

         if (lastOf) {
            PhoneCallApp.avatar(g, os, comms().groups().name(UUID.fromString(m.from)), Ui.MARGIN + 15, y - 15, 15, UUID.fromString(m.from));
         }

         Object[] still = null;
         if (come < 1.0) {
            float k = Motion.over(Math.min(1.0, come * 1.15));
            float[] shape = Motion.land(Math.max(0.0, come * 1.6 - 0.6), 0.10);
            still = Motion.scale(g, m.mine ? bx + bw : bx, y, k * shape[0], k * shape[1], Motion.out(come * 3.0));
         }
         if (size != null) {
            if (by < this.floor()) {
               if (clip != null) {
                  ClipCard.draw(g, os, m, clip, bx, by);
                  this.watch(os, clip, bx, by, bw, bh);
               } else if (only > 0) {
                  Ui.text(g, large, Ui.LABEL, m.text.strip(), bx, by + 60);
               } else {
                  this.photo(g, os, store, m, bx, by, bw, bh);
               }

               this.marked(g, os, m, bx, by, bw, bh);
               this.offerMark(g, os, m, bx, by, bw, bh);
            }

            if (still != null) {
               Motion.back(g, still);
            }

            y = this.above(g, os, m, first, left, by, foot, come);
            if (i > 0 && m.at - msgs.get(i - 1).at > 3_600_000L || i == 0) {
               Ui.center(g, os.fonts.regular(14.0F), Ui.SECONDARY, when(m.at), PhoneOS.W / 2.0F, y - 6);
               y -= 30;
            }

            continue;
         }

         Color fill = m.mine ? (m.status == CommsStore.PENDING ? Ui.alpha(this.accent, 140) : this.accent) : THEIRS;
         g.setColor(fill);
         g.fill(Ui.round(bx, by, bw, bh, 20));
         if (quote > 0) {
            this.quoted(g, os, store, m, bx + 8, by + 8, bw - 16);
         }

         for (int k = 0; k < lines.size(); k++) {
            Ui.text(g, f, m.mine ? Color.WHITE : Ui.LABEL, lines.get(k), bx + 16, by + quote + 34 + k * lineH);
         }

         if (link != null) {
            this.watch(os, link, bx, by + quote, bw, bh - quote);
         }

         this.marked(g, os, m, bx, by, bw, bh);
         this.offerMark(g, os, m, bx, by, bw, bh);
         if (still != null) {
            Motion.back(g, still);
         }

         y = this.above(g, os, m, first, left, by, foot, come);
         // Day/time label when there is a gap of over an hour.
         if (i > 0 && m.at - msgs.get(i - 1).at > 3_600_000L || i == 0) {
            Ui.center(g, os.fonts.regular(14.0F), Ui.SECONDARY, when(m.at), PhoneOS.W / 2.0F, y - 6);
            y -= 30;
         }
      }

      // From now on what comes is new.
      this.came.begin();

      // Header.
      g.setColor(Ui.BAR);
      g.fillRect(0, 0, PhoneOS.W, 150);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 150, PhoneOS.W, 1);
      Ui.back(g, os, "", this.accent);
      this.hits.add(0, 66, 120, 70, this::leaveChat);
      String name = store.name(id);
      if (grouped) {
         GroupsPage.face(g, PhoneOS.W / 2.0F, 82, 22, store.group(id));
      } else {
         PhoneCallApp.avatar(g, os, name, PhoneOS.W / 2.0F, 82, 22);
      }

      boolean live = comms().verified(id);
      Ui.center(g, os.fonts.thaiBold(17.0F), Ui.LABEL, Ui.fit(g, os.fonts.thaiBold(17.0F), name, 260), PhoneOS.W / 2.0F, 124);
      if (!grouped) {
         comms().showing(List.of(id));
      }

      Presence.State there = grouped ? Presence.State.UNKNOWN : comms().presence(id);
      Font sub = os.fonts.semibold(14.0F);
      if (!writers.isEmpty()) {
         String who = grouped ? Lang.f("{} is writing\u2026", String.join(", ", writers.stream().map(comms().groups()::name).toList())) : Lang.t("Writing\u2026");
         Ui.center(g, sub, this.accent, Ui.fit(g, sub, who, 280), PhoneOS.W / 2.0F, 143);
      } else if (grouped) {
         Ui.center(g, sub, Ui.SECONDARY, one == null ? "" : Lang.f("{} people", one.members.size()), PhoneOS.W / 2.0F, 143);
      } else {
         Ui.center(g, sub, color(there), says(there), PhoneOS.W / 2.0F, 143);
      }

      if (!grouped || one != null) {
         Icons.HANDSET.draw(g, PhoneOS.W - 46, 92, 28, this.accent);
         this.hits.add(PhoneOS.W - 96, 60, 96, 70, () -> {
            if (one != null) {
               comms().callGroup(one.id);
            } else {
               comms().call(id);
            }
         });
      }

      this.hits.add(PhoneOS.W / 2.0F - 120, 56, 240, 90, () -> os.show(this.anyMenu(os, store, id), PhoneOS.W / 2.0F - 100, 130));
      this.hits.hold(PhoneOS.W / 2.0F - 120, 56, 240, 90, () -> this.anyMenu(os, store, id));
      if (store.blocked(id)) {
         Ui.center(g, os.fonts.semibold(15.0F), Ui.RED, "Blocked. Click to unblock.", PhoneOS.W / 2.0F, 176);
         this.hits.add(0, 152, PhoneOS.W, 36, () -> comms().block(id, false));
      }

      boolean friend = comms().canWrite(id);
      if (msgs.isEmpty() && friend) {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, grouped ? Lang.t("Say hi to everybody!") : live ? "Connected. Say hi!" : Lang.f("Messages wait here until {} is online.", name), PhoneOS.W / 2.0F, 470);
      }

      if (this.note == null && comms().noteProblem() != null) {
         Ui.center(g, os.fonts.semibold(15.0F), Ui.RED, comms().noteProblem(), PhoneOS.W / 2.0F, 176);
      } else if (this.note != null) {
         Ui.center(g, os.fonts.semibold(15.0F), Ui.RED, this.note, PhoneOS.W / 2.0F, 176);
      }

      this.strip(g, os, store);
      g.setColor(Ui.BAR);
      g.fillRect(0, (int)this.bar, PhoneOS.W, (int)(PhoneOS.HOME_BAR_ZONE - this.bar));
      if (!friend) {
         // Nothing would get there before they say yes.
         Font hint = os.fonts.regular(17.0F);
         Ui.center(g, hint, Ui.SECONDARY, Ui.fit(g, hint, grouped ? Lang.t(one == null ? "You are not in this group any more" : "Nobody has joined this group yet") : Lang.f("Waiting for {} to accept your request", name), PhoneOS.W - 40), PhoneOS.W / 2.0F, this.bar + 42);
      } else if (comms().recordingNote()) {
         this.recording(g, os);
      } else {
         this.inputBar(g, os, f);
      }

      if (this.emojiOpen) {
         this.panelShown = true;
         this.emoji.render(g, os, this.hits, this.mouseX, this.mouseY, this.bar + 72, e -> {
            this.draft.insert(e);
            this.wrote();
         });
      }
   }

   /** The name over what somebody in a group wrote; returns where the message above it ends. */
   private float above(Graphics2D g, PhoneOS os, CommsStore.Message m, boolean first, float left, float by, float foot, double come) {
      float y = by - 10;
      if (first) {
         if (by - 6 < this.floor()) {
            Font nf = os.fonts.thaiBold(14.0F);
            Ui.text(g, nf, Ui.alpha(colorOf(m.from), (int)(255 * Motion.out(come * 2.0))), Ui.fit(g, nf, comms().groups().name(UUID.fromString(m.from)), 280), left + 12, by - 6);
         }

         y -= NAMED;
      }

      return come < 1.0 ? foot + (y - foot) * Motion.ease(come * 1.7) : y;
   }

   /** Instead of the bar while the microphone is on: throw away, how long it is, send. */
   private void recording(Graphics2D g, PhoneOS os) {
      float cy = this.bar + 36;
      float x = Ui.MARGIN + 17;
      g.setColor(THEIRS);
      g.fill(new Ellipse2D.Float(x - 22, cy - 22, 44, 44));
      g.setColor(Ui.RED);
      g.setStroke(new java.awt.BasicStroke(3.5F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(x - 8, cy - 8, x + 8, cy + 8));
      g.draw(new java.awt.geom.Line2D.Float(x - 8, cy + 8, x + 8, cy - 8));
      this.hits.add(0, this.bar, 76, 72, () -> comms().dropNote());
      float left = Ui.MARGIN + 48;
      float w = PhoneOS.W - left - Ui.MARGIN - 56;
      g.setColor(Ui.shade(0xFFFFEBEA, 0xFF3A1715));
      g.fill(Ui.round(left, this.bar + 10, w, 52, 26));
      float secs = comms().noteSecs();
      if ((int)(secs * 2) % 2 == 0) {
         g.setColor(Ui.RED);
         g.fill(new Ellipse2D.Float(left + 16, cy - 6, 12, 12));
      }

      Ui.text(g, os.fonts.semibold(18.0F), Ui.RED, time(secs), left + 38, cy + 6);
      String all = comms().noteWave();
      // The last four seconds, coming in from the right.
      String last = all.length() > 40 ? all.substring(all.length() - 40) : "0".repeat(40 - all.length()) + all;
      wave(g, last, left + 92, cy, w - 112, 1, Ui.RED, Ui.RED);
      boolean ready = secs >= 0.5F;
      this.arrow(g, ready ? this.accent : Ui.GRAY);
      this.hits.add(PhoneOS.W - Ui.MARGIN - 54, this.bar, 75, 72, () -> {
         comms().sendNote();
         this.scrollY = 0;
      });
   }

   private void arrow(Graphics2D g, Color c) {
      float sx = PhoneOS.W - Ui.MARGIN - 24;
      float sy = this.bar + 36;
      g.setColor(c);
      g.fill(new Ellipse2D.Float(sx - 22, sy - 22, 44, 44));
      g.setColor(Color.WHITE);
      g.setStroke(new java.awt.BasicStroke(4.0F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(sx, sy + 11, sx, sy - 11));
      g.draw(new java.awt.geom.Line2D.Float(sx - 9, sy - 2, sx, sy - 11));
      g.draw(new java.awt.geom.Line2D.Float(sx + 9, sy - 2, sx, sy - 11));
   }

   private void inputBar(Graphics2D g, PhoneOS os, Font f) {
      float left = Ui.MARGIN + 48;
      float fw = PhoneOS.W - left - Ui.MARGIN - 56;
      g.setColor(THEIRS);
      g.fill(new Ellipse2D.Float(Ui.MARGIN - 4, this.bar + 15, 42, 42));
      Icons.PLUS.draw(g, Ui.MARGIN + 17, this.bar + 36, 20, Ui.GRAY);
      this.hits.add(0, this.bar, left - 4, 72, () -> {
         this.note = null;
         this.emojiOpen = false;
         this.chooseY = 0;
         List<Path> all = PhotoRoll.all();
         this.choosing = all.subList(0, Math.min(60, all.size()));
      });
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(left, this.bar + 10, fw, 52, 26));
      g.setColor(Ui.SEPARATOR);
      g.setStroke(new java.awt.BasicStroke(1.5F));
      g.draw(Ui.round(left, this.bar + 10, fw, 52, 26));
      this.draft.line(g, f, Ui.LABEL, this.accent, "Message", left + 20, this.bar + 44, fw - 84, true);
      this.hits.add(left, this.bar + 8, fw - 56, 56, () -> this.draft.pressLine(this.pressX));
      face(g, left + fw - 28, this.bar + 36, 14.0F, this.emojiOpen ? this.accent : Ui.GRAY);
      this.hits.add(left + fw - 54, this.bar, 52, 72, () -> {
         this.emojiOpen = !this.emojiOpen;
         if (this.emojiOpen) {
            this.emoji.opened();
         }
      });
      float sx = PhoneOS.W - Ui.MARGIN - 24;
      if (this.draft.text().isBlank()) {
         float sy = this.bar + 36;
         g.setColor(this.accent);
         g.fill(new Ellipse2D.Float(sx - 22, sy - 22, 44, 44));
         Icons.MIC.draw(g, sx, sy, 24, Color.WHITE);
         UUID to = this.thread;
         this.hits.add(sx - 30, this.bar, 60, 72, () -> {
            this.note = null;
            this.emojiOpen = false;
            comms().stopNote();
            comms().recordNote(to);
         });
      } else {
         this.arrow(g, this.accent);
         this.hits.add(sx - 30, this.bar, 60, 72, this::send);
      }
   }

   private void send() {
      if (this.thread != null && !this.draft.text().isBlank()) {
         comms().send(this.thread, this.draft.text(), this.answers);
         this.answer(null);
         this.draft.set("");
         this.scrollY = 0;
      }
   }

   // ------------------------------------------------------------ input

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressX = x;
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.choosing != null) {
         this.chooseY = Math.max(0, this.chooseY - (float)amount * 90);
         this.hits.bump();
         return;
      }

      if (this.viewing != null) {
         return;
      }

      if (this.emojiOpen && y > this.bar + 72) {
         this.emoji.scroll(amount);
         this.hits.bump();
         return;
      }

      if (this.thread != null) {
         this.scrollY = Math.max(0, Math.min(20000, this.scrollY + (float)amount * 60));
      } else {
         this.scrollY = Math.max(0, Math.min(5000, this.scrollY - (float)amount * ROW));
      }

      this.hits.bump();
   }

   @Override
   public boolean wantsText() {
      return this.writing();
   }

   private boolean writing() {
      return this.thread != null && this.choosing == null && this.viewing == null && !comms().recordingNote()
         && comms().store() != null && comms().canWrite(this.thread);
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.writing()) {
         return false;
      }

      this.draft.insert(text);
      this.wrote();
      this.hits.bump();
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.writing()) {
         return false;
      }

      if (Keys.enter(key)) {
         this.send();
      } else if (!this.draft.key(key)) {
         return false;
      } else {
         this.wrote();
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (comms().recordingNote()) {
         comms().dropNote();
         this.hits.bump();
         return true;
      }

      if (this.choosing != null || this.viewing != null || this.emojiOpen) {
         this.emojiOpen = this.emojiOpen && (this.choosing != null || this.viewing != null);
         this.choosing = null;
         this.viewing = null;
         this.note = null;
         this.hits.bump();
         return true;
      }

      if (this.answers != null) {
         this.answer(null);
         return true;
      }

      if (this.thread != null) {
         this.leaveChat();
      } else if (this.picking) {
         this.picking = false;
      } else {
         return false;
      }

      this.scrollY = 0;
      this.hits.bump();
      return true;
   }

   @Override
   public boolean darkStatusBar() {
      return this.viewing != null;
   }

   @Override
   public int stateHash() {
      boolean moves = this.dots || this.came.moving() || !this.stripUp.settled() || this.found != null;
      int h = Motion.beat(moves) * 7919 + this.hits.revision() * 31 + this.draft.hashCode() + comms().revision() * 17 + this.loaded * 131;
      return this.thread != null ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }
}
