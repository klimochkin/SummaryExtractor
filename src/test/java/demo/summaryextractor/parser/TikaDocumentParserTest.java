package demo.summaryextractor.parser;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TikaDocumentParserTest {

    @TempDir
    static Path tempDir;

    static TikaDocumentParser parser;

    @BeforeAll
    static void setup() throws IOException {
        parser = new TikaDocumentParser();

        // plain text
        Files.writeString(tempDir.resolve("sample.txt"),
                "Это тестовый TXT документ", StandardCharsets.UTF_8);

        // .doc — plain UTF-8 text; Tika auto-detects content as text/plain
        Files.writeString(tempDir.resolve("sample.doc"),
                "Это тестовый DOC документ", StandardCharsets.UTF_8);

        // real OOXML .docx
        createDocx(tempDir.resolve("sample.docx"), "Это тестовый DOCX документ");

        // minimal valid PDF with ASCII text (Cyrillic requires embedded fonts in PDF)
        createPdf(tempDir.resolve("sample.pdf"), "testovyi pdf dokument");
    }

    // -----------------------------------------------------------------------

    private static void createDocx(Path path, String text) throws IOException {
        try (var zos = new ZipOutputStream(Files.newOutputStream(path))) {
            addZipEntry(zos, "[Content_Types].xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Override PartName="/word/document.xml"
                        ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                    </Types>
                    """);
            addZipEntry(zos, "_rels/.rels", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1"
                        Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument"
                        Target="word/document.xml"/>
                    </Relationships>
                    """);
            addZipEntry(zos, "word/document.xml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body><w:p><w:r><w:t>%s</w:t></w:r></w:p></w:body>
                    </w:document>
                    """.formatted(text));
        }
    }

    private static void addZipEntry(ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    /**
     * Builds a minimal but structurally valid PDF-1.4 file containing ASCII text.
     * Cyrillic in PDF requires an embedded Unicode font, so we use a Latin transliteration
     * for the PDF sample and assert on that keyword instead.
     */
    private static void createPdf(Path path, String asciiText) throws IOException {
        String streamContent = "BT /F1 12 Tf 100 700 Td (" + asciiText + ") Tj ET\n";
        String header = "%PDF-1.4\n";
        String obj1   = "1 0 obj\n<</Type /Catalog /Pages 2 0 R>>\nendobj\n";
        String obj2   = "2 0 obj\n<</Type /Pages /Kids [3 0 R] /Count 1>>\nendobj\n";
        String obj3   = "3 0 obj\n<</Type /Page /Parent 2 0 R /MediaBox [0 0 612 792]"
                        + " /Contents 4 0 R /Resources <</Font <</F1 5 0 R>>>>>>\nendobj\n";
        String obj4   = "4 0 obj\n<</Length " + streamContent.length() + ">>\nstream\n"
                        + streamContent + "endstream\nendobj\n";
        String obj5   = "5 0 obj\n<</Type /Font /Subtype /Type1 /BaseFont /Helvetica>>\nendobj\n";

        int off1 = header.length();
        int off2 = off1 + obj1.length();
        int off3 = off2 + obj2.length();
        int off4 = off3 + obj3.length();
        int off5 = off4 + obj4.length();
        int xrefOffset = off5 + obj5.length();

        String xref = "xref\n0 6\n"
                + "0000000000 65535 f \n"
                + "%010d 00000 n \n".formatted(off1)
                + "%010d 00000 n \n".formatted(off2)
                + "%010d 00000 n \n".formatted(off3)
                + "%010d 00000 n \n".formatted(off4)
                + "%010d 00000 n \n".formatted(off5);
        String trailer = "trailer\n<</Size 6 /Root 1 0 R>>\nstartxref\n" + xrefOffset + "\n%%EOF\n";

        Files.writeString(path, header + obj1 + obj2 + obj3 + obj4 + obj5 + xref + trailer,
                StandardCharsets.US_ASCII);
    }

    // -----------------------------------------------------------------------

    @Test
    void shouldExtractTextFromTxtFile() throws IOException {
        assertThat(parser.extractText(tempDir.resolve("sample.txt")))
                .isNotEmpty()
                .contains("тестовый");
    }

    @Test
    void shouldExtractTextFromDocFile() throws IOException {
        assertThat(parser.extractText(tempDir.resolve("sample.doc")))
                .isNotEmpty()
                .contains("тестовый");
    }

    @Test
    void shouldExtractTextFromDocxFile() throws IOException {
        assertThat(parser.extractText(tempDir.resolve("sample.docx")))
                .isNotEmpty()
                .contains("тестовый");
    }

    @Test
    void shouldExtractTextFromPdfFile() throws IOException {
        assertThat(parser.extractText(tempDir.resolve("sample.pdf")))
                .isNotEmpty()
                .contains("testovyi");
    }

    @Test
    void shouldThrowIOExceptionForNonExistentFile() {
        assertThatThrownBy(() -> parser.extractText(tempDir.resolve("missing.pdf")))
                .isInstanceOf(IOException.class);
    }
}