package demo.summaryextractor.scanner;

import demo.summaryextractor.processor.DocumentProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

@Component
public class FileScanner {

    private static final Logger log = LoggerFactory.getLogger(FileScanner.class);

    @Value("${scanner.input-dir}")
    private String inputDir;

    private final DocumentProcessor documentProcessor;

    public FileScanner(DocumentProcessor documentProcessor) {
        this.documentProcessor = documentProcessor;
    }

    @Scheduled(cron = "${scanner.cron}")
    public void scanNewFiles() {
        var dir = Paths.get(inputDir);
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
                log.debug("Создана директория: {}", dir.toAbsolutePath());
            }
            try (var stream = Files.walk(dir)) {
                stream
                        .filter(Files::isRegularFile)
                        .forEach(path -> {
                            log.info("Найден файл: {} (путь: {})",
                                    path.getFileName(), path.toAbsolutePath());
                            documentProcessor.processFile(path);
                        });
            }
        } catch (IOException e) {
            log.error("Ошибка при сканировании директории {}: {}", inputDir, e.getMessage());
        }
    }
}