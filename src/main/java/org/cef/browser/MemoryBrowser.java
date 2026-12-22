package org.cef.browser;

import java.awt.Canvas;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;

/**
 * A page drawn into memory, without a window (see dev.ossphone.youtube.EmbedMain). It has to be in JCEF's package:
 * the class to extend is not public. Only the player process loads it, never the game.
 */
public final class MemoryBrowser extends CefBrowser_N implements CefRenderHandler {
   /** Gets every new picture: 4 bytes for a pixel (blue, green, red, unused). The buffer is only valid during the call. */
   public interface Painter {
      void paint(ByteBuffer pixels, int width, int height);
   }

   private final Rectangle view;
   private final Painter painter;

   public MemoryBrowser(CefClient client, String url, int width, int height, int fps, Painter painter) {
      super(client, url, null, null, null, settings(fps));
      this.view = new Rectangle(0, 0, width, height);
      this.painter = painter;
   }

   private static CefBrowserSettings settings(int fps) {
      CefBrowserSettings s = new CefBrowserSettings();
      s.windowless_frame_rate = fps;
      return s;
   }

   @Override
   public void createImmediately() {
      this.createBrowser(this.getClient(), 0L, this.getUrl(), true, false, null, this.getRequestContext());
   }

   @Override
   public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirty, ByteBuffer pixels, int width, int height) {
      if (!popup) {
         this.painter.paint(pixels, width, height);
      }
   }

   @Override
   public Rectangle getViewRect(CefBrowser browser) {
      return this.view;
   }

   @Override
   public boolean getScreenInfo(CefBrowser browser, CefScreenInfo info) {
      info.Set(1.0, 24, 8, false, this.view, this.view);
      return true;
   }

   @Override
   public Point getScreenPoint(CefBrowser browser, Point point) {
      return point;
   }

   @Override
   public Component getUIComponent() {
      return new Canvas();
   }

   @Override
   public CefRenderHandler getRenderHandler() {
      return this;
   }

   @Override
   protected CefBrowser_N createDevToolsBrowser(CefClient client, String url, CefRequestContext context, CefBrowser_N parent, Point at) {
      return null;
   }

   @Override
   public CompletableFuture<BufferedImage> createScreenshot(boolean nativeResolution) {
      return CompletableFuture.failedFuture(new UnsupportedOperationException());
   }

   @Override
   public void onPopupShow(CefBrowser browser, boolean show) {
   }

   @Override
   public void onPopupSize(CefBrowser browser, Rectangle size) {
   }

   @Override
   public void addOnPaintListener(Consumer<CefPaintEvent> listener) {
   }

   @Override
   public void setOnPaintListener(Consumer<CefPaintEvent> listener) {
   }

   @Override
   public void removeOnPaintListener(Consumer<CefPaintEvent> listener) {
   }

   @Override
   public boolean onCursorChange(CefBrowser browser, int cursor) {
      return true;
   }

   @Override
   public boolean startDragging(CefBrowser browser, CefDragData data, int mask, int x, int y) {
      return false;
   }

   @Override
   public void updateDragCursor(CefBrowser browser, int operation) {
   }
}
