package dev.ossphone.camera;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
//? if >=1.21 {
import net.minecraft.client.sounds.JOrbisAudioStream;
//?}
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The sound of a video. What comes out of the loudspeakers cannot be recorded on every computer, so this notes which
 * sounds the game plays, where and how loud, and mixes the same sounds again when the video is done. Nothing else on
 * the computer gets into it; the player's own voice is added by the page, and only if they switched that on.
 */
final class GameSound implements SoundEventListener {
   static final int RATE = 44100;
   private static final int MOST = 6000;

   private static final class Played {
      final SoundInstance what;
      final Identifier file;
      final long at;
      final float pitch;
      final float range;
      final boolean loops;
      /** Loudness left and right, one pair for each tick from the start on. */
      final List<float[]> gains = new ArrayList<>();
      boolean wasActive;
      /** Stopped by the game before its end. */
      long stopped = -1L;

      Played(SoundInstance what, Identifier file, long at, float pitch, float range, boolean loops) {
         this.what = what;
         this.file = file;
         this.at = at;
         this.pitch = pitch;
         this.range = range;
         this.loops = loops;
      }
   }

   private final List<Played> all = new ArrayList<>();
   private final Map<SoundInstance, Played> running = new IdentityHashMap<>();
   private long begin;

   void start() {
      this.begin = System.nanoTime();
      Minecraft.getInstance().getSoundManager().addListener(this);
   }

   /** Game thread. */
   void stop() {
      Minecraft.getInstance().getSoundManager().removeListener(this);
      this.running.clear();
   }

   private long now() {
      return System.nanoTime() - this.begin;
   }

   @Override
   //? if >=26.4 {
   /*public void onPlaySound(SoundInstance what, WeighedSoundEvents events, float range, boolean loaded) {
   *///?} elif >=1.21 {
   public void onPlaySound(SoundInstance what, WeighedSoundEvents events, float range) {
   //?} else {
   /*public void onPlaySound(SoundInstance what, WeighedSoundEvents events) {
      float range = Math.max(what.getVolume(), 1.0F) * what.getSound().getAttenuationDistance();
   *///?}
      // The phone's own clicks are not part of the scene.
      //? if >=1.21.6 {
      if (this.all.size() >= MOST || what.getSource() == SoundSource.UI || what.getSource() == SoundSource.MASTER) {
      //?} else {
      /*if (this.all.size() >= MOST || what.getSource() == SoundSource.MASTER) {
      *///?}
         return;
      }

      try {
         float pitch = Math.max(0.5F, Math.min(2.0F, what.getPitch()));
         Played p = new Played(what, what.getSound().getPath(), this.now() + what.getDelay() * 50_000_000L, pitch, range, what.isLooping() && what.getDelay() == 0);
         p.gains.add(this.gain(p));
         this.all.add(p);
         this.running.put(what, p);
      } catch (RuntimeException e) {
         // A sound of another mod that says nothing about itself.
      }
   }

   /** Game thread, every tick. */
   void tick() {
      var sounds = Minecraft.getInstance().getSoundManager();
      this.running.values().removeIf(p -> {
         if (sounds.isActive(p.what)) {
            p.wasActive = true;
         } else if (p.wasActive) {
            p.stopped = this.now();
            return true;
         } else if (this.now() - p.at > 1_500_000_000L && !p.loops) {
            return true;
         }

         try {
            p.gains.add(this.gain(p));
         } catch (RuntimeException e) {
            return true;
         }

         return false;
      });
   }

   private float[] gain(Played p) {
      SoundInstance s = p.what;
      Minecraft mc = Minecraft.getInstance();
      float v = Math.max(0.0F, Math.min(1.0F, s.getVolume())) * mc.options.getSoundSourceVolume(s.getSource());
      if (s.getAttenuation() == SoundInstance.Attenuation.NONE || p.range <= 0.0F || Float.isInfinite(p.range)) {
         return new float[]{v, v};
      }

      //? if >=1.21 {
      var ear = mc.getSoundManager().getListenerTransform();
      //?} else {
      /*Ear ear = new Ear(mc.gameRenderer.getMainCamera().getPosition(), new Vec3(mc.gameRenderer.getMainCamera().getLeftVector().negate(new org.joml.Vector3f())));
      *///?}
      Vec3 way = s.isRelative() ? new Vec3(s.getX(), s.getY(), s.getZ()) : new Vec3(s.getX(), s.getY(), s.getZ()).subtract(ear.position());
      double d = way.length();
      v *= (float)Math.max(0.0, 1.0 - d / p.range);
      double side = 0.0;
      if (d > 0.3 && !s.isRelative()) {
         side = -way.dot(ear.right()) / d;
      }

      // Both ears hear everything, the nearer one more of it.
      return new float[]{v * (float)Math.sqrt(0.5 + 0.38 * side) * 1.2F, v * (float)Math.sqrt(0.5 - 0.38 * side) * 1.2F};
   }

