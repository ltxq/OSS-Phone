package dev.ossphone.os;

import java.awt.Graphics2D;

/** An app on the phone. Coordinates are screen pixels (512 x 1092). */
public interface PhoneApp {
   void render(Graphics2D g, float mx, float my, PhoneOS os);

   /** Mouse down. Return true to get drag and release events for this press. */
   default boolean press(float x, float y, PhoneOS os) {
      return true;
   }

   default void drag(float x, float y, PhoneOS os) {
   }

   default void release(float x, float y, PhoneOS os) {
   }

   default void scroll(float x, float y, double amount, PhoneOS os) {
   }

   /** Escape inside the app. Return false to let the phone go back to the home screen. */
   default boolean back(PhoneOS os) {
      return false;
   }

   default boolean typed(String text, PhoneOS os) {
      return false;
   }

   /** Text from the computer's clipboard, which may have several lines. */
   default boolean pasted(String text, PhoneOS os) {
      return this.typed(text.replaceAll("\\R", " "), os);
   }

   default boolean key(int key, PhoneOS os) {
      return false;
   }

   /** True while the app takes typing: letter keys then go to the app, not to the phone's key bindings. */
   /** Called every frame for every app, open or not (timers, installs, notifications). */
   /** The app is a game that is walked about in: the keys that move the player go to {@link #held} instead of the world. */
   default boolean wantsKeys() {
      return false;
   }

   /** A key of {@link Keys} (the four ways, SPACE, DASH) goes down or up. */
   default void held(int key, boolean down, PhoneOS os) {
   }

   /** The app is played with just these keys right now ({@link Keys#of}): {@link #held} gets them, whatever else they do. Or null. */
   default int[] keys() {
      return null;
   }

   /** The app is played with a held mouse: the pointer goes away and {@link #moved} gets how far it moves. */
   default boolean locksMouse() {
      return false;
   }

   default void moved(float dx, float dy) {
   }

   default void background(PhoneOS os) {
   }

   /**
    * What can be done with the thing there, or null: shown when it is held or clicked with the right button. Only asks,
    * does nothing yet; a tap on such a thing counts when the button is let go.
    */
   default Menu menu(float x, float y, PhoneOS os) {
      return null;
   }

   /** Right click where there is no {@link #menu}. */
   default boolean secondaryClick(PhoneOS os) {
      return false;
   }

   /** True if holding the left button at this point should turn the player's view (camera aiming). */
   default boolean grabsLook(float x, float y) {
      return false;
   }

   default boolean wantsText() {
      return false;
   }

   default void opened(PhoneOS os) {
   }

   default void closed() {
   }

   /** Nobody sees the app any more: it was closed, or the phone was put away. What plays has to stop at once. */
   default void hidden() {
   }

   /**
    * Swiped away from the open apps: what it is in the middle of ends, also a game, and what the player made is saved. This
    * object is not used again; the app begins anew the next time. Return false if something must go on, then it stays.
    */
   default boolean quit(PhoneOS os) {
      return true;
   }

   /** Nobody used the app for minutes: lets go of the large pictures that it can make again. */
   default void rest() {
   }

   /** A number for what lights up under the mouse: another one only if the app looks different with the mouse there. */
   default int hover(float mx, float my) {
      return 0;
   }

   /** Pictures that come by a clock of their own are shown: a video, the camera's view. */
   default boolean moving() {
      return false;
   }

   /** Changes whenever the app looks different. */
   default int stateHash() {
      return 0;
   }

   /** True when the app has a dark background (white status bar text). */
   /** True if the app has a sideways layout (it is then drawn LW x LH while the phone is turned). */
   default boolean landscape() {
      return false;
   }

   /** The app fills the whole window of the game now, in place of the phone: it is drawn by {@link #renderFull}, and touches are in its measure. */
   default boolean full() {
      return false;
   }

   /**
    * The app can be put into the whole window now, with the four corners or the key for it ({@link PhoneOS#setBig}). It is
    * then drawn as if sideways, {@link PhoneOS#lw} x {@link PhoneOS#lh} large, if it has no {@link #renderFull} of its own.
    */
   default boolean canFull() {
      return false;
   }

   /** How many pixels of the window one of the app's is, for a window of this size. */
   default float fullScale(int w, int h) {
      return h / 720.0F;
   }

   default void renderFull(Graphics2D g, float w, float h, float mx, float my, PhoneOS os) {
      this.render(g, mx, my, os);
   }

   /** All that looks different since {@link #renderFull} was called last, or null if it may be anything. */
   default java.awt.geom.Rectangle2D fullPart() {
      return null;
   }

   /** The phone is sideways and held close to the eyes, or not any more. */
   default void near(boolean on, PhoneOS os) {
   }

   /** The wheel is pressed like a button. {@code step}: 0 it goes down, 1 it is moved, 2 it is let go. */
   default void wheel(float x, float y, int step, PhoneOS os) {
   }

   default boolean darkStatusBar() {
      return false;
   }

   /** True when the app draws the status bar itself (on top of its own content). */
   default boolean drawsOwnStatusBar() {
      return false;
   }
}
