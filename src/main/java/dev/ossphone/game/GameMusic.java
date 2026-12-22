package dev.ossphone.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Music from the game for an app on the phone, as loud as the player set jukeboxes. */
final class GameMusic {
   private static final long KEEP = 700_000_000L;
   private volatile String wanted;
   private volatile float volume;
   private volatile long asked;
   private Song song;
   private long retry;
   private final SoundSource source;

   GameMusic() {
      this(SoundSource.RECORDS);
   }

   GameMusic(SoundSource source) {
      this.source = source;
   }

   /** From any thread. */
   void want(String name, float volume) {
      this.wanted = name;
      this.volume = volume;
      this.asked = System.nanoTime();
   }

   /** On the game thread. */
   void tick(Minecraft mc) {
      String name = System.nanoTime() - this.asked < KEEP ? this.wanted : null;
      if (this.song != null) {
         this.song.want = this.song.name.equals(name) ? this.volume : 0.0F;
         if (this.song.isStopped() || !mc.getSoundManager().isActive(this.song)) {
            this.song = null;
         }
      }

      if (this.song == null && name != null && System.nanoTime() - this.retry > 0L) {
         // With the sound turned off nothing starts: not again every tick.
         this.retry = System.nanoTime() + 2_000_000_000L;
         mc.getMusicManager().stopPlaying();
         this.song = new Song(name, this.volume, this.source);
         mc.getSoundManager().play(this.song);
      }
   }

   private static final class Song extends AbstractTickableSoundInstance {
      private final String name;
      private float want;

      private Song(String name, float volume, SoundSource source) {
         super(SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(name)), source, RandomSource.create());
         this.name = name;
         this.want = volume;
         this.volume = volume;
         this.looping = true;
         this.delay = 0;
         this.relative = true;
         this.attenuation = SoundInstance.Attenuation.NONE;
      }

      @Override
      public void tick() {
         this.volume += (this.want - this.volume) * 0.22F;
         if (this.want <= 0.0F && this.volume < 0.02F) {
            this.stop();
         }
      }
   }
}
