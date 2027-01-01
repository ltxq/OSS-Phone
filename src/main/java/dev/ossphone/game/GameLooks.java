package dev.ossphone.game;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ossphone.mc.Mc;
import dev.ossphone.os.Device;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/** Pictures of the game for the phone's own drawing: the player's skin, and blocks from the resource packs in use. */
final class GameLooks {
   private static final long AGAIN_MS = 2000L;
   private final Map<String, BufferedImage> textures = new ConcurrentHashMap<>();
   /** What was asked for, also what the packs do not have. */
   private final Set<String> asked = ConcurrentHashMap.newKeySet();
   private final AtomicInteger coming = new AtomicInteger();
   private static final ExecutorService READER = Executors.newSingleThreadExecutor(job -> {
      Thread t = new Thread(job, "OSS Phone pictures");
      t.setDaemon(true);
      t.setPriority(Thread.MIN_PRIORITY + 1);
      return t;
   });
   private volatile long askedPacks;
   private Object pack;
   private volatile Device.Skin skin;
   private Identifier skinId;
   private volatile long askedSkin;

   /** From any thread. Null for now if it was not read yet. */
   Device.Skin skin() {
      long now = System.currentTimeMillis();
      if (now - this.askedSkin > (this.skin == null ? 200L : AGAIN_MS)) {
         this.askedSkin = now;
         Minecraft mc = Minecraft.getInstance();
         mc.execute(() -> this.readSkin(mc));
      }

      return this.skin;
   }

   private void readSkin(Minecraft mc) {
      AbstractClientPlayer player = mc.player;
      if (player == null) {
         return;
      }

      PlayerSkin look = player.getSkin();
      Identifier id = look.body().texturePath();
      if (id.equals(this.skinId)) {
         return;
      }

      BufferedImage image = null;
      // A skin from Mojang lives in the game's memory; the default ones are files of the game.
      //? if >=26.4 {
      /*if (mc.getResourceManager().getResource(id).isPresent()) {
         image = read(mc, id);
      } else {
         // Only on the graphics card: it comes back some frames later.
         this.skinId = id;
         dev.ossphone.mc.Mc.picture(id, got -> {
            if (id.equals(this.skinId)) {
               this.skin = new Device.Skin(got, look.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM);
            }
         });
      }
      *///?} elif >=1.21.4 {
      if (mc.getTextureManager().getTexture(id) instanceof net.minecraft.client.renderer.texture.DynamicTexture t && t.getPixels() != null) {
         image = copy(t.getPixels());
      } else {
         image = read(mc, id);
      }
      //?} else {
      /*if (mc.getTextureManager().getTexture(id) instanceof net.minecraft.client.renderer.texture.HttpTexture t) {
         // Until it has arrived one of the default ones is there.
         image = ((dev.ossphone.mixin.HttpTextureAccessor)t).ossphone$uploaded() ? dev.ossphone.mc.Mc.picture(t) : null;
      } else {
         image = read(mc, id);
      }
      *///?}

      if (image != null) {
         this.skinId = id;
         this.skin = new Device.Skin(image, look.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM);
      }
   }

   /** "block/stone". From any thread; null for now if it was not read yet. */
   BufferedImage texture(String name) {
      this.lookAtPacks();
      BufferedImage image = this.textures.get(name);
      if (image == null && this.asked.add(name)) {
         // Unpacking dozens of pictures on the game's own thread would hold it up.
         this.coming.incrementAndGet();
         READER.execute(() -> {
            try {
               BufferedImage read = read(Minecraft.getInstance(), Mc.id("textures/" + name + ".png"));
               if (read != null) {
                  this.textures.put(name, read);
               }
            } finally {
               this.coming.decrementAndGet();
            }
         });
      }

      return image;
   }

   int coming() {
      return this.coming.get();
   }

   /** Another resource pack: everything is read again. */
   private void lookAtPacks() {
      long now = System.currentTimeMillis();
      if (now - this.askedPacks < AGAIN_MS) {
         return;
      }

      this.askedPacks = now;
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> {
         Object packs = mc.getResourceManager().listPacks().map(p -> p.packId()).toList();
         if (this.pack != null && !packs.equals(this.pack)) {
            this.textures.clear();
            this.asked.clear();
         }

         this.pack = packs;
      });
   }

   private static BufferedImage read(Minecraft mc, Identifier id) {
      try (InputStream in = mc.getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
         return copy(image);
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   private static BufferedImage copy(NativeImage from) {
      BufferedImage out = new BufferedImage(from.getWidth(), from.getHeight(), BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < from.getHeight(); y++) {
         for (int x = 0; x < from.getWidth(); x++) {
            //? if >=1.21.2 {
            out.setRGB(x, y, from.getPixel(x, y));
            //?} else {
            /*int c = from.getPixelRGBA(x, y);
            out.setRGB(x, y, c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255);
            *///?}
         }
      }

      return out;
   }
}
