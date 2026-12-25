package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.comms.Comms;
import dev.ossphone.os.apps.SportsApp;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.sport.Golf;
import dev.ossphone.sport.Hole;
import dev.ossphone.sport.Match;
import dev.ossphone.sport.Sport;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Golf on each of the courses: from the tee, a stroke, and near the green. */
public final class GolfTest extends CallTest {
   private boolean until(int seconds, java.util.function.BooleanSupplier what) {
      for (int i = 0; i < seconds * 20; i++) {
         if (this.ctx.computeOnClient(mc -> what.getAsBoolean())) {
            return true;
         }

         this.ctx.waitTick();
      }

      return false;
   }

   /** Past the title and the menus, straight to the match that was made. */
   private void enter() {
      try {
         for (Object e : PhoneRenderer.os().optionalApps()) {
            for (Field f : e.getClass().getDeclaredFields()) {
               f.setAccessible(true);
               if (f.get(e) instanceof SportsApp app) {
                  Field page = SportsApp.class.getDeclaredField("page");
                  Field sport = SportsApp.class.getDeclaredField("sport");
                  page.setAccessible(true);
                  sport.setAccessible(true);
                  sport.set(app, Sport.GOLF);
                  for (Object p : page.getType().getEnumConstants()) {
                     if (p.toString().equals("GAME")) {
                        page.set(app, p);
                     }
                  }
               }
            }
         }
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.key(InputConstants.KEY_Z, 30);
         context.runOnClient(mc -> PhoneRenderer.os().setInstalled("sports", true));
         this.app("sports");
         context.runOnClient(mc -> PhoneRenderer.os().setLandscape(true));
         for (Hole.Course c : Hole.Course.values()) {
            Golf g = context.computeOnClient(mc -> {
               Golf made = (Golf)Comms.get().sports().play(Sport.GOLF, Match.Rival.BOT, 1, false);
               made.on(c, 3);
               this.enter();
               return made;
            });
            this.check(c + " is painted", this.until(20, () -> g.hole().ready()));
            context.waitTicks(130);
            this.shot("golf_" + c.name().toLowerCase() + "_tee");
            context.runOnClient(mc -> g.swing(0.9, 0.0));
            this.check(c + ": the ball flies", this.until(15, () -> g.phase == Golf.Phase.FLY));
            this.check(c + ": and comes to rest", this.until(40, () -> g.phase == Golf.Phase.AIM || g.phase == Golf.Phase.REST));
            context.runOnClient(mc -> {
               double[] p = g.hole().along(g.hole().length() - 26.0, 2.0);
               g.lie[0] = p;
               g.lie[1] = g.hole().along(g.hole().length() - 60.0, 0.0);
            });
            context.waitTicks(60);
            this.shot("golf_" + c.name().toLowerCase() + "_green");
            context.runOnClient(mc -> Comms.get().sports().leave());
            context.waitTicks(20);
         }
      }
   }
}
