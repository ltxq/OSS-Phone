package dev.ossphone.mc;

//? if <1.21.5 {
/*import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/^*
 * Up to 1.21.4 the game draws with OpenGL directly and has nothing between: the camera's copies of the frame are done here
 * the same way. Render thread. The game remembers what it has set, so everything is put back as it was.
 ^/
final class Gl {
   private static final String WHOLE = """
      #version 150
      out vec2 texCoord;
      void main() {
         vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
         texCoord = p;
         gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
      }
      """;
   private static final String HEAD = """
      #version 150
      uniform sampler2D InSampler;
      in vec2 texCoord;
      out vec4 fragColor;
      """;
   private static final String SAME = HEAD + """
      void main() {
         fragColor = texture(InSampler, texCoord);
      }
      """;
   /^* The middle of a wider picture, as high as it is. ^/
   private static final String MIDDLE = HEAD + """
      void main() {
         vec2 from = vec2(textureSize(InSampler, 0));
         float wide = abs(dFdy(texCoord.y)) / abs(dFdx(texCoord.x));
         float part = min(1.0, wide * from.y / from.x);
         fragColor = vec4(texture(InSampler, vec2(0.5 + (texCoord.x - 0.5) * part, texCoord.y)).rgb, 1.0);
      }
      """;
   /^* How near it is (0.05 / blocks, 0 for the sky), in 24 bits. ^/
   private static final String DEPTH = HEAD + """
      void main() {
         float n = floor((1.0 - texture(InSampler, texCoord).r) * 16777215.0 + 0.5);
         float hi = floor(n / 65536.0);
         float mid = floor((n - hi * 65536.0) / 256.0);
         fragColor = vec4(hi, mid, n - hi * 65536.0 - mid * 256.0, 255.0) / 255.0;
      }
      """;
   private static int same;
   private static int middle;
   private static int depth;
   private static int nothing;

   private record Coming(long fence, int buffer, int size, Consumer<int[]> done) {
   }

   private static final List<Coming> COMING = new ArrayList<>();
   private static final ArrayDeque<int[]> SPARE = new ArrayDeque<>();

   private Gl() {
   }

   static TextureTarget target(int w, int h, boolean withDepth) {
      //? if >=1.21.2 {
      return new TextureTarget(w, h, withDepth);
      //?} else {
      /^return new TextureTarget(w, h, withDepth, net.minecraft.client.Minecraft.ON_OSX);
      ^///?}
   }

   private static int part(int kind, String code) {
      int s = GL20.glCreateShader(kind);
      GL20.glShaderSource(s, code);
      GL20.glCompileShader(s);
      if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) {
         throw new IllegalStateException("The camera's shader: " + GL20.glGetShaderInfoLog(s));
      }

      return s;
   }

   private static int program(String fragment) {
      int v = part(GL20.GL_VERTEX_SHADER, WHOLE);
      int f = part(GL20.GL_FRAGMENT_SHADER, fragment);
      int p = GL20.glCreateProgram();
      GL20.glAttachShader(p, v);
      GL20.glAttachShader(p, f);
      GL30.glBindFragDataLocation(p, 0, "fragColor");
      GL20.glLinkProgram(p);
      GL20.glDeleteShader(v);
      GL20.glDeleteShader(f);
      if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) {
         throw new IllegalStateException("The camera's shader: " + GL20.glGetProgramInfoLog(p));
      }

      return p;
   }

   static void copyColor(RenderTarget from, TextureTarget to) {
      same = same == 0 ? program(SAME) : same;
      copy(from.getColorTextureId(), to, same, GL11.GL_LINEAR);
   }

   static void copyMiddle(RenderTarget from, TextureTarget to) {
      middle = middle == 0 ? program(MIDDLE) : middle;
      copy(from.getColorTextureId(), to, middle, GL11.GL_LINEAR);
   }

   static void copyDepth(RenderTarget from, TextureTarget to) {
      depth = depth == 0 ? program(DEPTH) : depth;
      copy(from.getDepthTextureId(), to, depth, GL11.GL_NEAREST);
   }

   private static void set(int what, boolean on) {
      if (on) {
         GL11.glEnable(what);
      } else {
         GL11.glDisable(what);
      }
   }

   private static void copy(int texture, TextureTarget to, int program, int filter) {
      int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int write = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int used = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
      int array = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
      int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      int[] view = new int[4];
      GL11.glGetIntegerv(GL11.GL_VIEWPORT, view);
      boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
      boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      int[] mask = new int[4];
      GL11.glGetIntegerv(GL11.GL_COLOR_WRITEMASK, mask);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
      int min = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
      int mag = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
      try {
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
         GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, to.frameBufferId);
         GL11.glViewport(0, 0, to.width, to.height);
         set(GL11.GL_BLEND, false);
         set(GL11.GL_DEPTH_TEST, false);
         set(GL11.GL_CULL_FACE, false);
         set(GL11.GL_SCISSOR_TEST, false);
         GL11.glColorMask(true, true, true, true);
         nothing = nothing == 0 ? GL30.glGenVertexArrays() : nothing;
         GL30.glBindVertexArray(nothing);
         GL20.glUseProgram(program);
         GL20.glUniform1i(GL20.glGetUniformLocation(program, "InSampler"), 0);
         GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
      } finally {
         GL20.glUseProgram(used);
         GL30.glBindVertexArray(array);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mag);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
         GL13.glActiveTexture(unit);
         GL11.glColorMask(mask[0] != 0, mask[1] != 0, mask[2] != 0, mask[3] != 0);
         set(GL11.GL_BLEND, blend);
         set(GL11.GL_DEPTH_TEST, test);
         set(GL11.GL_CULL_FACE, cull);
         set(GL11.GL_SCISSOR_TEST, scissor);
         GL11.glViewport(view[0], view[1], view[2], view[3]);
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, write);
      }
   }

   /^* Red in the lowest byte, rows from the bottom; {@code done} some frames later, see {@link #poll}. ^/
   static void pixels(RenderTarget from, Consumer<int[]> done) {
      int size = from.width * from.height * 4;
      int buffer = 0;
      for (int[] had = SPARE.poll(); had != null; had = SPARE.poll()) {
         if (had[1] == size) {
            buffer = had[0];
            break;
         }

         GL15.glDeleteBuffers(had[0]);
      }

      int pack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
      int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int[] store = {GL11.GL_PACK_ALIGNMENT, GL11.GL_PACK_ROW_LENGTH, GL11.GL_PACK_SKIP_ROWS, GL11.GL_PACK_SKIP_PIXELS};
      int[] was = new int[4];
      for (int i = 0; i < 4; i++) {
         was[i] = GL11.glGetInteger(store[i]);
         GL11.glPixelStorei(store[i], i == 0 ? 4 : 0);
      }

      if (buffer == 0) {
         buffer = GL15.glGenBuffers();
         GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
         GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
      } else {
         GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
      }

      GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
      GL11.glReadPixels(0, 0, from.width, from.height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
      COMING.add(new Coming(GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), buffer, size, done));
      for (int i = 0; i < 4; i++) {
         GL11.glPixelStorei(store[i], was[i]);
      }

      GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
      GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
   }

   /^* Once in every frame: hands out the pictures that have arrived. ^/
   static void poll() {
      while (!COMING.isEmpty()) {
         Coming c = COMING.get(0);
         int state = GL32.glClientWaitSync(c.fence, 0, 0L);
         if (state == GL32.GL_TIMEOUT_EXPIRED) {
            return;
         }

         COMING.remove(0);
         GL32.glDeleteSync(c.fence);
         int n = c.size / 4;
         int[] all = dev.ossphone.camera.Spare.ints(n);
         int pack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
         GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, c.buffer);
         ByteBuffer view = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0L, c.size, GL30.GL_MAP_READ_BIT);
         if (view != null) {
            view.order(ByteOrder.nativeOrder()).asIntBuffer().get(0, all, 0, n);
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
         }

         GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
         if (SPARE.size() < 4) {
            SPARE.add(new int[]{c.buffer, c.size});
         } else {
            GL15.glDeleteBuffers(c.buffer);
         }

         c.done.accept(all);
      }
   }

   /^* All of a texture, rows from the top as the game has its own. ^/
   static java.awt.image.BufferedImage picture(int texture) {
      int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int pack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
      GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
      try {
         int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
         int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
         if (w <= 0 || h <= 0) {
            return null;
         }

         int[] all = new int[w * h];
         GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
         GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, all);
         java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
         for (int i = 0; i < all.length; i++) {
            int c = all[i];
            image.setRGB(i % w, i / w, c & 0xFF00FF00 | (c & 0xFF) << 16 | c >>> 16 & 0xFF);
         }

         return image;
      } finally {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
         GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pack);
      }
   }

   /^* The bound texture gets room for {@code levels} sizes, each half as large as the one before. ^/
   static void room(int w, int h, int levels) {
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_BASE_LEVEL, 0);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LEVEL, levels - 1);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MIN_LOD, 0);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL30.GL_TEXTURE_MAX_LOD, levels - 1);
      GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, 0.0F);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, levels > 1 ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      for (int i = 0; i < levels; i++) {
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, i, GL11.GL_RGBA8, Math.max(1, w >> i), Math.max(1, h >> i), 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer)null);
      }
   }

   /^* These rows of the bound texture; {@code at}: where the first of them is in memory. ^/
   static void rows(int level, int from, int w, int n, long at) {
      int buffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
      if (buffer != 0) {
         GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
      }

      // The game sets these four before each picture of its own.
      GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
      GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
      GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
      GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
      GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, level, 0, from, w, n, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, at);
      if (buffer != 0) {
         GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, buffer);
      }
   }
}
*///?}
