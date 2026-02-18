package demo.summaryextractor.scanner;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=" +
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
                "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration," +
                "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration"
})

@ExtendWith(OutputCaptureExtension.class)
class FileScannerTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void scannerProperties(DynamicPropertyRegistry registry) {
        // Указываем путь к временной директории
        registry.add("scanner.input-dir", () -> tempDir.toAbsolutePath().toString());
    }

    @Autowired
    FileScanner fileScanner;

    @Test
    void shouldLogFoundFile(CapturedOutput output) throws IOException {
        Path testFile = tempDir.resolve("test-document.txt");
        Files.writeString(testFile, "test content");

        fileScanner.scanNewFiles();

        assertThat(output.getAll()).contains("test-document.txt");
    }
}