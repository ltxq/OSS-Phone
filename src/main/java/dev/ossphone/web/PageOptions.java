package dev.ossphone.web;

import com.google.gson.JsonObject;

/**
 * A page to open.
 *
 * @param width CSS pixels
 * @param height CSS pixels
 * @param scale pixels of the picture for a CSS pixel
 * @param fps pictures a second at most; 0 for a page nobody looks at
 * @param agent what the page takes the browser for, or empty
 * @param script runs in every document before its own scripts; {@code __dsSend(text)} there reaches the phone
 * @param store on macOS the name (a UUID) of the cookies to use; empty keeps nothing. Windows keeps them in the folder
 * @param files someone asks the player about files the page gives; otherwise they are refused
 */
public record PageOptions(String url, int width, int height, double scale, int fps, String agent, String script, String store, boolean files) {
   public PageOptions(String url, int width, int height, double scale, int fps, String agent, String script, String store) {
      this(url, width, height, scale, fps, agent, script, store, false);
   }

   JsonObject json() {
      JsonObject o = new JsonObject();
      o.addProperty("url", this.url);
      o.addProperty("w", this.width);
      o.addProperty("h", this.height);
      o.addProperty("scale", this.scale);
      o.addProperty("fps", this.fps);
      o.addProperty("agent", this.agent);
      o.addProperty("script", this.script);
      o.addProperty("store", this.store);
      o.addProperty("files", this.files);
      return o;
   }
}
