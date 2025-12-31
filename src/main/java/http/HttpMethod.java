package http;

public enum HttpMethod {
    GET, POST, PUT, DELETE, HEAD, OPTIONS, PATCH;

    public static HttpMethod from(String s) {
        return HttpMethod.valueOf(s.toUpperCase());
    }
}
