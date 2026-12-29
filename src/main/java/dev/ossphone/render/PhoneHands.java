package dev.ossphone.render;

import net.minecraft.client.renderer.SubmitNodeCollector;

/** The game's renderer of the hands: can send the phone and the arm that holds it by themselves. */
public interface PhoneHands {
   //? if >=26.3 {
   void ossphone$sendPhone(SubmitNodeCollector queue, net.minecraft.client.renderer.state.level.PlayerRenderState player);
   //?} else {
   /*void ossphone$sendPhone(SubmitNodeCollector queue, net.minecraft.client.player.AbstractClientPlayer player);
   *///?}
}
