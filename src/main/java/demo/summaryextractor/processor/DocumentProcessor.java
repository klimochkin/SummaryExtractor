package demo.summaryextractor.processor;

import demo.summaryextractor.llm.LLMClient;
import demo.summaryextractor.parser.DocumentParser;
import demo.summaryextractor.persistence.DocumentStatus;
import demo.summaryextractor.persistence.PersistenceService;
import org.apache.tika.language.detect.LanguageDetector;
import org.apache.tika.language.detect.LanguageResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);

    private final DocumentParser parser;
    private final LLMClient llmClient;
    private final PersistenceService persistenceService;
    private final LanguageDetector languageDetector;

    @Value("${file.delete-after-success}")
    private boolean deleteAfterSuccess;

    public DocumentProcessor(DocumentParser parser,
                             LLMClient llmClient,
                             PersistenceService persistenceService) throws IOException {
        this.parser = parser;
        this.llmClient = llmClient;
        this.persistenceService = persistenceService;
        this.languageDetector = LanguageDetector.getDefaultLanguageDetector().loadModels();
    }

    private static String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return (dot > 0 && dot < fileName.length() - 1) ? fileName.substring(dot + 1).toLowerCase() : "";
    }

    private String detectLanguage(String text) {
        if (languageDetector == null) return null;
        LanguageResult result = languageDetector.detect(text);
        return result.isReasonablyCertain() ? result.getLanguage() : null;
    }

    private static String normalizeText(String text) {
        if (text == null) return "";
        return text
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .collect(java.util.stream.Collectors.joining("\n"))
                .replaceAll("\n{3,}", "\n\n")
                .strip();
    }

    public void processFile(Path filePath) {
        String fileName = filePath.getFileName().toString();
        log.info("[1/4] Начало обработки файла: {} (полный путь: {})", fileName, filePath.toAbsolutePath());

        Long documentId = persistenceService.createDocumentRecord(fileName, filePath.toString()).getId();
        log.info("[1/4] Запись в БД создана, documentId={}, статус=NEW", documentId);

        persistenceService.updateDocumentStatus(documentId, DocumentStatus.PROCESSING);
        log.info("[1/4] Статус документа documentId={} обновлён → PROCESSING", documentId);

        try {
            log.info("[2/4] Извлечение текста из файла: {}", fileName);
            String extractedText = normalizeText(parser.extractText(filePath));
            int charCount = extractedText.length();
            log.info("[2/4] Текст извлечён: {} символов, {} строк",
                    charCount, extractedText.lines().count());

            if (extractedText.isEmpty()) {
                log.error("[2/4] Документ {} не содержит текст, отправка в LLM пропущена", fileName);
                persistenceService.updateDocumentStatus(documentId, DocumentStatus.ERROR);
                return;
            }

            log.debug("[2/4] Первые 500 символов извлечённого текста:\n{}",
                    extractedText.substring(0, Math.min(500, extractedText.length())));

            String fileFormat = extractExtension(fileName);
            String language = detectLanguage(extractedText);
            log.info("[2/4] Формат файла: {}, определённый язык: {}", fileFormat, language);

            log.info("[3/4] Отправка текста в LLM (documentId={})", documentId);
            String summary = llmClient.generateSummary(extractedText);
            log.info("[3/4] Получен ответ от LLM: {} символов", summary.length());
            log.info("[3/4] Итоговый текст саммари для сохранения:\n{}", summary);

            log.info("[4/4] Сохранение саммари в БД (documentId={})", documentId);
            persistenceService.saveSummary(documentId, summary, language, fileFormat, charCount);
            log.info("[4/4] Саммари сохранено, статус документа → COMPLETED (documentId={})", documentId);

            if (deleteAfterSuccess) {
                Files.delete(filePath);
                log.info("Файл удалён после успешной обработки: {}", filePath);
            }

            log.info("Обработка файла {} завершена успешно (documentId={})", fileName, documentId);
        } catch (Exception e) {
            log.error("Ошибка при обработке файла {} (documentId={}): {}", fileName, documentId, e.getMessage(), e);
            persistenceService.updateDocumentStatus(documentId, DocumentStatus.ERROR);
            throw new RuntimeException("Не удалось обработать файл: " + fileName, e);
        }
    }
}