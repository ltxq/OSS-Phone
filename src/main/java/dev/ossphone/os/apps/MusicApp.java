package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.music.LyricsBook;
import dev.ossphone.music.MediaRemote;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.music.Spotify;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.web.PhonePage;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Music: your own songs, which go on while the phone is away; the Spotify app of the computer; the words of both; and a
 * remote for whatever else plays on the computer.
 */
public final class MusicApp implements PhoneApp {
   private static final String[] TABS = {"My music", "Playlists", "Spotify"};
   private static final Icons.Glyph[] TAB_ICONS = {MusicApp::noteGlyph, Icons.LIST, Icons.SPEAKER};
   private static final Color ACCENT = new Color(250, 45, 72);
   private static final Color DARK_TOP = new Color(78, 44, 62);
   private static final Color DARK_BOTTOM = new Color(22, 18, 28);
   private static final Color SOFT = new Color(255, 255, 255, 150);
   private static final float LIST_Y = 186.0F;
   private static final float LIST_END = 958.0F;
   private static final float ROW = 74.0F;
   private static final float MINI_H = 76.0F;
   private static final float LINE_X = 46.0F;
   private static final float LINE_W = PhoneOS.W - LINE_X * 2.0F;
   private static final float VOLUME_X = 84.0F;
   private static final float VOLUME_W = PhoneOS.W - VOLUME_X - 116.0F;
   private static final float VOLUME_Y = 926.0F;
   private static final float TAP_SLOP = 8.0F;
   private static final float AWAY = -1000.0F;

   private enum Drag { NONE, LIST, MOVE, TIME, VOLUME, WORDS }

   /** What plays: a song of one's own, or the one in Spotify. */
   private interface Deck {
      boolean own();

      String title();

      String artist();

      BufferedImage cover();

      double time();

      double duration();

      boolean playing();

      boolean shuffle();

      MusicPlayer.Repeat repeat();

      void toggle();

      void next();

      void previous();

      void seek(double seconds);

      void toggleShuffle();

      void nextRepeat();

      /** What to look for the words with, or null: not known yet. */
      LyricsBook.Want want();
   }

   private record Own(MusicPlayer music, MusicPlayer.Song song) implements Deck {
      @Override
      public boolean own() {
         return true;
      }

      @Override
      public String title() {
         return this.song.title;
      }

      @Override
      public String artist() {
         return this.song.artist;
      }

      @Override
      public BufferedImage cover() {
         return this.music.cover();
      }

      @Override
      public double time() {
         return this.music.time();
      }

      @Override
      public double duration() {
         return this.music.duration();
      }

      @Override
      public boolean playing() {
         return this.music.playing();
      }

      @Override
      public boolean shuffle() {
         return this.music.shuffle();
      }

      @Override
      public MusicPlayer.Repeat repeat() {
         return this.music.repeat();
      }

      @Override
      public void toggle() {
         this.music.toggle();
      }

      @Override
      public void next() {
         this.music.next();
      }

      @Override
      public void previous() {
         this.music.previous();
      }

      @Override
      public void seek(double seconds) {
         this.music.seek(seconds);
      }

      @Override
      public void toggleShuffle() {
         this.music.toggleShuffle();
      }

      @Override
      public void nextRepeat() {
         this.music.nextRepeat();
      }

      @Override
      public LyricsBook.Want want() {
         boolean soon = this.music.playing() && this.music.duration() <= 0.0;
         return soon ? null : new LyricsBook.Want(this.song.title, this.song.artist, "", this.music.duration(), this.song.file());
      }
   }

   private record Remote(Spotify spotify, Spotify.Now now) implements Deck {
      @Override
      public boolean own() {
         return false;
      }

      @Override
      public String title() {
         return this.now.title();
      }

      @Override
      public String artist() {
         return this.now.artist();
      }

      @Override
      public BufferedImage cover() {
         return this.spotify.cover();
      }

      @Override
      public double time() {
         return this.now.time(System.nanoTime());
      }

      @Override
      public double duration() {
         return this.now.duration();
      }

      @Override
      public boolean playing() {
         return this.now.playing();
      }

      @Override
      public boolean shuffle() {
         return this.now.shuffle();
      }

      @Override
      public MusicPlayer.Repeat repeat() {
         return this.now.repeat();
      }

      @Override
      public void toggle() {
         this.spotify.toggle();
      }

      @Override
      public void next() {
         this.spotify.next();
      }

      @Override
      public void previous() {
         this.spotify.previous();
      }

      @Override
      public void seek(double seconds) {
         this.spotify.seek(seconds);
      }

      @Override
      public void toggleShuffle() {
         this.spotify.toggleShuffle();
      }

      @Override
      public void nextRepeat() {
         this.spotify.nextRepeat();
      }

      @Override
      public LyricsBook.Want want() {
         return this.spotify.settled() ? new LyricsBook.Want(this.now.title(), this.now.artist(), this.now.album(), this.now.duration(), null) : null;
      }
   }

   private final Hits hits = new Hits();
   private int tab;
   private boolean big;
   private boolean editing;
   /** The playlist on the Playlists page that is open, or null. */
   private String open;
   private MusicPlayer.Song held;
   private float scroll;
   private Drag drag = Drag.NONE;
   private boolean moved;
   private float pressX;
   private float pressY;
   private float lastY;
   /** Where the time line is being dragged to (0..1), or -1. */
   private float seeking = -1.0F;
   /** Where the time line is on this page, or far away. */
   private float lineY = AWAY;
   private float volumeY = AWAY;
   /** The words are on the screen, and with them maybe the buttons that move them in time. */
   private boolean words;
   private boolean timing;
   private final LyricsView view = new LyricsView();
   private MediaRemote.Command flash;
   private long flashNanos;

