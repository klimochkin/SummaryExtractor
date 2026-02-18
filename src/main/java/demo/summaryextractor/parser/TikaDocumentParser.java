package demo.summaryextractor.parser;

import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class TikaDocumentParser implements DocumentParser {

    private static final Logger log = LoggerFactory.getLogger(TikaDocumentParser.class);

    private final Tika tika = new Tika();

    @Override
    public String extractText(Path filePath) throws IOException {
        log.info("Tika: начало извлечения текста из файла: {} ({} байт)",
                filePath.getFileName(), Files.size(filePath));
        Metadata metadata = new Metadata();
        metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, filePath.getFileName().toString());
        try (InputStream inputStream = Files.newInputStream(filePath)) {
            String text = tika.parseToString(inputStream, metadata);
            log.info("Tika: текст извлечён из {}: {} символов", filePath.getFileName(), text.length());
            return text;
        } catch (TikaException e) {
            log.error("Tika: ошибка извлечения текста из {}: {}", filePath.getFileName(), e.getMessage());
            throw new IOException("Не удалось извлечь текст из файла: " + filePath.getFileName(), e);
        }
    }
}