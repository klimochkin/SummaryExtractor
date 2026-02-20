package demo.summaryextractor.common;

public class LLMException extends RuntimeException {

    private final int statusCode;

    public LLMException(String message) {
        super(message);
        this.statusCode = -1;
    }

    public LLMException(String message, Throwable cause) {
        super(message, cause);
        this.statusCode = -1;
    }

    public LLMException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}