   @Override
   public void opened(PhoneOS os) {
      MusicPlayer.get().scan();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      MusicPlayer music = MusicPlayer.get();
      this.hits.clear();
      this.lineY = this.volumeY = AWAY;
      Deck deck = this.deck();
      this.words &= deck != null;
      if (this.words) {
         this.words(g, os, deck);
         return;
      } else if (deck != null && deck.own()) {
         this.player(g, os, music, deck);
         return;
      }

      this.big = false;
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      if (this.open != null && !music.playlists().contains(this.open)) {
         this.open = null;
      }

      if (this.tab == 0 || this.tab == 1 && this.open != null) {
         this.list(g, os, music);
      } else if (this.tab == 1) {
         this.playlists(g, os, music);
      } else if (deck != null) {
         this.player(g, os, music, deck);
      } else {
         this.remote(g, os);
      }

      Ui.tabBar(g, os, TABS, TAB_ICONS, this.tab, ACCENT, deck != null);
      for (int i = 0; i < TABS.length; i++) {
         int index = i;
         float w = (float)PhoneOS.W / TABS.length;
         this.hits.add(w * i, LIST_END, w, 82.0F, () -> {
            this.open = this.tab == index ? null : this.open;
            this.tab = index;
            this.scroll = 0.0F;
            this.editing = false;
         });
      }
   }

   /** What the big page shows: the song in Spotify on its tab, else one's own if it is open. Null: neither. */
   private Deck deck() {
      if (this.tab == 2) {
         Spotify.Now now = Spotify.get().now();
         return now.open() ? new Remote(Spotify.get(), now) : null;
      }

      MusicPlayer.Song s = MusicPlayer.get().current();
      return this.big && s != null ? new Own(MusicPlayer.get(), s) : null;
   }

   // ------------------------------------------------------------------ my music

   /** The playlist whose songs are on the page, or null: all songs. */
   private String shown() {
      return this.tab == 1 ? this.open : null;
   }