   //? if <1.21 {
   /*private record Ear(Vec3 position, Vec3 right) {
   }

   *///?}
   private record Pcm(float[] left, float[] right, float rate) {
   }

   private static Pcm decode(Identifier file, int most) {
      //? if >=1.21 {
      try (InputStream in = Minecraft.getInstance().getResourceManager().open(file); JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
      //?} else {
      /*try (InputStream in = Minecraft.getInstance().getResourceManager().open(file); com.mojang.blaze3d.audio.OggAudioStream ogg = new com.mojang.blaze3d.audio.OggAudioStream(in)) {
      *///?}
         boolean stereo = ogg.getFormat().getChannels() == 2;
         it.unimi.dsi.fastutil.floats.FloatArrayList all = new it.unimi.dsi.fastutil.floats.FloatArrayList();
         //? if >=1.21 {
         while (all.size() < (long)most * (stereo ? 2 : 1) && ogg.readChunk(all::add)) {
         }
         //?} else {
         /*while (all.size() < (long)most * (stereo ? 2 : 1)) {
            java.nio.ByteBuffer some = ogg.read(1 << 16);
            if (!some.hasRemaining()) {
               break;
            }

            java.nio.ShortBuffer s = some.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer();
            while (s.hasRemaining()) {
               all.add(s.get() / 32768.0F);
            }
         }
         *///?}

         if (!stereo) {
            float[] one = all.toFloatArray();
            return new Pcm(one, one, ogg.getFormat().getSampleRate());
         }

         float[] l = new float[all.size() / 2];
         float[] r = new float[l.length];
         for (int i = 0; i < l.length; i++) {
            l[i] = all.getFloat(2 * i);
            r[i] = all.getFloat(2 * i + 1);
         }

         return new Pcm(l, r, ogg.getFormat().getSampleRate());
      } catch (java.io.IOException | RuntimeException e) {
         return null;
      }
   }

   /** 16 bit stereo, lowest byte first; null if nothing was to be heard. Not for the game's thread. */
   byte[] mix(double secs) {
      int n = (int)Math.min(Integer.MAX_VALUE / 8, Math.max(0L, Math.round(secs * RATE)));
      float[] left = new float[n];
      float[] right = new float[n];
      Map<Identifier, Pcm> decoded = new HashMap<>();
      boolean any = false;
      for (Played p : this.all) {
         int from = (int)(p.at / 1.0E9 * RATE);
         if (from >= n) {
            continue;
         }

         Pcm pcm = decoded.computeIfAbsent(p.file, f -> decode(f, (int)(n * 2L)));
         if (pcm == null || pcm.left.length < 2) {
            continue;
         }

         double step = p.pitch * pcm.rate / RATE;
         long natural = p.loops ? n : (long)((pcm.left.length - 1) / step);
         long cut = p.stopped < 0L ? Long.MAX_VALUE : (p.stopped - p.at) * RATE / 1_000_000_000L;
         int count = (int)Math.min(n - from, Math.min(natural, cut));
         double perTick = RATE / 20.0;
         int last = p.gains.size() - 1;
         for (int i = 0; i < count; i++) {
            double at = i * step;
            if (p.loops) {
               at %= pcm.left.length - 1;
            }

            int k = (int)at;
            float f = (float)(at - k);
            double tick = i / perTick;
            int t = Math.min(last, (int)tick);
            int u = Math.min(last, t + 1);
            float tf = (float)(tick - Math.floor(tick));
            float[] a = p.gains.get(t);
            float[] b = p.gains.get(u);
            // No click where a sound was stopped.
            float fade = Math.min(1.0F, (count - i) / 400.0F);
            left[from + i] += (pcm.left[k] * (1.0F - f) + pcm.left[k + 1] * f) * (a[0] * (1.0F - tf) + b[0] * tf) * fade;
            right[from + i] += (pcm.right[k] * (1.0F - f) + pcm.right[k + 1] * f) * (a[1] * (1.0F - tf) + b[1] * tf) * fade;
         }

         any |= count > 0;
      }

      if (!any) {
         return null;
      }

      byte[] out = new byte[n * 4];
      for (int i = 0; i < n; i++) {
         put(out, i * 4, left[i]);
         put(out, i * 4 + 2, right[i]);
      }

      return out;
   }

   private static void put(byte[] out, int at, float v) {
      // Many sounds at once get softer at the top instead of breaking.
      float a = Math.abs(v);
      if (a > 0.8F) {
         v = Math.signum(v) * (0.8F + 0.2F * (1.0F - (float)Math.exp((0.8F - a) / 0.2F)));
      }

      int s = Math.round(v * 32767.0F);
      out[at] = (byte)s;
      out[at + 1] = (byte)(s >> 8);
   }
}
