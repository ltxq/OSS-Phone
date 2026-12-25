package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import java.nio.ByteBuffer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

/** Nothing of an app stays on the screen when it is left: every size of the picture on the graphics card is the new one. */
public final class BurnTest extends CallTest {
   private static Object part(Object on, Class<?> type, String name) {
      try {
         var f = type.getDeclaredField(name);
         f.setAccessible(true);
         return f.get(on);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   /** How far the levels on the graphics card are from what the phone painted, at the worst pixel of each. */
   private String levels() {
      return this.ctx.computeOnClient(mc -> {
         try {
            Object canvas = part(null, PhoneRenderer.class, "CANVAS");
            Object tex = part(canvas, canvas.getClass(), "texture");
            Object gpu = tex.getClass().getMethod("getTexture").invoke(tex);
            int id = (int)gpu.getClass().getMethod("glId").invoke(gpu);
            int[] want = (int[])part(canvas, canvas.getClass(), "before");
            int w = (int)part(tex, tex.getClass(), "w");
            int h = (int)part(tex, tex.getClass(), "h");
            if (want == null || want.length != w * h) {
               return "size";
            }

            want = want.clone();
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            // What the game left there would write past the end.
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0);
            StringBuilder out = new StringBuilder();
            for (int l = 0; l < 4; l++) {
               int lw = w >> l;
               int lh = h >> l;
               ByteBuffer b = MemoryUtil.memAlloc(lw * lh * 4);
               GL11.glGetTexImage(GL11.GL_TEXTURE_2D, l, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
               int bad = 0;
               for (int y = 0; y < lh; y++) {
                  for (int x = 0; x < lw; x++) {
                     int sum = 0;
                     int n = 1 << l;
                     for (int yy = 0; yy < n; yy++) {
                        for (int xx = 0; xx < n; xx++) {
                           sum += want[(y * n + yy) * w + x * n + xx] >> 8 & 0xFF;
                        }
                     }

                     if (Math.abs(sum / (n * n) - (b.get((y * lw + x) * 4 + 1) & 0xFF)) > 6) {
                        bad++;
                     }
                  }
               }

               MemoryUtil.memFree(b);
               out.append(l == 0 ? "" : " ").append(bad);
            }

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
            return out.toString();
         } catch (ReflectiveOperationException e) {
            return e.toString();
         }
      });
   }

   /** Paints over a smaller level, as if what was sent had not arrived. */
   private void spoil() {
      this.ctx.runOnClient(mc -> {
         try {
            // Something small changes just before: that is when rows can get lost.
            Object canvas = part(null, PhoneRenderer.class, "CANVAS");
            var owed = canvas.getClass().getDeclaredField("owed");
            owed.setAccessible(true);
            owed.setBoolean(canvas, true);
            Object tex = part(canvas, canvas.getClass(), "texture");
            Object gpu = tex.getClass().getMethod("getTexture").invoke(tex);
            int id = (int)gpu.getClass().getMethod("glId").invoke(gpu);
            int w = (int)part(tex, tex.getClass(), "w") >> 1;
            int h = (int)part(tex, tex.getClass(), "h") >> 1;
            int was = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            ByteBuffer b = MemoryUtil.memCalloc(w * h * 4);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 1, 0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
            MemoryUtil.memFree(b);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, was);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         context.runOnClient(mc -> mc.options.enableVsync().set(false));
         this.key(InputConstants.KEY_Y, 30);
         this.unlock();
         PhoneOS os = (PhoneOS)part(null, PhoneRenderer.class, "OS");
         String[] apps = {"weather", "maps", "metube", "rush", "calculator", "settings"};
         int wrong = 0;
         for (int i = 0; i < 24; i++) {
            int fps = i % 3 == 0 ? 20 : i % 3 == 1 ? 60 : 260;
            String app = apps[i % apps.length];
            context.runOnClient(mc -> mc.options.framerateLimit().set(fps));
            os.post(() -> os.openApp(app));
            context.waitTicks(12 + i % 7);
            if (i % 4 == 3) {
               // Another drawing size, too.
               context.getInput().resizeWindow(i % 8 == 3 ? 900 : 1280, i % 8 == 3 ? 500 : 720);
            }

            if (i % 5 == 4) {
               // Put away in the middle of it, long enough for its memory to go, and taken out again.
               this.key(InputConstants.KEY_Y, 30);
               this.key(InputConstants.KEY_Y, 20);
               this.unlock();
            }

            os.post(os::goHome);
            context.waitTicks(16);
            String l = this.levels();
            for (int n = 0; n < 6 && !l.equals("0 0 0 0"); n++) {
               // The clock may just have moved.
               context.waitTicks(3);
               l = this.levels();
            }

            System.out.println("[PHONETEST] BURN " + i + " " + app + " at " + fps + ": " + l);
            if (!l.equals("0 0 0 0")) {
               wrong++;
               this.shot("burn_" + i);
            }
         }

         this.check("nothing stays: " + wrong + " wrong", wrong == 0);
         if (this.levels().startsWith("java")) {
            // Vulkan: nothing can be read back, only the pictures tell.
            this.shot("burn_end");
            return;
         }

         // Rows that get lost on the way to the graphics card come again by themselves.
         this.spoil();
         String spoilt = this.levels();
         context.waitTicks(30);
         String after = this.levels();
         if (!"0 0 0 0".equals(after)) {
            context.waitTicks(3);
            after = this.levels();
         }

         this.check("spoilt: " + spoilt + ", then " + after, !spoilt.equals(after) && after.equals("0 0 0 0"));
         this.shot("burn_end");
      }
   }
}
