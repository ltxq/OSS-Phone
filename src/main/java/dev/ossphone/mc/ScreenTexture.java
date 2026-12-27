package dev.ossphone.mc;

import com.mojang.blaze3d.platform.NativeImage;
//? if >=1.21.5 {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
//?}
//? if >=1.21.6 {
import com.mojang.renderpearl.api.textures.GpuTexture;
//?}
//? if >=26.4 {
/*import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.TextureHandle;
*///?} else {
import net.minecraft.client.renderer.texture.AbstractTexture;
//?}
//? if >=26.2 {
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
//?}
//? if >=26.2 <26.4 {
import com.mojang.renderpearl.backend.opengl.GlTexture;
//?}
//? if >=1.21.5 <26.2 {
/*import com.mojang.blaze3d.textures.TextureFormat;
*///?}

/** The phone display on the GPU: recreated when the drawing size changes; trilinear filtering. */
//? if >=26.4 {
/*public final class ScreenTexture implements TextureHandle {
   private GpuTexture texture;
   private GpuTextureView textureView;
   private GpuSampler sampler;
*///?} else {
public final class ScreenTexture extends AbstractTexture {
//?}
   private final int mips;
   private int w;
   private int h;

   public ScreenTexture(int mips) {
      this.mips = mips;
   }

   //? if >=26.4 {
   /*@Override
   public GpuTextureView textureView() {
      return this.textureView;
   }

   @Override
   public GpuSampler sampler() {
      return this.sampler;
   }

   public void close() {
      if (this.textureView != null) {
         this.textureView.close();
         this.texture.close();
         this.textureView = null;
         this.texture = null;
      }
   }
   *///?}

   //? if <1.21.6 {
   /*/^* The game sets this again for whatever it draws: without the smaller levels a small phone flickers. ^/
   @Override
   public void setFilter(boolean smooth, boolean mipmaps) {
   }
   *///?}

   //? if >=1.21.4 <1.21.6 {
   /*@Override
   public void setFilter(net.minecraft.util.TriState smooth, boolean mipmaps) {
   }
   *///?}

   //? if <1.21.4 {
   /*/^* There is no file to load it from. ^/
   @Override
   public void load(net.minecraft.server.packs.resources.ResourceManager from) {
   }
   *///?}

   //? if >=1.21.6 <1.21.11 {
   /*/^* The game turns the smaller levels off for whatever it draws: without them a small phone flickers. ^/
   @Override
   public void setUseMipmaps(boolean on) {
   }
   *///?}

   /** The game finds it under this name from now on. It has to have its first picture. */
   public void register(net.minecraft.resources.Identifier id) {
      var textures = net.minecraft.client.Minecraft.getInstance().getTextureManager();
      //? if >=26.4 {
      /*textures.registerProvider(id, new net.minecraft.client.renderer.texture.ExternalTextureProvider(this, (name, folder) -> {
      }));
      *///?} else {
      textures.register(id, this);
      //?}
   }

   /** Not used again. */
   public void drop(net.minecraft.resources.Identifier id) {
      net.minecraft.client.Minecraft.getInstance().getTextureManager().release(id);
      //? if >=26.4 {
      /*this.close();
      *///?}
   }

   /** {@code runs}: the rows that changed (first, after the last, and so on). A new texture gets all of them. */
   public void upload(int width, int height, NativeImage[] levels, int[] runs) {
      //? if <1.21.5 {
      /*boolean fresh = this.w != width || this.h != height;
      this.bind();
      if (fresh) {
         this.w = width;
         this.h = height;
         Gl.room(width, height, this.mips);
         runs = new int[]{0, height};
      }

      for (int i = 0; i < this.mips; i++) {
         NativeImage img = levels[i];
         for (int r = 0; r < runs.length; r += 2) {
            int from = runs[r] >> i;
            int to = dev.ossphone.render.ScreenCanvas.levelEnd(runs[r + 1], height, img.getHeight(), i);
            if (to > from) {
               Gl.rows(i, from, img.getWidth(), to - from, Mc.address(img) + (long)from * img.getWidth() * 4L);
            }
         }
      }
      *///?} else {
      GpuDevice device = RenderSystem.getDevice();
      boolean fresh = this.texture == null || this.w != width || this.h != height;
      if (fresh) {
         //? if >=26.2 {
         //? if >=26.4 {
         /*this.close();
         *///?} else {
         this.releaseTextures();
         //?}
         //?} else {
         /*//? if >=1.21.6 {
         if (this.textureView != null) {
            this.textureView.close();
         }
         //?}

         if (this.texture != null) {
            this.texture.close();
         }

         *///?}
         this.w = width;
         this.h = height;
         this.texture = device.createTexture(
            //? if >=26.2 {
            () -> "ossphone screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, this.mips
            //?} elif <1.21.6 {
            /*() -> "ossphone screen", TextureFormat.RGBA8, width, height, this.mips
            *///?} else {
            /*() -> "ossphone screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, this.mips
            *///?}
         );
         //? if >=1.21.6 {
         this.textureView = device.createTextureView(this.texture);
         //?}
         //? if >=1.21.11 {
         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
         //?} else {
         /*this.texture.setAddressMode(com.mojang.blaze3d.textures.AddressMode.CLAMP_TO_EDGE);
         this.texture.setTextureFilter(FilterMode.LINEAR, true);
         *///?}
      }

      if (fresh) {
         runs = new int[]{0, height};
      }

      //? if >=26.4 {
      /*boolean gl = device.getDeviceInfo().backendName().startsWith("OpenGL");
      *///?} elif >=26.2 {
      boolean gl = this.texture instanceof GlTexture;
      //?}
      for (int i = 0; i < this.mips; i++) {
         NativeImage img = levels[i];
         for (int r = 0; r < runs.length; r += 2) {
            int from = runs[r] >> i;
            int to = dev.ossphone.render.ScreenCanvas.levelEnd(runs[r + 1], height, img.getHeight(), i);
            if (to > from) {
               //? if >=26.2 {
               java.nio.ByteBuffer rows = org.lwjgl.system.MemoryUtil.memByteBuffer(img.getPointer() + (long)from * img.getWidth() * 4L, (to - from) * img.getWidth() * 4);
               var encoder = device.createCommandEncoder();
               if (gl) {
                  encoder.writeToTexture(this.texture, rows, i, 0, 0, from, img.getWidth(), to - from);
               } else {
                  // On Vulkan the game's own call may read from a place that is not divisible by a pixel's four bytes: rows of
                  // up to 512 KB share a block with whatever else is on its way to the graphics card. That is not allowed, and
                  // the smaller levels, which get mixed in when the phone is small on the screen, then come out wrong.
                  encoder.copyBufferToTexture(
                     encoder.transientMemory().uploadStaging(rows, 4L, GpuBuffer.USAGE_COPY_SRC), 0, 0, img.getWidth(), to - from, this.texture, 0, from, img.getWidth(), to - from, i, 0
                  );
               }
               //?} elif <1.21.6 {
               /*device.createCommandEncoder().writeToTexture(this.texture, img, i, 0, from, img.getWidth(), to - from, 0, from);
               *///?} else {
               /*device.createCommandEncoder().writeToTexture(this.texture, img, i, 0, 0, from, img.getWidth(), to - from, 0, from);
               *///?}
            }
         }
      }
      //?}
   }
}
