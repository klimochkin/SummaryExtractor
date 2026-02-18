package demo.summaryextractor.parser;

import java.io.IOException;
import java.nio.file.Path;

public interface DocumentParser {

    String extractText(Path filePath) throws IOException;
}