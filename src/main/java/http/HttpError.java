package http;

public class HttpError extends RuntimeException {
    private final int statusCode;
    private final String extraDetail;

    public HttpError(int statusCode, String message) {
        this(statusCode, message, null);
    }

    public HttpError(int statusCode, String message, String extraDetail) {
        super(message);
        this.statusCode = statusCode;
        this.extraDetail = extraDetail;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getExtraDetail() {
        return extraDetail;
    }
}
