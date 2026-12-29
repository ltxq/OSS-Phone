package dev.ossphone.gametest;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.comms.Comms;
import dev.ossphone.pool.Game;
import dev.ossphone.pool.Pool;
import dev.ossphone.render.PhoneRenderer;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** A game of pool with the bot, played with the mouse on the phone turned sideways. */
public final class PoolTest extends CallTest {
   /** A place of the screen turned sideways, in the window. */
   private Vector2f at(float x, float y) {
      return this.window(y, 1092.0F - x);
   }

   private void pull(float x, float y, float tx, float ty, String shot) {
      Vector2f a = this.at(x, y);
      this.ctx.getInput().setCursorPos(a.x, a.y);
      this.ctx.waitTicks(3);
      this.ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(2);
      for (int i = 1; i <= 10; i++) {
         Vector2f p = this.at(x + (tx - x) * i / 10.0F, y + (ty - y) * i / 10.0F);
         this.ctx.getInput().setCursorPos(p.x, p.y);
         this.ctx.waitTick();
      }

      if (shot != null) {
         this.shot(shot);
      }

      this.ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(3);
   }

   /** The piece of music that can be heard now, or nothing. */
   private String playing() {
      return this.ctx.computeOnClient(mc -> {
         try {
            Object music = field(dev.ossphone.game.GameDevice.class, dev.ossphone.os.Device.get(), "music");
            Object song = field(music.getClass(), music, "song");
            var sound = (net.minecraft.client.resources.sounds.SoundInstance)song;
            return sound != null && mc.getSoundManager().isActive(sound) ? sound.getIdentifier().getPath() : "";
         } catch (RuntimeException e) {
            return "?" + e;
         }
      });
   }

   private void touch(float x, float y) {
      this.tap(y, 1092.0F - x);
      this.ctx.waitTicks(6);
   }

   private boolean game(java.util.function.Predicate<Game> what) {
      return this.ctx.computeOnClient(mc -> Comms.get().pool().game() != null && what.test(Comms.get().pool().game()));
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      Pool pool = Comms.get().pool();
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         context.runOnClient(mc -> PhoneRenderer.os().setInstalled("pool", true));
         this.app("pool");
         context.waitTicks(30);
         this.key(InputConstants.KEY_Z, 40);
         this.check("the phone turns sideways for it", context.computeOnClient(mc -> PhoneRenderer.os().landscapeActive()));
         context.waitTicks(30);
         this.check("jazz plays " + this.playing(), this.playing().startsWith("pool."));
         this.touch(866.0F, 445.0F);
         this.check("the bar makes it quieter", context.computeOnClient(mc -> dev.ossphone.OssConfig.get().poolMusic()) == 4);
         String one = this.playing();
         this.touch(998.0F, 412.0F);
         context.waitTicks(60);
         this.check("the next piece: " + this.playing(), this.playing().startsWith("pool.") && !this.playing().equals(one));
         this.shot("pool_home");
         this.touch(140.0F, 340.0F);
         this.shot("pool_friends");
         this.touch(94.0F, 74.0F);
         this.touch(140.0F, 228.0F);
         context.waitTicks(20);
         this.check("a game is on, and it is on me to break", this.game(g -> g.mine() && !g.broken && g.hand));
         this.shot("pool_break");
         this.touch(1026.0F, 192.0F);
         context.waitTicks(40);
         this.check("the button beside the table turns the music off", this.playing().isEmpty());
         this.touch(1026.0F, 192.0F);
         context.waitTicks(60);
         this.check("and on again", this.playing().startsWith("pool.") && context.computeOnClient(mc -> dev.ossphone.OssConfig.get().poolMusic()) == 4);
         double left = context.computeOnClient(mc -> pool.game().left);
         context.waitTicks(20);
         this.check("the turn's time runs", this.game(g -> g.left < left && g.left > 5.0));
         context.runOnClient(mc -> pool.game().left = 0.6);
         context.waitTicks(30);
         this.check("out of time: the bot has the ball in hand", this.game(g -> !g.mine() && g.saidMore.startsWith("Out of time")));
         this.shot("pool_late");
         context.runOnClient(mc -> pool.playBot(1));
         context.waitTicks(10);
         double aim = context.computeOnClient(mc -> pool.game().aim);
         this.pull(700.0F, 200.0F, 700.0F, 215.0F, null);
         this.check("the cue turns with the mouse", this.game(g -> Math.abs(g.aim - aim) > 0.01 && Math.abs(g.aim - aim) < 0.2));
         context.runOnClient(mc -> pool.game().aim = aim);
         this.touch(1026.0F, 420.0F);
         this.touch(546.0F, 216.0F);
         this.shot("pool_spin");
         this.check("the cue hits above the middle", this.game(g -> g.spinY > 0.4 && g.spinY < 0.6 && Math.abs(g.spinX) < 0.1));
         this.touch(250.0F, 470.0F);
         this.pull(93.0F, 120.0F, 93.0F, 370.0F, "pool_pull");
         this.check("the balls roll", this.game(g -> g.phase == Game.Phase.ROLL));
         context.waitTicks(16);
         this.shot("pool_roll");
         boolean bot = false;
         for (int turn = 0; turn < 8 && !bot; turn++) {
            // Until the balls lie still; a ball that went in gives me another shot.
            this.check("they come to rest", this.wait(500, () -> this.game(g -> g.phase != Game.Phase.ROLL)));
            if (this.game(Game::mine)) {
               context.waitTicks(50);
               this.pull(93.0F, 120.0F, 93.0F, 190.0F, null);
            } else {
               this.check("the bot aims", this.wait(300, () -> this.game(Game::botAims)));
               context.waitTicks(24);
               this.shot("pool_bot");
               bot = this.wait(100, () -> this.game(g -> g.phase == Game.Phase.ROLL && g.turn == 1));
            }
         }

         this.check("the bot plays", bot);
         this.wait(500, () -> this.game(g -> g.phase != Game.Phase.ROLL));
         this.shot("pool_after");
         UUID friend = UUID.randomUUID();
         JsonObject d = new JsonObject();
         d.addProperty("a", "invite");
         d.addProperty("g", "test");
         context.runOnClient(mc -> {
            Comms.get().store().met(friend, "Alex", "key", false);
            pool.onData(friend, d);
         });
         context.waitTicks(6);
         this.shot("pool_asked");
         this.check("a friend asks", context.computeOnClient(mc -> "Alex".equals(pool.askerName())));
         this.touch(546.0F, 387.0F);
         this.check("not now", context.computeOnClient(mc -> pool.askerName() == null && pool.game() != null));
         context.runOnClient(mc -> {
            pool.game().winner = 0;
            pool.game().wins[0] = 1;
            pool.game().phase = Game.Phase.OVER;
         });
         context.waitTicks(4);
         this.shot("pool_won");
         this.touch(546.0F, 303.0F);
         this.check("another game, and the bot breaks", this.game(g -> !g.mine() && g.wins[0] == 1 && !g.broken));
         this.touch(1026.0F, 106.0F);
         this.touch(94.0F, 74.0F);
         this.touch(140.0F, 340.0F);
         this.shot("pool_contacts");
         context.runOnClient(mc -> {
            Comms.get().store().remove(friend);
            PhoneRenderer.os().goHome();
         });
         context.waitTicks(30);
         this.check("upright again", context.computeOnClient(mc -> !PhoneRenderer.os().landscapeActive() && !PhoneRenderer.os().landscapeWanted()));
         this.shot("pool_closed");
         context.runOnClient(mc -> {
            pool.leave();
            PhoneRenderer.state().putAway();
         });
      }
   }
}
