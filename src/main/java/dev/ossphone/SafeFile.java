package dev.ossphone;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The player's data on disk: a crash while it is saved leaves the old file, and one that can't be read is kept. */
public final class SafeFile {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-files");

   private SafeFile() {
   }

   /** Writes it all beside the old file first, which it then takes the place of. */
   public static void write(Path file, String text) throws IOException {
      write(file, text, false);
   }

   /** @param secret other users of this computer may not read it, where the system knows such a thing */
   public static synchronized void write(Path file, String text, boolean secret) throws IOException {
      Files.createDirectories(file.getParent());
      Path part = file.resolveSibling(file.getFileName() + ".part");
      if (secret && Files.getFileStore(file.getParent()).supportsFileAttributeView("posix")) {
         Files.deleteIfExists(part);
         Files.createFile(part, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
      }

      try (FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
         ByteBuffer data = ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
         while (data.hasRemaining()) {
            out.write(data);
         }

         // On the disk before the old one goes: the power may fail too.
         out.force(true);
      }

      try {
         Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
         Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   /** Null if there is none, or if it can't be read: then it is put aside, so that the next save does not write over it. */
   public static <T> T read(Path file, Function<String, T> parse) {
      if (!Files.exists(file)) {
         return null;
      }

      try {
         return parse.apply(Files.readString(file));
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("OSS Phone: could not read {}", file.getFileName(), e);
         setAside(file);
         return null;
      }
   }

   private static synchronized void setAside(Path file) {
      Path to = file.resolveSibling(file.getFileName() + ".broken");
      for (int i = 2; Files.exists(to); i++) {
         to = file.resolveSibling(file.getFileName() + ".broken-" + i);
      }

      try {
         Files.move(file, to);
         LOGGER.warn("OSS Phone: it is kept as {}", to.getFileName());
      } catch (IOException e) {
         LOGGER.warn("OSS Phone: could not put {} aside", file.getFileName(), e);
      }
   }
}
