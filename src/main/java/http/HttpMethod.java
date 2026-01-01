package http;

public enum HttpMethod {
    GET, POST, DELETE;

    public static HttpMethod from(String s) {
        return HttpMethod.valueOf(s.toUpperCase());
    }
}
