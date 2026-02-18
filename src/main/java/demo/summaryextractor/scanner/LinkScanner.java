package demo.summaryextractor.scanner;

import demo.summaryextractor.downloader.LinkDownloaderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LinkScanner {

    private static final Logger log = LoggerFactory.getLogger(LinkScanner.class);

    private final LinkDownloaderService linkDownloaderService;

    public LinkScanner(LinkDownloaderService linkDownloaderService) {
        this.linkDownloaderService = linkDownloaderService;
    }

    @Scheduled(cron = "${scanner.cron}")
    public void scanLinks() {
        log.debug("Запуск сканирования файла ссылок");
        linkDownloaderService.processLinksFile();
    }
}