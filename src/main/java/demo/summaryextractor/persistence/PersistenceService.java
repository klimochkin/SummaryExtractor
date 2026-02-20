package demo.summaryextractor.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PersistenceService {

    private static final Logger log = LoggerFactory.getLogger(PersistenceService.class);

    private final DocumentRepository documentRepository;
    private final SummaryRepository summaryRepository;

    public PersistenceService(DocumentRepository documentRepository,
                               SummaryRepository summaryRepository) {
        this.documentRepository = documentRepository;
        this.summaryRepository = summaryRepository;
    }

    public Document createDocumentRecord(String fileName, String filePath) {
        Document document = new Document();
        document.setFileName(fileName);
        document.setFilePath(filePath);
        document.setStatus(DocumentStatus.NEW);
        Document saved = documentRepository.save(document);
        log.info("БД: создан документ id={}, fileName={}, статус=NEW", saved.getId(), fileName);
        return saved;
    }

    public void updateDocumentStatus(Long documentId, DocumentStatus status) {
        documentRepository.updateStatus(documentId, status);
        log.info("БД: статус документа id={} → {}", documentId, status);
    }

    public Summary saveSummary(Long documentId, String summaryText, String language, String fileFormat, Integer charCount) {
        Document document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));

        Summary summary = new Summary();
        summary.setDocument(document);
        summary.setSummaryText(summaryText);
        summary.setLanguage(language);
        summary.setFileFormat(fileFormat);
        summary.setCharCount(charCount);
        Summary saved = summaryRepository.save(summary);
        log.info("БД: саммари сохранено id={} для documentId={}, язык={}, формат={}, символов={}",
                saved.getId(), documentId, language, fileFormat, charCount);

        documentRepository.updateStatus(documentId, DocumentStatus.COMPLETED);
        log.info("БД: статус документа id={} → COMPLETED", documentId);

        return saved;
    }
}