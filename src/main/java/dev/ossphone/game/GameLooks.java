package dev.ossphone.game;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ossphone.os.Device;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Pictures of the game for the phone's own drawing: the player's skin, and blocks from the resource packs in use. */
final class GameLooks {
   private static final long AGAIN_MS = 2000L;
   private final Map<String, BufferedImage> textures = new ConcurrentHashMap<>();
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
      if (!(mc.player instanceof AbstractClientPlayer player)) {
         return;
      }

      PlayerSkin look = player.getSkin();
      Identifier id = look.body().texturePath();
      if (id.equals(this.skinId)) {
         return;
      }

      BufferedImage image = null;
      // A skin from Mojang lives in the game's memory; the default ones are files of the game.
      if (mc.getTextureManager().getTexture(id) instanceof DynamicTexture t && t.getPixels() != null) {
         image = copy(t.getPixels());
      } else {
         image = read(mc, id);
      }

      if (image != null) {
         this.skinId = id;
         this.skin = new Device.Skin(image, look.model() == PlayerModelType.SLIM);
      }
   }

   /** "block/stone". From any thread; null for now if it was not read yet. */
   BufferedImage texture(String name) {
      BufferedImage image = this.textures.get(name);
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> {
         // Another resource pack: read everything again.
         Object now = mc.getResourceManager().listPacks().map(p -> p.packId()).toList();
         if (!now.equals(this.pack)) {
            this.pack = now;
            this.textures.clear();
         }

         if (!this.textures.containsKey(name)) {
            BufferedImage read = read(mc, Identifier.withDefaultNamespace("textures/" + name + ".png"));
            if (read != null) {
               this.textures.put(name, read);
            }
         }
      });
      return image;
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
            out.setRGB(x, y, from.getPixel(x, y));
         }
      }

      return out;
   }
}
