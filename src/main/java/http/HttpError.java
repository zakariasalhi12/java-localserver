package http;

public class HttpError extends RuntimeException {
    private final int statusCode;

    public HttpError(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
