package dev.ossphone;

import dev.ossphone.tiktok.web.WebEngineOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The mod used to be called Pocket Phone. On first start under the new name, its files are moved to the new names so
 * nothing is lost: settings, wallpaper, notes, the call identity, contacts and chats, and the TokTok sign-in.
 * Only moves when the old one exists and the new one does not.
 */
final class OldNames {
   private OldNames() {
   }

   static void move() {
      Path config = FabricLoader.getInstance().getConfigDir();
      move(config.resolve("pocketphone.json"), config.resolve("ossphone.json"));
      move(config.resolve("pocketphone-wallpaper.png"), config.resolve("ossphone-wallpaper.png"));
      move(config.resolve("pocketphone-tune.properties"), config.resolve("ossphone-tune.properties"));
      Path game = FabricLoader.getInstance().getGameDir();
      move(game.resolve("pocketphone"), game.resolve("ossphone"));
      Path local = WebEngineOptions.defaultDataDir();
      move(local.resolveSibling("PocketPhone"), local.resolveSibling("OssPhone"));
   }

   private static void move(Path from, Path to) {
      try {
         if (Files.exists(from) && !Files.exists(to)) {
            Files.move(from, to);
            OssPhone.LOGGER.info("Moved {} to {}", from, to);
         }
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("Could not move {} to {}; it stays where it was", from, to, e);
      }
   }
}
