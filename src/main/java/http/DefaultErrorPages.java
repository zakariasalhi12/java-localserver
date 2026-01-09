package http;

public class DefaultErrorPages {

    public static String getDefault(int statusCode) {
        return getDefault(statusCode, null);
    }

    public static String getDefault(int statusCode, String extraInfo) {
        String title = "Error " + statusCode;
        String message = "Something went wrong.";

        switch (statusCode) {
            case 400:
                message = "Bad Request";
                break;
            case 403:
                message = "Forbidden";
                break;
            case 404:
                message = "Not Found1";
                break;
            case 405:
                message = "Method Not Allowed";
                break;
            case 408:
                message = "Request Timeout";
                break;
            case 413:
                message = "Payload Too Large";
                break;
            case 416:
                message = "Range Not Satisfiable";
                break;
            case 500:
                message = "Internal Server Error";
                break;
            case 501:
                message = "Not Implemented";
                break;
            case 502:
                message = "Bad Gateway";
                break;
            case 503:
                message = "Service Unavailable";
                break;
            case 504:
                message = "Gateway Timeout";
                break;
        }

        StringBuilder body = new StringBuilder();
        body.append("<html>")
                .append("<head><title>").append(title).append("</title></head>")
                .append("<body>")
                .append("<center><h1>").append(statusCode).append(" ").append(message).append("</h1></center>");

        if (extraInfo != null && !extraInfo.isEmpty()) {
            body.append("<center><p>").append(extraInfo).append("</p></center>");
        }

        body.append("<hr><center>Java LocalServer</center>")
                .append("</body>")
                .append("</html>");

        return body.toString();
    }
}
