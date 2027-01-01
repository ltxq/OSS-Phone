package dev.ossphone;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** Listens to the game's log for what concerns the phone: what the mod itself reports, and faults of others that run through our code. */
final class TroubleTap extends AbstractAppender {
   private static final String OURS = "ossphone";

   private TroubleTap() {
      super("ossphone-troubles", null, null, true, Property.EMPTY_ARRAY);
   }

   /** Without the game's own logging (or with one that differs) there simply is no list. */
   static void listen() {
      try {
         if (LogManager.getRootLogger() instanceof Logger root) {
            TroubleTap tap = new TroubleTap();
            tap.start();
            root.addAppender(tap);
         }
      } catch (RuntimeException | LinkageError e) {
         OssPhone.LOGGER.info("OSS Phone: faults are only in the game's log");
      }
   }

   @Override
   public void append(LogEvent e) {
      if (!e.getLevel().isMoreSpecificThan(Level.WARN)) {
         return;
      }

      String name = e.getLoggerName();
      boolean own = name != null && name.startsWith(OURS);
      Throwable why = e.getThrown();
      if (own || why != null && through(why)) {
         Troubles.Kind kind = e.getLevel().isMoreSpecificThan(Level.ERROR) ? Troubles.Kind.ERROR : Troubles.Kind.WARNING;
         Troubles.get().note(kind, own ? name : OURS, e.getMessage().getFormattedMessage(), why);
      }
   }

   private static boolean through(Throwable why) {
      int depth = 0;
      for (Throwable t = why; t != null && depth < 4; t = t.getCause(), depth++) {
         for (StackTraceElement s : t.getStackTrace()) {
            if (s.getClassName().startsWith("dev.ossphone.") || s.getMethodName().contains("$ossphone$")) {
               return true;
            }
         }
      }

      return false;
   }
}
