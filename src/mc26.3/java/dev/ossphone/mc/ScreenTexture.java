package dev.ossphone.mc;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;

/** The phone display on the GPU: recreated when the drawing size changes; trilinear filtering. */
public final class ScreenTexture extends AbstractTexture {
   private final int mips;
   private int w;
   private int h;

   public ScreenTexture(int mips) {
      this.mips = mips;
   }

   /** {@code runs}: the rows that changed (first, after the last, and so on). A new texture gets all of them. */
   public void upload(int width, int height, NativeImage[] levels, int[] runs) {
      GpuDevice device = RenderSystem.getDevice();
      boolean fresh = this.texture == null || this.w != width || this.h != height;
      if (fresh) {
         this.releaseTextures();
         this.w = width;
         this.h = height;
         this.texture = device.createTexture(
            () -> "ossphone screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, this.mips
         );
         this.textureView = device.createTextureView(this.texture);
         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
      }

      if (fresh) {
         runs = new int[]{0, height};
      }

      for (int i = 0; i < this.mips; i++) {
         NativeImage img = levels[i];
         for (int r = 0; r < runs.length; r += 2) {
            int from = runs[r] >> i;
            int to = dev.ossphone.render.ScreenCanvas.levelEnd(runs[r + 1], height, img.getHeight(), i);
            if (to > from) {
               java.nio.ByteBuffer rows = org.lwjgl.system.MemoryUtil.memByteBuffer(img.getPointer() + (long)from * img.getWidth() * 4L, (to - from) * img.getWidth() * 4);
               device.createCommandEncoder().writeToTexture(this.texture, rows, i, 0, 0, from, img.getWidth(), to - from);
            }
         }
      }
   }
}
