package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.render.PhoneRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The phone looks the same with a shader pack as without one. Needs Iris and Sodium (MODS=their folder). Brings a small
 * pack of its own that swaps the colors of the world; PACKS=files, with commas, from the folder PACKDIR tries others too.
 */
public class IrisTest extends LeftOutTest {
   private static final String OWN = "swapped";

   private static void own(Path packs) throws IOException {
      Path to = Files.createDirectories(packs.resolve(OWN).resolve("shaders"));
      Files.writeString(to.resolve("final.vsh"), "#version 120\nvarying vec2 at;\nvoid main() {\n   gl_Position = ftransform();\n   at = gl_MultiTexCoord0.xy;\n}\n");
      Files.writeString(to.resolve("final.fsh"), "#version 120\nuniform sampler2D colortex0;\nvarying vec2 at;\nvoid main() {\n   gl_FragColor = vec4(texture2D(colortex0, at).brg, 1.0);\n}\n");
   }

   protected void pack(String name) {
      this.ctx.runOnClient(mc -> {
         try {
            Path packs = Files.createDirectories(FabricLoader.getInstance().getGameDir().resolve("shaderpacks"));
            own(packs);
            if (name != null && !name.equals(OWN)) {
               Files.copy(Path.of(System.getenv("PACKDIR"), name), packs.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }

            Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
            Object config = iris.getMethod("getIrisConfig").invoke(null);
            if (name != null) {
               config.getClass().getMethod("setShaderPackName", String.class).invoke(config, name);
            }

            config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, name != null);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
         } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
      this.ctx.waitTicks(60);
   }

   private static boolean on() {
      try {
         Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
         return (Boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      if (!FabricLoader.getInstance().isModLoaded("iris")) {
         this.check("Iris is here (MODS=the folder with Iris and Sodium)", false);
         return;
      }

      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         world.getServer().runCommand("gamemode creative @a");
         this.key(InputConstants.KEY_Y, 40);
         int[] hand = null;
         int[] near = null;
         String more = System.getenv("PACKS");
         for (String pack : ("off," + OWN + (more == null ? "" : "," + more)).split(",")) {
            boolean off = pack.equals("off");
            this.pack(off ? null : pack);
            String name = pack.substring(0, Math.min(8, pack.length()));
            this.check(name + ": shaders are " + (off ? "off" : "on"), context.computeOnClient(mc -> on()) != off);
            int[] now = this.screen(this.picture("iris_" + name + "_hand"));
            this.key(InputConstants.KEY_Z, 30);
            int[] close = this.screen(this.picture("iris_" + name + "_near"));
            this.key(InputConstants.KEY_Z, 30);
            if (off) {
               hand = now;
               near = close;
            } else {
               this.check(name + ": the phone's screen looks as without shaders, " + apart(hand, now) + " apart in the hand and " + apart(near, close) + " near", apart(hand, now) <= 12 && apart(near, close) <= 12);
            }
         }

         // The game's own step still knows where the mouse is on the phone.
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.picture("iris_home");
      } catch (IOException e) {
         throw new IllegalStateException(e);
      }
   }
}
