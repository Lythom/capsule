package capsule.clientsmoke;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Collects the log events showing a capsule problem: missing models or textures of the capsule namespace, warnings of
 * capsule loggers, exceptions thrown through capsule code, and pipelines Iris has no shader program for.
 */
class LogWatcher extends AbstractAppender {
    /**
     * Iris draws a render pipeline it has no shader program for without the shader pack: Capsule's boxes drawn with
     * such a pipeline (vanilla's lines_translucent_no_depth_write on 26.3) did not show with a shader pack.
     */
    private static final Pattern IRIS_MISSING_PROGRAM = Pattern.compile("Missing program \\S+ in override list");
    private static final Pattern MISSING_RESOURCE = Pattern.compile("(?i)(model|texture|blockstate|sprite|variant).*capsule:|capsule:.*(model|texture|missing)");

    final List<String> problems = new ArrayList<>();

    private LogWatcher() {
        super("CapsuleClientSmoke", null, null, true, Property.EMPTY_ARRAY);
    }

    static LogWatcher install() {
        LogWatcher watcher = new LogWatcher();
        watcher.start();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        context.getConfiguration().getRootLogger().addAppender(watcher, Level.WARN, null);
        context.updateLoggers();
        return watcher;
    }

    @Override
    public void append(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(Level.WARN)) return;
        String message = event.getMessage().getFormattedMessage();
        String logger = event.getLoggerName() == null ? "" : event.getLoggerName();
        boolean capsuleLogger = logger.startsWith("capsule.") && !logger.startsWith("capsule.clientsmoke");
        if (capsuleLogger || MISSING_RESOURCE.matcher(message).find() || IRIS_MISSING_PROGRAM.matcher(message).find() || throwsThroughCapsule(event.getThrown())) {
            synchronized (problems) {
                problems.add("[" + event.getLevel() + "] " + logger + ": " + message
                        + (event.getThrown() == null ? "" : " " + event.getThrown()));
            }
        }
    }

    private static boolean throwsThroughCapsule(Throwable thrown) {
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            if (Arrays.stream(t.getStackTrace()).anyMatch(f -> f.getClassName().startsWith("capsule.") && !f.getClassName().startsWith("capsule.clientsmoke"))) {
                return true;
            }
        }
        return false;
    }
}
