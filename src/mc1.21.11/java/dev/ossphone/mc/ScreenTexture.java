package dev.ossphone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** The phone display on the GPU (1.21.11): recreated when the drawing size changes; trilinear filtering. */
public final class ScreenTexture extends AbstractTexture {
   private final int mips;
   private int w;
   private int h;

   public ScreenTexture(int mips) {
      this.mips = mips;
   }

   public void upload(int width, int height, NativeImage[] levels) {
      GpuDevice device = RenderSystem.getDevice();
      if (this.texture == null || this.w != width || this.h != height) {
         if (this.textureView != null) {
            this.textureView.close();
         }

         if (this.texture != null) {
            this.texture.close();
         }

         this.w = width;
         this.h = height;
         this.texture = device.createTexture(
            () -> "ossphone screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, width, height, 1, this.mips
         );
         this.textureView = device.createTextureView(this.texture);
         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
      }

      for (int i = 0; i < this.mips; i++) {
         NativeImage img = levels[i];
         device.createCommandEncoder().writeToTexture(this.texture, img, i, 0, 0, 0, img.getWidth(), img.getHeight(), 0, 0);
      }
   }
}
