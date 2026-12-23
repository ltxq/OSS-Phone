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

   default boolean key(int key, PhoneOS os) {
      return false;
   }

   /** True while the app takes typing: letter keys then go to the app, not to the phone's key bindings. */
   /** Called every frame for every app, open or not (timers, installs, notifications). */
   default void background(PhoneOS os) {
   }

   /** Right click anywhere on the phone. */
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

   /** Changes whenever the app looks different. */
   default int stateHash() {
      return 0;
   }

   /** True when the app has a dark background (white status bar text). */
   /** True if the app has a sideways layout (it is then drawn LW x LH while the phone is turned). */
   default boolean landscape() {
      return false;
   }

   default boolean darkStatusBar() {
      return false;
   }

   /** True when the app draws the status bar itself (on top of its own content). */
   default boolean drawsOwnStatusBar() {
      return false;
   }
}
