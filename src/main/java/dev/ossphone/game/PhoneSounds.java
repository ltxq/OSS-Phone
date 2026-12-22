package dev.ossphone.game;

import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.os.Tones;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/** Rings, alerts and taps, made of the game's own sounds. Everything is played from the game's tick. */
final class PhoneSounds {
   private static final int PREVIEW_TICKS = 100;

   interface Player {
      void play(String sound, float volume, float pitch);
   }

   private record Start(Tones.Tone tone, float volume, boolean preview) {
   }

   private final Player player;
   private final GameMusic disc = new GameMusic(SoundSource.MASTER);
   private final ConcurrentLinkedQueue<Start> starts = new ConcurrentLinkedQueue<>();
   private final java.util.ArrayList<int[]> clocks = new java.util.ArrayList<>();
   private final java.util.ArrayList<Start> playing = new java.util.ArrayList<>();
   private int ringTick = -1;
   private Start preview;
   private int previewTick;
   private volatile long shakeUntil;

   PhoneSounds(Player player) {
      this.player = player;
   }

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   /** Any thread: something arrived for this app. */
   void alert(String app) {
      // A call that comes in rings instead.
      if (app.equals("settings") || app.equals("phone") && Comms.get().callState() == Comms.CallState.RINGING || cfg().soundMode() == OssConfig.SILENT) {
         return;
      }

      if (cfg().soundMode() == OssConfig.VIBRATE) {
         this.shakeUntil = System.currentTimeMillis() + 450L;
         this.starts.add(new Start(Tones.BUZZ, 1.0F, false));
      } else {
         this.starts.add(new Start(cfg().tone(app.equals("messages") ? "message" : "alert"), cfg().loudness("alert"), false));
      }
   }

   void tap() {
      if (cfg().soundMode() == OssConfig.RING) {
         this.starts.add(new Start(cfg().tone("tap"), cfg().loudness("tap"), false));
      }
   }

   /** Lets the player hear a tone while choosing; null stops. */
   void preview(Tones.Tone tone, float volume) {
      this.starts.add(new Start(tone == null ? Tones.NONE : tone, volume, true));
   }

   /** 0 to 1: how much the phone shakes now. */
   float shaking() {
      if (cfg().soundMode() == OssConfig.SILENT) {
         return 0.0F;
      }

      return System.currentTimeMillis() < this.shakeUntil ? 1.0F : 0.0F;
   }

   /** Game thread, 20 times a second. */
   void tick(Minecraft mc) {
      Start next;
      while ((next = this.starts.poll()) != null) {
         if (next.preview) {
            this.preview = next.tone == Tones.NONE ? null : next;
            this.previewTick = 0;
         } else {
            this.playing.add(next);
            this.clocks.add(new int[1]);
         }
      }

      for (int i = this.playing.size() - 1; i >= 0; i--) {
         if (!this.step(this.playing.get(i).tone, this.playing.get(i).volume, this.clocks.get(i)[0]++, false)) {
            this.playing.remove(i);
            this.clocks.remove(i);
         }
      }

      String song = null;
      float loud = 0.0F;
      Comms comms = Comms.get();
      if (comms.callState() == Comms.CallState.RINGING && !comms.hushed() && cfg().soundMode() != OssConfig.SILENT) {
         this.preview = null;
         this.ringTick++;
         if (this.ringTick % 30 < 10) {
            this.shakeUntil = System.currentTimeMillis() + 80L;
         }

         UUID peer = comms.callPeer();
         boolean ring = cfg().soundMode() == OssConfig.RING;
         Tones.Tone tone = ring ? cfg().ringtone(peer) : Tones.BUZZ;
         loud = ring ? cfg().loudness("ring") : 1.0F;
         song = tone.disc();
         this.step(tone, loud, this.ringTick, true);
      } else {
         this.ringTick = -1;
         if (this.preview != null) {
            song = this.preview.tone.disc();
            loud = this.preview.volume;
            this.step(this.preview.tone, loud, this.previewTick, false);
            if (++this.previewTick > PREVIEW_TICKS) {
               this.preview = null;
            }
         }
      }

      this.disc.want(loud > 0.0F ? song : null, loud);
      this.disc.tick(mc);
   }

   /** Plays the notes due at this tick; false once there are none left. */
   private boolean step(Tones.Tone tone, float volume, int tick, boolean again) {
      int t = again && tone.every() > 0 ? tick % tone.every() : tick;
      boolean more = false;
      for (Tones.Note note : tone.notes()) {
         if (note.at() == t && volume > 0.0F) {
            this.player.play(note.sound(), note.volume() * volume, note.pitch());
         }

         more |= note.at() > t;
      }

      return more;
   }
}
