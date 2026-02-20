package demo.summaryextractor.downloader;

import demo.summaryextractor.persistence.DownloadedLink;
import demo.summaryextractor.persistence.DownloadedLinkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
public class LinkDownloaderService {

    private static final Logger log = LoggerFactory.getLogger(LinkDownloaderService.class);
    private static final long MAX_FILE_SIZE_BYTES = 30L * 1024 * 1024;
    private static final long DOWNLOAD_TIMEOUT_SECONDS = 300;
    private static final ScheduledExecutorService downloadTimeouter = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "download-timeout");
        t.setDaemon(true);
        return t;
    });

    @Value("${scanner.links-file}")
    private String linksFile;

    @Value("${scanner.input-dir}")
    private String inputDir;

    private final DownloadedLinkRepository downloadedLinkRepository;
    private final HttpClient httpClient;

    public LinkDownloaderService(DownloadedLinkRepository downloadedLinkRepository) {
        this.downloadedLinkRepository = downloadedLinkRepository;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    public void processLinksFile() {
        Path linksPath = Paths.get(linksFile);
        if (!Files.exists(linksPath)) {
            log.debug("Файл ссылок не найден, пропускаем: {}", linksPath.toAbsolutePath());
            return;
        }

        long fileSize;
        try {
            fileSize = Files.size(linksPath);
        } catch (IOException e) {
            log.error("Ошибка при получении размера файла {}: {}", linksPath.toAbsolutePath(), e.getMessage());
            return;
        }
        log.info("Читаем файл ссылок: {} ({} байт)", linksPath.toAbsolutePath(), fileSize);

        if (fileSize == 0) {
            log.debug("Файл ссылок пуст (0 байт)");
            return;
        }

        // Читаем байты напрямую для корректной обработки UTF-8 BOM и CRLF
        List<String> allLines;
        try {
            byte[] bytes = Files.readAllBytes(linksPath);
            String rawContent = new String(bytes, StandardCharsets.UTF_8);
            // Удаляем UTF-8 BOM (EF BB BF) — Notepad и многие Windows-редакторы добавляют его
            if (rawContent.startsWith("\uFEFF")) {
                log.debug("Обнаружен UTF-8 BOM, удаляем");
                rawContent = rawContent.substring(1);
            }
            allLines = new ArrayList<>(Arrays.asList(rawContent.split("\\r?\\n", -1)));
        } catch (IOException e) {
            log.error("Ошибка чтения файла ссылок {}: {}", linksPath.toAbsolutePath(), e.getMessage());
            return;
        }

        log.debug("Прочитано {} строк из файла ссылок", allLines.size());

        List<String> urls = allLines.stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .toList();

        if (urls.isEmpty()) {
            log.debug("Файл ссылок пуст или содержит только комментарии");
            return;
        }

        log.info("Найдено {} ссылок для обработки в {}", urls.size(), linksPath.toAbsolutePath());

        Set<String> linksToRemove = new HashSet<>();
        for (String url : urls) {
            boolean shouldRemove = processLink(url);
            if (shouldRemove) {
                linksToRemove.add(url);
            }
        }

        if (!linksToRemove.isEmpty()) {
            List<String> remainingLines = new ArrayList<>();
            for (String line : allLines) {
                if (!linksToRemove.contains(line.trim())) {
                    remainingLines.add(line);
                }
            }
            try {
                Files.write(linksPath, remainingLines, StandardCharsets.UTF_8);
                log.info("Файл ссылок обновлён: удалено {}, осталось {} строк",
                        linksToRemove.size(), remainingLines.size());
            } catch (IOException e) {
                log.error("Ошибка записи файла ссылок {}: {}", linksPath.toAbsolutePath(), e.getMessage());
            }
        }
    }

    /**
     * Обрабатывает одну ссылку.
     * @return true — ссылку нужно удалить из файла, false — оставить (повторить позже)
     */
    private boolean processLink(String url) {
        log.info("Обработка ссылки: {}", url);

        String urlHash = sha256(url);
        if (downloadedLinkRepository.existsByUrlHash(urlHash)) {
            log.info("Ссылка уже обработана ранее (дубль), удаляем из файла: {}", url);
            return true;
        }

        Path inputDirPath = Paths.get(inputDir);
        try {
            if (!Files.exists(inputDirPath)) {
                Files.createDirectories(inputDirPath);
                log.debug("Создана директория: {}", inputDirPath.toAbsolutePath());
            }
        } catch (IOException e) {
            log.error("Не удалось создать директорию {}: {}", inputDirPath.toAbsolutePath(), e.getMessage());
            return false;
        }

        String fileName = extractFileName(url);
        Path targetPath = resolveTargetPath(inputDirPath, fileName);

        log.info("Скачивание файла '{}' из: {}", fileName, url);
        try {
            downloadFile(url, targetPath);
        } catch (HtmlContentException e) {
            log.warn("Ссылка указывает на HTML-страницу, пропускаем: {}", url);
            return true;
        } catch (FileTooLargeException e) {
            log.warn("Файл превышает лимит {} МБ, пропускаем: {}", MAX_FILE_SIZE_BYTES / 1024 / 1024, url);
            return true;
        } catch (HttpErrorException e) {
            log.error("HTTP-ошибка {} при скачивании {}, ссылка остаётся в файле", e.statusCode, url);
            return false;
        } catch (Exception e) {
            e.printStackTrace();
            log.error("Ошибка скачивания {}: {}, ссылка остаётся в файле", url, e.getMessage());
            safeDelete(targetPath);
            return false;
        }

        saveDownloadedLink(url, urlHash, targetPath.getFileName().toString());
        log.info("Файл успешно скачан и сохранён: {} (из {})", targetPath.getFileName(), url);
        return true;
    }

    private void downloadFile(String url, Path targetPath)
            throws IOException, InterruptedException, HtmlContentException, FileTooLargeException, HttpErrorException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "Mozilla/5.0 (compatible; SummaryExtractor/1.0)")
                .version(HttpClient.Version.HTTP_1_1)
                .build();

        HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());

        int statusCode = response.statusCode();
        if (statusCode >= 400) {
            throw new HttpErrorException(statusCode);
        }

        String contentType = response.headers().firstValue("Content-Type").orElse("");
        if (contentType.contains("text/html")) {
            throw new HtmlContentException();
        }

        try (InputStream in = response.body();
             OutputStream out = Files.newOutputStream(targetPath)) {
            ScheduledFuture<?> killSwitch = downloadTimeouter.schedule(
                    () -> { try { in.close(); } catch (IOException ignored) {} },
                    DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            try {
                byte[] buffer = new byte[8192];
                long totalBytes = 0;
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    totalBytes += bytesRead;
                    if (totalBytes > MAX_FILE_SIZE_BYTES) {
                        safeDelete(targetPath);
                        throw new FileTooLargeException();
                    }
                    out.write(buffer, 0, bytesRead);
                }
                log.debug("Скачано {} байт из {}", totalBytes, url);
            } finally {
                killSwitch.cancel(false);
            }
        }
    }

    @Transactional
    protected void saveDownloadedLink(String url, String urlHash, String fileName) {
        DownloadedLink link = new DownloadedLink();
        link.setUrl(url);
        link.setUrlHash(urlHash);
        link.setFileName(fileName);
        downloadedLinkRepository.save(link);
        log.debug("БД: записана скачанная ссылка urlHash={}, fileName={}", urlHash, fileName);
    }

    private String extractFileName(String url) {
        try {
            String path = new URI(url).getPath();
            String lastSegment = path.substring(path.lastIndexOf('/') + 1);
            String decoded = URLDecoder.decode(lastSegment, StandardCharsets.UTF_8);
            String sanitized = decoded.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (!sanitized.isEmpty()) {
                return sanitized;
            }
        } catch (Exception e) {
            log.warn("Не удалось извлечь имя файла из URL: {}", url);
        }
        return "file_" + System.currentTimeMillis();
    }

    private Path resolveTargetPath(Path dir, String fileName) {
        Path target = dir.resolve(fileName);
        if (!Files.exists(target)) {
            return target;
        }
        int dotIndex = fileName.lastIndexOf('.');
        String nameWithoutExt = dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;
        String ext = dotIndex > 0 ? fileName.substring(dotIndex) : "";
        return dir.resolve(nameWithoutExt + "_" + System.currentTimeMillis() + ext);
    }

    private void safeDelete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 недоступен", e);
        }
    }

    private static class HtmlContentException extends Exception {
    }

    private static class FileTooLargeException extends Exception {
    }

    private static class HttpErrorException extends Exception {
        final int statusCode;

        HttpErrorException(int statusCode) {
            this.statusCode = statusCode;
        }
    }
}