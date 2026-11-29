package capsule.gametest;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * How the dedicated server and the two clients of the multiplayer test (scripts/multiplayer.sh) talk to each other,
 * outside the game connection, so that the latency added between the clients and the server does not delay it: a
 * directory shared by the three processes (-Dcapsule.multiplayer.dir), on the same machine.
 * <ul>
 *     <li>events/&lt;name&gt;: something happened, written once; the first line is the time it happened (epoch
 *     milliseconds, the same clock for the three processes), the rest a result</li>
 *     <li>requests/&lt;name&gt;: a client asks the server something; the server answers with the event of that name,
 *     whose result starts with "ok" or "fail"</li>
 * </ul>
 */
public final class MultiplayerBus {
    public static final String DIR_PROPERTY = "capsule.multiplayer.dir";
    @Nullable
    private static final Path DIR = System.getProperty(DIR_PROPERTY) == null ? null : Path.of(System.getProperty(DIR_PROPERTY));

    private MultiplayerBus() {
    }

    public static boolean enabled() {
        return DIR != null;
    }

    /**
     * Records the event name, now, with a result.
     */
    public static void post(String name, String result) {
        write(DIR.resolve("events").resolve(name), System.currentTimeMillis() + "\n" + result);
    }

    public static void request(String name, String command) {
        write(DIR.resolve("requests").resolve(name), command);
    }

    /**
     * The event, or null when it did not happen yet.
     */
    @Nullable
    public static Event event(String name) {
        try {
            String content = Files.readString(DIR.resolve("events").resolve(name), StandardCharsets.UTF_8);
            int newline = content.indexOf('\n');
            return new Event(name, Long.parseLong(content.substring(0, newline)), content.substring(newline + 1));
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The requests not taken yet, oldest first; taking one removes it.
     */
    static List<String[]> takeRequests() {
        Path requests = DIR.resolve("requests");
        List<String[]> taken = new ArrayList<>();
        if (!Files.isDirectory(requests)) return taken;
        try (Stream<Path> files = Files.list(requests)) {
            for (Path file : files.filter(f -> !f.getFileName().toString().endsWith(".tmp"))
                    .sorted(java.util.Comparator.comparingLong((Path f) -> f.toFile().lastModified()).thenComparing(Path::toString)).toList()) {
                taken.add(new String[]{file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8)});
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return taken;
    }

    public static Path dir() {
        return DIR;
    }

    /**
     * Written to a temporary file then moved, so that a reader never sees a partial file.
     */
    private static void write(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public record Event(String name, long time, String result) {
        public boolean ok() {
            return result.startsWith("ok");
        }

        /**
         * The words of the first line of the result after "ok" or "fail".
         */
        public String[] values() {
            String[] words = result.lines().findFirst().orElse("").trim().split("\\s+");
            String[] values = new String[Math.max(0, words.length - 1)];
            System.arraycopy(words, 1, values, 0, values.length);
            return values;
        }
    }
}
