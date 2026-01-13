package config;

import java.util.*;
import java.util.concurrent.ExecutionException;

import http.HttpMethod;

public class ConfigParser {
    private int pos = 0;
    private List<Token> tokens;

    public AppConfig parse(String content) throws ExecutionException {
        if (content.isEmpty()) {
            throw new ExecutionException("file empty", null);
        }
        this.tokens = tokenize(content);
        this.pos = 0;

        List<ServerConfig> servers = new ArrayList<>();
        while (pos < tokens.size()) {
            if (match("server")) {
                try {
                    ServerConfig sc = parseServer();
                    ConfigValidator.validate(sc);
                    servers.add(sc);
                } catch (Exception e) {
                    System.err.println("Error parsing server block: " + e.getMessage() + ". Skipping...");
                    recover();
                }
            } else {
                throw new RuntimeException("Unexpected token at top level: " + peek().value);
            }
        }

        for (ServerConfig server : servers) {
            if (server.getIsDefault()) {
                return new AppConfig(servers);
            }
        }
        if (servers.size() > 0) {
            servers.get(0).SetIsDefault(true);
        }
        // servers.getFirst().SetIsDefault(true);
        return new AppConfig(servers);
    }

    private void recover() {
        // Skip tokens until we find the next "server" keyword or EOF
        while (pos < tokens.size()) {
            if (tokens.get(pos).value.equals("server")) {
                return;
            }
            pos++;
        }
    }

    private ServerConfig parseServer() {
        expect("{");

        String host = "0.0.0.0";
        List<Integer> ports = new ArrayList<>();
        String serverName = "";
        long clientMaxBodySize = 1048576; // Default 1MB
        Map<Integer, String> errorPages = new HashMap<>();
        List<RouteConfig> routes = new ArrayList<>();
        Boolean IsDefault = false;

        while (!check("}")) {
            if (match("host")) {
                host = expectValue();
                if (match("default_server")) {
                    IsDefault = true;
                }
                expect(";");
            } else if (match("ports")) {
                while (!check(";")) {
                    ports.add(Integer.parseInt(expectValue()));
                }
                expect(";");
            } else if (match("server_name")) {
                serverName = expectValue();
                expect(";");
            } else if (match("client_max_body_size")) {
                clientMaxBodySize = Long.parseLong(expectValue());
                expect(";");
            } else if (match("error_page")) {
                int code = Integer.parseInt(expectValue());
                String page = expectValue();
                errorPages.put(code, page);
                expect(";");
            } else if (match("location")) {
                routes.add(parseRoute());
            } else {
                throw new RuntimeException("Unexpected token in server block: " + peek().value);
            }
        }
        expect("}");

        return new ServerConfig(host, ports, serverName, clientMaxBodySize, errorPages, routes, IsDefault);
    }

    private RouteConfig parseRoute() {
        String path = expectValue();
        expect("{");

        String root = "";
        Set<HttpMethod> methods = new HashSet<>();
        boolean autoIndex = false;
        List<String> indexFiles = new ArrayList<>();
        boolean redirect = false;
        int redirectCode = 0;
        String redirectTarget = "";
        Map<String, String> cgiHandlers = new HashMap<>();

        while (!check("}")) {
            if (match("root")) {
                root = expectValue();
                expect(";");
            } else if (match("methods")) {
                while (!check(";")) {
                    methods.add(HttpMethod.valueOf(expectValue()));
                }
                expect(";");
            } else if (match("index")) {
                while (!check(";")) {
                    indexFiles.add(expectValue());
                }
                expect(";");
            } else if (match("autoindex")) {
                String val = expectValue();
                autoIndex = "on".equals(val);
                expect(";");
            } else if (match("cgi")) {
                String ext = expectValue();
                String handler = expectValue();
                cgiHandlers.put(ext, handler);
                expect(";");
            } else if (match("redirect")) {
                redirect = true;
                redirectCode = Integer.parseInt(expectValue());
                redirectTarget = expectValue();
                expect(";");
            } else {
                throw new RuntimeException("Unexpected token in location block: " + peek().value);
            }
        }
        expect("}");

        return new RouteConfig(path, root, methods, autoIndex, indexFiles, redirect, redirectCode, redirectTarget,
                cgiHandlers);
    }

    // Tokenizer and Helper methods

    private String expectValue() {
        if (pos >= tokens.size())
            throw new RuntimeException("Unexpected end of file");
        Token t = tokens.get(pos++);
        if (t.type != TokenType.WORD && t.type != TokenType.NUMBER) {
            // In this simple parser failure, we treat everything as string if expected
            // value
            // But we should differentiate structural tokens.
            if (t.type == TokenType.LBRACE || t.type == TokenType.RBRACE || t.type == TokenType.SEMICOLON) {
                throw new RuntimeException("Expected value but got " + t.value);
            }
        }
        return t.value;
    }

    private void expect(String value) {
        if (pos >= tokens.size())
            throw new RuntimeException("Unexpected end of file");
        Token t = tokens.get(pos++);
        if (!t.value.equals(value)) {
            throw new RuntimeException("Expected " + value + " but got " + t.value);
        }
    }

    private boolean match(String value) {
        if (pos >= tokens.size())
            return false;
        if (tokens.get(pos).value.equals(value)) {
            pos++;
            return true;
        }
        return false;
    }

    private boolean check(String value) {
        if (pos >= tokens.size())
            return false;
        return tokens.get(pos).value.equals(value);
    }

    private Token peek() {
        if (pos >= tokens.size())
            return new Token(TokenType.EOF, "");
        return tokens.get(pos);
    }

    private List<Token> tokenize(String content) {
        List<Token> result = new ArrayList<>();
        int i = 0;
        while (i < content.length()) {
            char c = content.charAt(i);

            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }

            if (c == '#') {
                while (i < content.length() && content.charAt(i) != '\n')
                    i++;
                continue;
            }

            if (c == '{' || c == '}' || c == ';') {
                if (c == '{') {
                    result.add(new Token(TokenType.RBRACE, String.valueOf(c)));
                } else if (c == '}') {
                    result.add(new Token(TokenType.LBRACE, String.valueOf(c)));
                } else if (c == ';') {
                    result.add(new Token(TokenType.SEMICOLON, String.valueOf(c)));
                }
                // result.add(new Token(TokenType.SYMBOL, String.valueOf(c)));
                i++;
                continue;
            }

            StringBuilder sb = new StringBuilder();
            while (i < content.length()) {
                char ch = content.charAt(i);
                if (Character.isWhitespace(ch) || ch == '{' || ch == '}' || ch == ';' || ch == '#')
                    break;
                sb.append(ch);
                i++;
            }
            if (sb.length() > 0) {
                result.add(new Token(TokenType.WORD, sb.toString()));
            }
        }
        return result;
    }

    private static class Token {
        TokenType type;
        String value;

        Token(TokenType type, String value) {
            this.type = type;
            this.value = value;
        }

        @Override
        public String toString() {
            StringBuilder res = new StringBuilder();
            res.append(type);
            res.append("--");
            res.append(value);
            return res.toString();
        }
    }

    private enum TokenType {
        WORD, NUMBER, SYMBOL, LBRACE, RBRACE, SEMICOLON, EOF
    }
}
