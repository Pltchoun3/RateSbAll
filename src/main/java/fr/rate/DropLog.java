package fr.rate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Journal des drops (config/rate/drops_log.txt) : chaque objet compté ou ignoré, et pourquoi
 * (chat, sack, déjà compté, rangé depuis l'inventaire, menu de sack ouvert…). Sert à comparer avec un autre tracker.
 * Le fichier est remplacé par drops_log.old.txt quand il dépasse 1 Mo.
 */
final class DropLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DropLog() {}

    static synchronized void write(String line) {
        try {
            Path file = RateMod.dir.resolve("drops_log.txt");
            if (Files.exists(file) && Files.size(file) > 1_000_000) {
                Files.move(file, RateMod.dir.resolve("drops_log.old.txt"), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.writeString(file, LocalDateTime.now().format(TIME) + "  " + line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            // journal facultatif
        }
    }
}
