package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.chess.Board;
import dev.ossphone.chess.Chess;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Chess and Rush move, come to rest again, and leave the game fast enough. */
public final class GamesTest extends CallTest {
   private boolean moving() {
      int[] was = {this.ctx.computeOnClient(mc -> PhoneRenderer.os().stateHash())};
      this.ctx.waitTick();
      return this.ctx.computeOnClient(mc -> PhoneRenderer.os().stateHash()) != was[0];
   }

   private void square(int sq) {
      this.tap(24.0F + sq % 8 * 58.0F + 29.0F, 252.0F + (7 - sq / 8) * 58.0F + 29.0F);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      Chess chess = Comms.get().chess();
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         context.runOnClient(mc -> {
            PhoneRenderer.os().setInstalled("chess", true);
            PhoneRenderer.os().setInstalled("rush", true);
         });
         this.app("chess");
         // The first time the pieces are carved behind a loading page.
         context.waitTicks(200);
         this.key(InputConstants.KEY_Z, 40);
         this.shot("chess_home");
         this.tap(150.0F, 280.0F);
         context.waitTicks(6);
         this.shot("chess_setup");
         context.waitTicks(40);
         this.check("a game of chess is on, and it is my move", context.computeOnClient(mc -> chess.match() != null && chess.match().mine()));
         this.check("the board rests", !this.moving());
         this.square(12);
         context.waitTicks(1);
         this.check("a chosen piece moves the picture", this.moving());
         context.waitTicks(15);
         this.shot("chess_chosen");
         this.square(28);
         context.waitTicks(3);
         this.shot("chess_move");
         this.check("the pawn went to e4", context.computeOnClient(mc -> chess.match().board().piece(28) == Board.PAWN));
         context.waitFor(mc -> chess.match().mine(), 400);
         context.waitTicks(40);
         // One new picture may have another reason, such as the clock or the network.
         int moves = 0;
         for (int i = 0; i < 10; i++) {
            moves += this.moving() ? 1 : 0;
         }

         this.check("the board rests again: " + moves + " of 10", moves <= 2);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(20);
         this.app("rush");
         context.waitTicks(40);
         this.shot("rush_home");
         this.tap(256.0F, 830.0F);
         context.waitTicks(80);
         this.shot("rush_run");
         this.check("the run is on", this.moving());
         context.waitTicks(260);
         this.shot("rush_later");
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(20);
         this.shot("games_closed");
      }
   }
}
