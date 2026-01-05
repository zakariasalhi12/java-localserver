package http;

public class DefaultErrorPages {
    
    public static String getDefault(int statusCode) {
        String title = "Error " + statusCode;
        String message = "Something went wrong.";
        
        switch (statusCode) {
            case 400: message = "Bad Request"; break;
            case 403: message = "Forbidden"; break;
            case 404: message = "Not Found"; break;
            case 405: message = "Method Not Allowed"; break;
            case 413: message = "Payload Too Large"; break;
            case 500: message = "Internal Server Error"; break;
        }
        
        return "<html>" +
               "<head><title>" + title + "</title></head>" +
               "<body>" +
               "<center><h1>" + statusCode + " " + message + "</h1></center>" +
               "<hr><center>Java LocalServer</center>" +
               "</body>" +
               "</html>";
    }
}
