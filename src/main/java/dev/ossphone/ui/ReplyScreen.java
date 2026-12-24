package dev.ossphone.ui;

import dev.ossphone.game.ScreenAlerts;
import dev.ossphone.mc.Mc;
import dev.ossphone.os.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * Takes what is typed for the answer to a message in its card on the game's screen, while the phone is put away. The
 * card itself is drawn with the rest of the game's display ({@link ScreenAlerts}).
 */
public final class ReplyScreen extends dev.ossphone.mc.PhoneScreenBase {
   private boolean gone;

   public ReplyScreen() {
      super(Component.translatable("ossphone.screen"));
      this.gone = !ScreenAlerts.startReply();
   }

   @Override
   protected void init() {
      super.init();
      Mc.startTextInput(this);
   }

   @Override
   protected void mouseAt(int mouseX, int mouseY) {
   }

   @Override
   public void tick() {
      if (this.gone || !ScreenAlerts.on()) {
         Mc.setScreen(null);
      }
   }

   @Override
   public void removed() {
      ScreenAlerts.endReply();
      Mc.stopTextInput(this);
      super.removed();
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (event.key() == Keys.ESCAPE) {
         Mc.setScreen(null);
      } else if (event.isPaste()) {
         ScreenAlerts.write(Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("\\R", " "));
      } else if (event.key() == Keys.BACKSPACE) {
         ScreenAlerts.erase();
      } else if (Keys.enter(event.key()) && ScreenAlerts.sendReply()) {
         Mc.setScreen(null);
      }

      return true;
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      ScreenAlerts.write(event.codepointAsString());
      return true;
   }
}