   private void playlists(Graphics2D g, PhoneOS os, MusicPlayer music) {
      List<String> all = music.playlists();
      MusicPlayer.Song now = music.current();
      float end = now != null ? LIST_END - MINI_H - 8.0F : LIST_END;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, Math.max(0.0F, all.size() * ROW + 12.0F - (end - LIST_Y))));
      Shape clip = g.getClip();
      g.clipRect(0, (int)LIST_Y, PhoneOS.W, (int)(end - LIST_Y));
      Font title = os.fonts.thai(21.0F);
      for (int i = 0; i < all.size(); i++) {
         String name = all.get(i);
         float y = LIST_Y + i * ROW - this.scroll;
         if (y >= end || y + ROW <= LIST_Y) {
            continue;
         }

         g.setPaint(new GradientPaint(Ui.MARGIN, y, new Color(255, 104, 122), Ui.MARGIN + 54.0F, y + 54.0F, new Color(190, 40, 120)));
         g.fill(Ui.round(Ui.MARGIN, y + 10.0F, 54.0F, 54.0F, 10.0F));
         Icons.LIST.draw(g, Ui.MARGIN + 27.0F, y + 37.0F, 26.0F, Color.WHITE);
         float x = Ui.MARGIN + 70.0F;
         int n = music.songs(name).size();
         Ui.text(g, title, Ui.LABEL, Ui.fit(g, title, name, PhoneOS.W - x - 50.0F), x, y + 34.0F);
         Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, n + (n == 1 ? " song" : " songs"), x, y + 58.0F);
         Icons.CHEVRON_RIGHT.draw(g, PhoneOS.W - 30.0F, y + 37.0F, 20.0F, Ui.TERTIARY);
         g.setColor(Ui.SEPARATOR);
         g.fillRect((int)x, (int)(y + ROW - 1.0F), (int)(PhoneOS.W - x), 1);
         this.hits.hold(0.0F, Math.max(y, LIST_Y), PhoneOS.W, Math.min(y + ROW, end) - Math.max(y, LIST_Y), () -> new Menu().add(n > 0, Lang.of("Play", "Play (music)"), Icons.PLAY, () -> music.play(music.songs(name).get(0), name))
            .add("Rename", Icons.LETTERS, () -> os.ask("Rename Playlist", "Name", name, to -> {
               if (!to.strip().equals(name) && !music.rename(name, to.strip())) {
                  os.undo("There is one of that name", null);
               }
            })).red("Delete", Icons.TRASH, () -> os.undo("Playlist deleted", music.delete(name))));
      }

      g.setClip(clip);
      Ui.largeTitle(g, os, "Playlists", 164.0F, Ui.LABEL);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, LIST_Y, () -> {
      });
      if (all.isEmpty()) {
         Ui.center(g, os.fonts.bold(26.0F), Ui.LABEL, "No playlists yet", PhoneOS.W * 0.5F, 460.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Hold or right-click a song to put it in one.", PhoneOS.W * 0.5F, 492.0F);
         this.button(g, os, 530.0F, "New playlist", () -> this.create(os, null));
      } else {
         Icons.PLUS.draw(g, PhoneOS.W - Ui.MARGIN - 14.0F, 148.0F, 30.0F, ACCENT);
         this.hits.add(PhoneOS.W - 66.0F, 118.0F, 66.0F, 60.0F, () -> this.create(os, null));
      }

      if (now != null) {
         this.hits.add(0.0F, end, PhoneOS.W, LIST_END - end, () -> this.big = true);
         this.mini(g, os, music, now, end);
      }
   }

   private void create(PhoneOS os, MusicPlayer.Song first) {
      os.ask("New Playlist", "Name", "", name -> {
         MusicPlayer music = MusicPlayer.get();
         if (name.isBlank()) {
            return;
         }

         boolean fresh = music.create(name.strip());
         if (first != null) {
            music.put(name.strip(), first);
         } else if (!fresh) {
            os.undo("There is one of that name", null);
         }
      });
   }

   private Menu songMenu(PhoneOS os, MusicPlayer music, MusicPlayer.Song s) {
      String in = this.shown();
      Menu m = new Menu().add(Lang.of("Play", "Play (music)"), Icons.PLAY, () -> music.play(s, in)).add("Add to Playlist", Icons.LIST, () -> {
         Menu to = new Menu();
         music.playlists().stream().filter(p -> !p.equals(in)).limit(12).forEach(p -> to.add(p, Icons.LIST, () -> {
            music.put(p, s);
            os.undo(Lang.f("Added to {}", p), null);
         }));
         to.add("New Playlist", Icons.PLUS, () -> this.create(os, s));
         os.show(to, PhoneOS.W * 0.5F - 100.0F, 320.0F);
      }).add("Change Order", Icons.MORE, () -> this.editing = true);
      return in != null ? m.red("Remove from Playlist", Icons.TRASH, () -> os.undo("Song removed", music.takeOut(in, s)))
         : m.red("Remove", Icons.TRASH, () -> os.undo("Song removed", music.remove(s)));
   }

   private void sortMenu(PhoneOS os, MusicPlayer music) {
      Menu m = new Menu();
      String[] names = {"My Order", "Title", "Artist"};
      for (MusicPlayer.Sort s : MusicPlayer.Sort.values()) {
         m.add(names[s.ordinal()], s == music.sort() ? Icons.CHECK : null, () -> music.sort(s));
      }

      os.show(m, PhoneOS.W - 270.0F, 170.0F);
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   private void list(Graphics2D g, PhoneOS os, MusicPlayer music) {
      String in = this.shown();
      List<MusicPlayer.Song> songs = music.songs(in);
      MusicPlayer.Song now = music.current();
      float end = now != null ? LIST_END - MINI_H - 8.0F : LIST_END;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, Math.max(0.0F, songs.size() * ROW + 12.0F - (end - LIST_Y))));
      if (songs.isEmpty()) {
         this.editing = false;
         if (in != null) {
            Ui.center(g, os.fonts.bold(26.0F), Ui.LABEL, "Nothing in it yet", PhoneOS.W * 0.5F, 460.0F);
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Hold or right-click a song in My music.", PhoneOS.W * 0.5F, 492.0F);
         } else if (music.scanned()) {
            noteGlyph(g, PhoneOS.W * 0.5F, 400.0F, 90.0F, Ui.TERTIARY);
            Ui.center(g, os.fonts.bold(26.0F), Ui.LABEL, "No songs yet", PhoneOS.W * 0.5F, 500.0F);
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Pick song files from your computer.", PhoneOS.W * 0.5F, 532.0F);
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "They stay where they are.", PhoneOS.W * 0.5F, 556.0F);
            this.button(g, os, 590.0F, "Add songs", this::pick);
         }
      }

      Shape clip = g.getClip();
      g.clipRect(0, (int)LIST_Y, PhoneOS.W, (int)(end - LIST_Y));
      for (int i = 0; i < songs.size(); i++) {
         float y = LIST_Y + i * ROW - this.scroll;
         if (y < end && y + ROW > LIST_Y) {
            MusicPlayer.Song s = songs.get(i);
            this.song(g, os, music, s, y);
            if (!this.editing) {
               this.hits.hold(0.0F, Math.max(y, LIST_Y), PhoneOS.W, Math.min(y + ROW, end) - Math.max(y, LIST_Y), () -> this.songMenu(os, music, s));
            }
         }
      }

      g.setClip(clip);
      // Drawn after the rows' targets, so that these win where a row is half hidden.
      this.hits.add(0.0F, 0.0F, PhoneOS.W, LIST_Y, () -> {
      });
      if (in == null) {
         Ui.largeTitle(g, os, "Music", 164.0F, Ui.LABEL);
      } else {
         Ui.back(g, os, "Playlists", ACCENT);
         this.hits.add(0.0F, 66.0F, 200.0F, 54.0F, () -> {
            this.open = null;
            this.editing = false;
            this.scroll = 0.0F;
         });
         Font f = os.fonts.thaiBold(34.0F);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, in, 390.0F), Ui.MARGIN, 164.0F);
      }

      if (!songs.isEmpty() && in != null) {
         Ui.right(g, os.fonts.regular(20.0F), ACCENT, this.editing ? "Done" : "Edit", PhoneOS.W - Ui.MARGIN, 156.0F);
         this.hits.add(PhoneOS.W - 90.0F, 118.0F, 90.0F, 60.0F, () -> this.editing = !this.editing);
      } else if (!songs.isEmpty()) {
         Ui.right(g, os.fonts.regular(20.0F), ACCENT, "Sort", PhoneOS.W - 142.0F, 156.0F);
         this.hits.add(PhoneOS.W - 204.0F, 118.0F, 64.0F, 60.0F, () -> this.sortMenu(os, music));
         Icons.PLUS.draw(g, PhoneOS.W - Ui.MARGIN - 14.0F, 148.0F, 30.0F, ACCENT);
         this.hits.add(PhoneOS.W - 66.0F, 118.0F, 66.0F, 60.0F, this::pick);
         Ui.right(g, os.fonts.regular(20.0F), ACCENT, this.editing ? "Done" : "Edit", PhoneOS.W - 74.0F, 156.0F);
         this.hits.add(PhoneOS.W - 140.0F, 118.0F, 72.0F, 60.0F, () -> this.editing = !this.editing);
      }

      if (now != null) {
         this.hits.add(0.0F, end, PhoneOS.W, LIST_END - end, () -> this.big = true);
         this.mini(g, os, music, now, end);
      }
   }

   private void song(Graphics2D g, PhoneOS os, MusicPlayer music, MusicPlayer.Song s, float y) {
      boolean now = s == music.current();
      g.setColor(now ? ACCENT : Ui.BLANK);
      g.fill(Ui.round(Ui.MARGIN, y + 10.0F, 54.0F, 54.0F, 10.0F));
      if (now && music.playing()) {
         bars(g, Ui.MARGIN + 27.0F, y + 37.0F);
      } else {
         noteGlyph(g, Ui.MARGIN + 27.0F, y + 37.0F, 28.0F, now ? Color.WHITE : Ui.GRAY);
      }

      float x = Ui.MARGIN + 70.0F;
      float room = PhoneOS.W - x - (this.editing ? 124.0F : 24.0F);
      Font title = os.fonts.thai(21.0F);
      Font small = os.fonts.thai(16.0F);
      Ui.text(g, title, now ? ACCENT : s.bad() ? Ui.SECONDARY : Ui.LABEL, Ui.fit(g, title, s.title, room), x, y + 34.0F);
      Ui.text(g, small, Ui.SECONDARY, Ui.fit(g, small, s.bad() ? "Couldn't play this file" : s.artist.isEmpty() ? "Unknown artist" : s.artist, room), x, y + 58.0F);
      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)x, (int)(y + ROW - 1.0F), (int)(PhoneOS.W - x), 1);
      if (this.editing) {
         Icons.TRASH.draw(g, PhoneOS.W - 92.0F, y + 37.0F, 26.0F, ACCENT);
         // The handle.
         g.setColor(s == this.held ? ACCENT : Ui.GRAY);
         for (int i = -1; i <= 1; i++) {
            g.fill(Ui.round(PhoneOS.W - 48.0F, y + 35.5F + i * 8.0F, 26.0F, 3.0F, 1.5F));
         }
      }
   }

   /** The song at that height, or null; {@code near}: the first or last one beyond the ends. */
   private MusicPlayer.Song songAt(float y, boolean near) {
      List<MusicPlayer.Song> songs = MusicPlayer.get().songs(this.shown());
      int i = (int)Math.floor((y - LIST_Y + this.scroll) / ROW);
      if (near) {
         i = Math.max(0, Math.min(songs.size() - 1, i));
      }

      return songs.isEmpty() || !near && y < LIST_Y || i < 0 || i >= songs.size() ? null : songs.get(i);
   }

   private void tapList(float x, float y, PhoneOS os) {
      MusicPlayer music = MusicPlayer.get();
      if (this.tab == 1 && this.open == null) {
         List<String> all = music.playlists();
         int i = (int)((y - LIST_Y + this.scroll) / ROW);
         if (y >= LIST_Y && i < all.size()) {
            this.open = all.get(i);
            this.scroll = 0.0F;
         }

         return;
      }

      MusicPlayer.Song s = this.songAt(y, false);
      if (s != null) {
         if (this.editing) {
            if (x > PhoneOS.W - 124.0F && x < PhoneOS.W - 62.0F) {
               os.undo("Song removed", this.shown() == null ? music.remove(s) : music.takeOut(this.shown(), s));
            }
         } else if (s == music.current()) {
            music.toggle();
         } else {
            music.play(s, this.shown());
         }
      }
   }

   private void mini(Graphics2D g, PhoneOS os, MusicPlayer music, MusicPlayer.Song s, float y) {
      g.setColor(new Color(0, 0, 0, 22));
      g.fill(Ui.round(10.0F, y + 3.0F, PhoneOS.W - 20.0F, MINI_H, 18.0F));
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(10.0F, y, PhoneOS.W - 20.0F, MINI_H, 18.0F));
      this.cover(g, music.cover(), 22.0F, y + 11.0F, 54.0F, 10.0F);
      Font f = os.fonts.thai(20.0F);
      Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, s.title, 250.0F), 90.0F, y + 45.0F);
      playSign(g, PhoneOS.W - 112.0F, y + MINI_H * 0.5F, 30.0F, Ui.LABEL, music.playing());
      this.hits.add(PhoneOS.W - 146.0F, y, 68.0F, MINI_H, music::toggle);
      skipSign(g, PhoneOS.W - 50.0F, y + MINI_H * 0.5F, 28.0F, Ui.LABEL, true);
      this.hits.add(PhoneOS.W - 78.0F, y, 68.0F, MINI_H, music::next);
   }

   private void pick() {
      Device.get().pickFiles("Songs", MusicPlayer.KINDS, files -> {
         MusicPlayer.get().add(files);
         this.hits.bump();
      });
   }

   private void button(Graphics2D g, PhoneOS os, float y, String label, Runnable action) {
      g.setColor(ACCENT);
      g.fill(Ui.round(PhoneOS.W * 0.5F - 110.0F, y, 220.0F, 56.0F, 28.0F));
      Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, label, PhoneOS.W * 0.5F, y + 36.0F);
      this.hits.add(PhoneOS.W * 0.5F - 110.0F, y, 220.0F, 56.0F, action);
   }

   // ------------------------------------------------------------------ the song that plays

   private void player(Graphics2D g, PhoneOS os, MusicPlayer music, Deck d) {
      boolean own = d.own();
      g.setPaint(new GradientPaint(0.0F, 0.0F, DARK_TOP, 0.0F, PhoneOS.H, DARK_BOTTOM));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float cx = PhoneOS.W * 0.5F;
      if (own) {
         this.down(g, () -> this.big = false);
         this.cover(g, d.cover(), LINE_X, 146.0F, 420.0F, 22.0F);
      } else {
         this.cover(g, d.cover(), cx - 195.0F, 96.0F, 390.0F, 22.0F);
      }

      float top = own ? 630.0F : 542.0F;
      Font title = os.fonts.thaiBold(28.0F);
      Font artist = os.fonts.thai(21.0F);
      Ui.text(g, title, Color.WHITE, Ui.fit(g, title, d.title(), LINE_W), LINE_X, top);
      Ui.text(g, artist, SOFT, Ui.fit(g, artist, d.artist().isEmpty() ? "Unknown artist" : d.artist(), LINE_W), LINE_X, top + 34.0F);
      if (own && (music.status() == PhonePage.Status.NO_BROWSER || music.status() == PhonePage.Status.INSTALLING || music.status() == PhonePage.Status.FAILED)) {
         // Nothing on this computer can play sound for the phone yet.
         boolean loading = music.status() == PhonePage.Status.INSTALLING;
         Ui.center(g, os.fonts.regular(19.0F), Color.WHITE, loading ? "Downloading Chrome…" : "Playing needs Edge or Chrome on this computer.", cx, 730.0F);
         if (!loading) {
            this.button(g, os, 760.0F, music.status() == PhonePage.Status.FAILED ? "Try again" : "Download Chrome", music::statusButton);
         }

         return;
      }

      this.timeLine(g, os, d, top + (own ? 86.0F : 78.0F));
      float y = top + (own ? 196.0F : 186.0F);
      this.steer(g, d, y);
      shuffleSign(g, 58.0F, y, d.shuffle() ? Color.WHITE : new Color(255, 255, 255, 80));
      this.hits.add(24.0F, y - 34.0F, 68.0F, 68.0F, d::toggleShuffle);
      repeatSign(g, os, PhoneOS.W - 58.0F, y, d.repeat());
      this.hits.add(PhoneOS.W - 92.0F, y - 34.0F, 68.0F, 68.0F, d::nextRepeat);
      if (own) {
         this.volumeY = VOLUME_Y;
         Icons.SPEAKER.draw(g, 58.0F, VOLUME_Y, 24.0F, SOFT);
         slider(g, VOLUME_X, VOLUME_Y, VOLUME_W, music.volume(), this.drag == Drag.VOLUME);
         this.wordsButton(g, os, PhoneOS.W - 100.0F, VOLUME_Y, 76.0F);
         Ui.center(g, os.fonts.regular(16.0F), new Color(255, 255, 255, 110), "Goes on when you put the phone away", cx, 990.0F);
         return;
      }

      y = 850.0F;
      this.soft(g, 72.0F, y, MediaRemote.Command.QUIETER);
      this.soft(g, 142.0F, y, MediaRemote.Command.MUTE);
      this.soft(g, 212.0F, y, MediaRemote.Command.LOUDER);
      g.setColor(Color.WHITE);
      g.fill(Ui.round(61.0F, y - 2.0F, 22.0F, 4.0F, 2.0F));
      Icons.SPEAKER.draw(g, 142.0F, y, 25.0F, Color.WHITE);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(129.0F, y + 11.0F, 155.0F, y - 11.0F));
      Icons.PLUS.draw(g, 212.0F, y, 26.0F, Color.WHITE);
      this.wordsButton(g, os, PhoneOS.W - 46.0F - 140.0F, y, 140.0F);
      boolean failed = Spotify.get().failed() || MediaRemote.failed();
      Ui.center(g, os.fonts.regular(16.0F), failed ? ACCENT : new Color(255, 255, 255, 110), failed ? "Spotify didn't take the command." : "The Spotify app on this computer", cx, 924.0F);
   }

   /** The sign that closes the page. */
   private void down(Graphics2D g, Runnable close) {
      float cx = PhoneOS.W * 0.5F;
      g.setColor(SOFT);
      g.setStroke(new BasicStroke(4.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 18.0F, 90.0F);
      p.lineTo(cx, 98.0F);
      p.lineTo(cx + 18.0F, 90.0F);
      g.draw(p);
      this.hits.add(0.0F, 60.0F, PhoneOS.W, 66.0F, close);
   }

   private void timeLine(Graphics2D g, PhoneOS os, Deck d, float y) {
      double all = d.duration();
      float at = this.seeking >= 0.0F ? this.seeking : all > 0.0 ? (float)(d.time() / all) : 0.0F;
      this.lineY = y;
      slider(g, LINE_X, y, LINE_W, at, this.drag == Drag.TIME);
      Font small = os.fonts.regular(16.0F);
      Ui.text(g, small, SOFT, clock(at * all), LINE_X, y + 30.0F);
      Ui.right(g, small, SOFT, "-" + clock(all - at * all), LINE_X + LINE_W, y + 30.0F);
   }

   /** Back, play or pause, on. */
   private void steer(Graphics2D g, Deck d, float y) {
      float cx = PhoneOS.W * 0.5F;
      skipSign(g, cx - 112.0F, y, 44.0F, Color.WHITE, false);
      this.hits.add(cx - 156.0F, y - 44.0F, 88.0F, 88.0F, d::previous);
      playSign(g, cx, y, 58.0F, Color.WHITE, d.playing());
      this.hits.add(cx - 50.0F, y - 50.0F, 100.0F, 100.0F, d::toggle);
      skipSign(g, cx + 112.0F, y, 44.0F, Color.WHITE, true);
      this.hits.add(cx + 68.0F, y - 44.0F, 88.0F, 88.0F, d::next);
   }

   private void wordsButton(Graphics2D g, PhoneOS os, float x, float cy, float w) {
      g.setColor(new Color(255, 255, 255, 38));
      g.fill(Ui.round(x, cy - 22.0F, w, 44.0F, 22.0F));
      Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, "Lyrics", x + w * 0.5F, cy + 6.0F);
      this.hits.add(x, cy - 28.0F, w, 56.0F, () -> {
         this.words = true;
         this.timing = false;
         this.view.follow();
      });
   }

   private void soft(Graphics2D g, float cx, float cy, MediaRemote.Command c) {
      boolean lit = this.flash == c && System.nanoTime() - this.flashNanos < 180_000_000L;
      g.setColor(new Color(255, 255, 255, lit ? 90 : 38));
      g.fill(new Ellipse2D.Float(cx - 26.0F, cy - 26.0F, 52.0F, 52.0F));
      this.hits.add(cx - 32.0F, cy - 32.0F, 64.0F, 64.0F, () -> {
         this.flash = c;
         this.flashNanos = System.nanoTime();
         MediaRemote.send(c);
      });
   }

   // ------------------------------------------------------------------ the words

   private void words(Graphics2D g, PhoneOS os, Deck d) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, DARK_TOP, 0.0F, PhoneOS.H, DARK_BOTTOM));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      LyricsBook book = LyricsBook.get();
      LyricsBook.Want want = d.want();
      LyricsBook.Page page = want == null ? new LyricsBook.Page(LyricsBook.State.LOOKING, null, 0.0, false) : book.page(want);
      float cx = PhoneOS.W * 0.5F;
      if (page.lyrics() != null) {
         this.view.draw(g, os, page, d.time(), this.timing && page.lyrics().timed());
      } else {
         String[] say = switch (page.state()) {
            case INSTRUMENTAL -> new String[]{"No words", "This song is only music."};
            case FAILED -> new String[]{"Couldn't look for lyrics", "LRCLIB can't be reached right now."};
            case NONE -> new String[]{"No lyrics found", "You can add your own: text, or an .lrc file."};
            default -> new String[]{"Looking for lyrics…", ""};
         };
         Ui.center(g, os.fonts.bold(26.0F), Color.WHITE, say[0], cx, 440.0F);
         Ui.center(g, os.fonts.regular(18.0F), SOFT, say[1], cx, 474.0F);
         if (page.state() == LyricsBook.State.FAILED) {
            this.button(g, os, 510.0F, "Try again", () -> book.again(want));
         } else if (page.state() == LyricsBook.State.NONE) {
            this.button(g, os, 510.0F, "Paste lyrics", () -> this.paste(os, want));
            this.button(g, os, 580.0F, "Choose a file", () -> this.fromFile(os, want));
         }
      }

      this.down(g, () -> this.words = false);
      this.cover(g, d.cover(), LINE_X, 134.0F, 66.0F, 10.0F);
      Font title = os.fonts.thaiBold(22.0F);
      Font artist = os.fonts.thai(18.0F);
      float x = LINE_X + 82.0F;
      Ui.text(g, title, Color.WHITE, Ui.fit(g, title, d.title(), PhoneOS.W - x - 84.0F), x, 162.0F);
      Ui.text(g, artist, SOFT, Ui.fit(g, artist, d.artist(), PhoneOS.W - x - 84.0F), x, 190.0F);
      if (want != null) {
         Icons.MORE.draw(g, PhoneOS.W - 50.0F, 167.0F, 30.0F, Color.WHITE);
         this.hits.add(PhoneOS.W - 84.0F, 132.0F, 72.0F, 70.0F, () -> os.show(this.wordsMenu(os, book, want, page), PhoneOS.W - 270.0F, 200.0F));
      }

      if (this.timing && page.lyrics() != null && page.lyrics().timed()) {
         this.timing(g, os, book, page.shift());
      }

      this.timeLine(g, os, d, 872.0F);
      this.steer(g, d, 966.0F);
   }

   private Menu wordsMenu(PhoneOS os, LyricsBook book, LyricsBook.Want want, LyricsBook.Page page) {
      return new Menu().add(page.lyrics() != null && page.lyrics().timed(), "Adjust Timing", Icons.TIMER, () -> this.timing = true)
         .add("Paste Lyrics", Icons.COPY, () -> this.paste(os, want))
         .add("Lyrics from File", Icons.FOLDER, () -> this.fromFile(os, want))
         .add(!page.own(), "Look Again", Icons.MAGNIFIER, () -> book.again(want))
         .add(page.own(), "Remove My Lyrics", Icons.TRASH, () -> book.takeAway(want));
   }

   /** Moves the words in time, half a second a tap. */
   private void timing(Graphics2D g, PhoneOS os, LyricsBook book, double shift) {
      float y = 806.0F;
      g.setColor(new Color(58, 44, 58, 245));
      g.fill(Ui.round(LINE_X, y - 28.0F, LINE_W, 56.0F, 28.0F));
      String s = String.format(java.util.Locale.ROOT, "%.1f s ", Math.abs(shift));
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, Math.abs(shift) < 0.05 ? "On time" : s + Lang.t(shift > 0.0 ? "later" : "earlier"), PhoneOS.W * 0.5F - 34.0F, y + 6.0F);
      g.setColor(Color.WHITE);
      g.fill(Ui.round(LINE_X + 26.0F, y - 2.0F, 22.0F, 4.0F, 2.0F));
      Icons.PLUS.draw(g, LINE_X + LINE_W - 120.0F, y, 26.0F, Color.WHITE);
      Ui.right(g, os.fonts.semibold(18.0F), ACCENT, "Done", LINE_X + LINE_W - 24.0F, y + 6.0F);
      this.hits.add(LINE_X, y - 28.0F, LINE_W, 56.0F, () -> {
      });
      this.hits.add(LINE_X, y - 28.0F, 84.0F, 56.0F, () -> book.shift(-0.5));
      this.hits.add(LINE_X + LINE_W - 156.0F, y - 28.0F, 72.0F, 56.0F, () -> book.shift(0.5));
      this.hits.add(LINE_X + LINE_W - 82.0F, y - 28.0F, 82.0F, 56.0F, () -> this.timing = false);
   }

   private void paste(PhoneOS os, LyricsBook.Want want) {
      // It comes on the game's own thread, which must not wait for the disk or for the phone.
      Device.get().paste(text -> Thread.ofVirtual().start(() -> {
         if (!LyricsBook.get().give(want, text)) {
            os.undo("No text to paste", null);
         }
      }));
   }

   private void fromFile(PhoneOS os, LyricsBook.Want want) {
      Device.get().pickFiles("Lyrics", new String[]{"lrc", "txt"}, files -> {
         if (!files.isEmpty() && !LyricsBook.get().give(want, files.get(0))) {
            os.undo("No lyrics in this file", null);
         }
      });
   }

   private void cover(Graphics2D g, BufferedImage cover, float x, float y, float size, float round) {
      Shape shape = Ui.round(x, y, size, size, round);
      if (cover != null) {
         Shape clip = g.getClip();
         g.clip(shape);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(cover, (int)x, (int)y, (int)size, (int)size, null);
         g.setClip(clip);
      } else {
         g.setPaint(new GradientPaint(x, y, new Color(255, 104, 122), x + size, y + size, new Color(190, 40, 120)));
         g.fill(shape);
         noteGlyph(g, x + size * 0.5F, y + size * 0.5F, size * 0.46F, new Color(255, 255, 255, 225));
      }
   }

   private static void slider(Graphics2D g, float x, float y, float w, float at, boolean held) {
      float h = held ? 10.0F : 7.0F;
      float k = Math.max(0.0F, Math.min(1.0F, at));
      g.setColor(new Color(255, 255, 255, 70));
      g.fill(Ui.round(x, y - h * 0.5F, w, h, h * 0.5F));
      g.setColor(new Color(255, 255, 255, 230));
      g.fill(Ui.round(x, y - h * 0.5F, Math.max(h, w * k), h, h * 0.5F));
   }

   private static String clock(double seconds) {
      int s = (int)Math.max(0.0, seconds);
      return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
   }

   // ------------------------------------------------------------------ the remote

   private void remote(Graphics2D g, PhoneOS os) {
      Ui.largeTitle(g, os, "Remote", 164.0F, Ui.LABEL);
      Font f = os.fonts.regular(19.0F);
      Ui.text(g, f, Ui.SECONDARY, Spotify.get().refused() ? "Spotify is not allowed (System Settings," : "Open Spotify on this computer to see it here.", Ui.MARGIN, 204.0F);
      Ui.text(g, f, Ui.SECONDARY, Spotify.get().refused() ? "Privacy & Security, Automation)." : "This remote works for all other players.", Ui.MARGIN, 230.0F);
      float cx = PhoneOS.W * 0.5F;
      this.round(g, cx, 470.0F, 78.0F, MediaRemote.Command.TOGGLE);
      // Play and pause in one sign: which of the two it does is up to the other program.
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 34.0F, 446.0F);
      p.lineTo(cx + 2.0F, 470.0F);
      p.lineTo(cx - 34.0F, 494.0F);
      p.closePath();
      g.setColor(Color.WHITE);
      g.fill(p);
      g.fill(Ui.round(cx + 12.0F, 447.0F, 9.0F, 46.0F, 3.0F));
      g.fill(Ui.round(cx + 28.0F, 447.0F, 9.0F, 46.0F, 3.0F));
      this.round(g, cx - 150.0F, 470.0F, 50.0F, MediaRemote.Command.PREVIOUS);
      skipSign(g, cx - 150.0F, 470.0F, 36.0F, ACCENT, false);
      this.round(g, cx + 150.0F, 470.0F, 50.0F, MediaRemote.Command.NEXT);
      skipSign(g, cx + 150.0F, 470.0F, 36.0F, ACCENT, true);

      Ui.center(g, os.fonts.semibold(19.0F), Ui.LABEL, "Computer's volume", cx, 636.0F);
      this.round(g, cx - 110.0F, 706.0F, 42.0F, MediaRemote.Command.QUIETER);
      this.round(g, cx, 706.0F, 42.0F, MediaRemote.Command.MUTE);
      this.round(g, cx + 110.0F, 706.0F, 42.0F, MediaRemote.Command.LOUDER);
      g.setColor(ACCENT);
      g.fill(Ui.round(cx - 124.0F, 703.0F, 28.0F, 6.0F, 3.0F));
      Icons.PLUS.draw(g, cx + 110.0F, 706.0F, 34.0F, ACCENT);
      Icons.SPEAKER.draw(g, cx, 706.0F, 32.0F, ACCENT);
      g.setStroke(new BasicStroke(3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(cx - 17.0F, 721.0F, cx + 17.0F, 691.0F));
      if (MediaRemote.failed()) {
         Ui.center(g, f, ACCENT, "This computer didn't take the command.", cx, 820.0F);
      }
   }

   private void round(Graphics2D g, float cx, float cy, float r, MediaRemote.Command c) {
      boolean lit = this.flash == c && System.nanoTime() - this.flashNanos < 180_000_000L;
      boolean main = c == MediaRemote.Command.TOGGLE;
      g.setColor(main ? lit ? ACCENT.darker() : ACCENT : lit ? Ui.HANDLE : Ui.FILL);
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      this.hits.add(cx - r, cy - r, r * 2.0F, r * 2.0F, () -> {
         this.flash = c;
         this.flashNanos = System.nanoTime();
         MediaRemote.send(c);
      });
   }

   // ------------------------------------------------------------------ signs

   private static void noteGlyph(Graphics2D g, float cx, float cy, float size, Color c) {
      g.setColor(c);
      float k = size / 30.0F;
      java.awt.geom.Area note = new java.awt.geom.Area(new Ellipse2D.Float(cx - 13.0F * k, cy + 4.0F * k, 11.0F * k, 9.0F * k));
      note.add(new java.awt.geom.Area(new Ellipse2D.Float(cx + 3.0F * k, cy + 1.0F * k, 11.0F * k, 9.0F * k)));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 5.0F * k, cy + 9.0F * k);
      p.lineTo(cx - 5.0F * k, cy - 10.0F * k);
      p.lineTo(cx + 14.0F * k, cy - 14.0F * k);
      p.lineTo(cx + 14.0F * k, cy + 6.0F * k);
      p.lineTo(cx + 11.2F * k, cy + 6.0F * k);
      p.lineTo(cx + 11.2F * k, cy - 7.0F * k);
      p.lineTo(cx - 2.2F * k, cy - 4.0F * k);
      p.lineTo(cx - 2.2F * k, cy + 9.0F * k);
      p.closePath();
      note.add(new java.awt.geom.Area(p));
      // Once for the whole sign: a see-through color would show double where its parts meet.
      g.fill(note);
   }

   /** Three bars that move with time while a song plays. */
   private static void bars(Graphics2D g, float cx, float cy) {
      g.setColor(Color.WHITE);
      double t = System.nanoTime() / 1.0E9;
      for (int i = 0; i < 3; i++) {
         float h = (float)(9.0 + 13.0 * Math.abs(Math.sin(t * (3.1 + i * 0.9) + i * 1.3)));
         g.fill(Ui.round(cx - 14.0F + i * 11.0F, cy + 11.0F - h, 6.0F, h, 2.0F));
      }
   }

   private static void playSign(Graphics2D g, float cx, float cy, float size, Color c, boolean playing) {
      g.setColor(c);
      if (playing) {
         g.fill(Ui.round(cx - size * 0.32F, cy - size * 0.4F, size * 0.22F, size * 0.8F, size * 0.06F));
         g.fill(Ui.round(cx + size * 0.1F, cy - size * 0.4F, size * 0.22F, size * 0.8F, size * 0.06F));
      } else {
         Icons.PLAY.draw(g, cx, cy, size, c);
      }
   }

   private static void skipSign(Graphics2D g, float cx, float cy, float size, Color c, boolean next) {
      g.setColor(c);
      float s = next ? 1.0F : -1.0F;
      Path2D.Float p = new Path2D.Float();
      for (int i = 0; i < 2; i++) {
         float x = cx + s * size * (i * 0.44F - 0.5F);
         p.moveTo(x, cy - size * 0.32F);
         p.lineTo(x + s * size * 0.46F, cy);
         p.lineTo(x, cy + size * 0.32F);
         p.closePath();
      }

      g.fill(p);
      g.fill(Ui.round(cx + s * size * 0.44F - size * 0.05F, cy - size * 0.32F, size * 0.1F, size * 0.64F, size * 0.03F));
   }

   private static void shuffleSign(Graphics2D g, float cx, float cy, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      for (int s = -1; s <= 1; s += 2) {
         p.moveTo(cx - 14.0F, cy - s * 8.0F);
         p.curveTo(cx - 2.0F, cy - s * 8.0F, cx, cy + s * 8.0F, cx + 13.0F, cy + s * 8.0F);
         p.moveTo(cx + 8.0F, cy + s * 8.0F - 5.0F);
         p.lineTo(cx + 13.0F, cy + s * 8.0F);
         p.lineTo(cx + 8.0F, cy + s * 8.0F + 5.0F);
      }

      g.draw(p);
   }

   private static void repeatSign(Graphics2D g, PhoneOS os, float cx, float cy, MusicPlayer.Repeat repeat) {
      Color c = repeat == MusicPlayer.Repeat.OFF ? new Color(255, 255, 255, 80) : Color.WHITE;
      g.setColor(c);
      g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      for (int s = -1; s <= 1; s += 2) {
         p.moveTo(cx - s * 14.0F, cy - s * 1.0F);
         p.curveTo(cx - s * 14.0F, cy - s * 8.0F, cx - s * 11.0F, cy - s * 9.0F, cx - s * 6.0F, cy - s * 9.0F);
         p.lineTo(cx + s * 12.0F, cy - s * 9.0F);
         p.moveTo(cx + s * 7.0F, cy - s * 9.0F - 5.0F);
         p.lineTo(cx + s * 12.0F, cy - s * 9.0F);
         p.lineTo(cx + s * 7.0F, cy - s * 9.0F + 5.0F);
      }

      g.draw(p);
      if (repeat == MusicPlayer.Repeat.ONE) {
         Ui.center(g, os.fonts.bold(15.0F), c, "1", cx, cy + 5.5F);
      }
   }

   // ------------------------------------------------------------------ input

   private void slide(float x) {
      if (this.drag == Drag.TIME) {
         this.seeking = Math.max(0.0F, Math.min(1.0F, (x - LINE_X) / LINE_W));
      } else {
         MusicPlayer.get().setVolume((x - VOLUME_X) / VOLUME_W);
      }

      this.hits.bump();
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.drag = Drag.NONE;
      this.moved = false;
      this.pressX = x;
      this.pressY = this.lastY = y;
      Deck deck = this.deck();
      if (this.hits.press(x, y)) {
         return false;
      }

      if (deck != null && this.words && y > LyricsView.TOP && y < this.view.bottom()) {
         this.drag = Drag.WORDS;
      } else if (deck == null) {
         this.drag = this.tab < 2 ? Drag.LIST : Drag.NONE;
         if (this.editing && x > PhoneOS.W - 62.0F && this.songAt(y, false) != null) {
            this.drag = Drag.MOVE;
            this.held = this.songAt(y, false);
            this.hits.bump();
         }
      } else if (Math.abs(y - this.lineY) < 30.0F && deck.duration() > 0.0) {
         this.drag = Drag.TIME;
         this.slide(x);
      } else if (Math.abs(y - this.volumeY) < 34.0F && x < VOLUME_X + VOLUME_W + 12.0F) {
         this.drag = Drag.VOLUME;
         this.slide(x);
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.drag == Drag.MOVE) {
         MusicPlayer.Song to = this.songAt(y, true);
         if (to != null && to != this.held) {
            MusicPlayer.get().move(this.shown(), this.held, to);
         }
      } else if (this.drag == Drag.LIST || this.drag == Drag.WORDS) {
         this.moved |= Math.hypot(x - this.pressX, y - this.pressY) > TAP_SLOP;
         if (this.moved) {
            if (this.drag == Drag.WORDS) {
               this.view.scroll(this.lastY - y);
            } else {
               this.scroll += this.lastY - y;
            }

            this.lastY = y;
            this.hits.bump();
         }
      } else if (this.drag != Drag.NONE) {
         this.slide(x);
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      Drag was = this.drag;
      this.drag = Drag.NONE;
      this.held = null;
      if (was == Drag.LIST && !this.moved) {
         this.tapList(x, y, os);
      } else if (was == Drag.WORDS && !this.moved) {
         Deck d = this.deck();
         double at = this.view.timeAt(y);
         if (d != null && at >= 0.0) {
            d.seek(at);
            this.view.follow();
         }
      } else if (was == Drag.TIME) {
         Deck d = this.deck();
         if (d != null) {
            d.seek(this.seeking * d.duration());
         }

         this.seeking = -1.0F;
      } else if (was == Drag.VOLUME) {
         MusicPlayer.get().volumeChosen();
      }

      this.hits.bump();
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.words) {
         this.view.scroll((float)(-amount * 60.0));
         this.hits.bump();
      } else if (!this.big && this.tab < 2) {
         this.scroll -= (float)(amount * 60.0);
         this.hits.bump();
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      Deck deck = this.deck();
      if (key == Keys.SPACE && (deck != null || MusicPlayer.get().current() != null)) {
         if (deck != null) {
            deck.toggle();
         } else {
            MusicPlayer.get().toggle();
         }

         return true;
      }

      return false;
   }

   @Override
   public boolean back(PhoneOS os) {
      this.hits.bump();
      if (this.words) {
         this.words = false;
         return true;
      } else if (this.big) {
         this.big = false;
         return true;
      } else if (this.editing) {
         this.editing = false;
         return true;
      } else if (this.tab == 1 && this.open != null) {
         this.open = null;
         this.scroll = 0.0F;
         return true;
      }

      return false;
   }

   @Override
   public boolean darkStatusBar() {
      return this.deck() != null;
   }

   @Override
   public int stateHash() {
      MusicPlayer music = MusicPlayer.get();
      Deck deck = this.deck();
      int h = this.hits.revision() * 31 + music.revision() + this.tab * 7;
      if (this.tab == 2) {
         h = h * 31 + Spotify.get().revision() * 2 + (Spotify.get().settled() ? 1 : 0);
      }

      boolean lit = System.nanoTime() - this.flashNanos < 400_000_000L;
      boolean on = deck != null ? deck.playing() : music.playing() && this.tab < 2;
      // The bars, the time line and the words move on their own.
      long step = on && deck == null ? 60_000_000L : on || lit ? 100_000_000L : 0L;
      if (this.words && deck != null) {
         h = h * 31 + LyricsBook.get().revision();
         step = this.view.moving() ? 25_000_000L : step;
      }

      return step == 0L ? h * 2 + (MediaRemote.failed() ? 1 : 0) : h * 31 + (int)(System.nanoTime() / step);
   }
}
