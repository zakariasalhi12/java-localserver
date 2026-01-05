#!/bin/bash

# 1. Setup Dummy Content matching config.conf
# Server 1: root ./www
mkdir -p www
echo "<h1>Welcome to API Localhost</h1>" > www/index.html

# Server 2: root ./api/v1
mkdir -p api/v1
echo '{"message": "Hello from Default API"}' > api/v1/index.json

# 2. Run Netcat Test
# We connect to 8080.
# Request 1: Host: api.localhost (Should serve www/index.html)
# Request 2: Host: default (Should serve api/v1/index.json via Virtual Hosting)

echo "Sending Pipelined Requests to localhost:8080..."

(
    # --- Request 1 ---
    printf "POST /index.html HTTP/1.1\r\n"
    printf "Host: api.localhost\r\n"
    printf "Connection: keep-alive\r\n"
    printf "Transfer-Encoding: chunked\r\n\r\n"
    printf "4\r\n"
    printf "hell\r\n"

    # sleep 0.5

    printf "8\r\n"
    printf "12345678\r\n"
    printf "0\r\n\r\n"
    
    # sleep 1
    
    # # --- Request 2 ---
    printf "GET /api/v1/index.json HTTP/1.1\r\n"
    printf "Host: default\r\n"
    printf "Connection: keep-alive\r\n"
    printf "\r\n"

    # sleep 1
    
    # --- Request 3 ---
    printf "GET /api/v1/index.json HTTP/1.1\r\n"
    printf "Host: default\r\n"
    printf "Connection: keep-alive\r\n"
    printf "\r\n"

    # sleep 1
    
    # --- Request 4 ---
    printf " /v1/index.json HTTP/1.1\r\n"
    printf "Host: default\r\n"
    printf "Connection: keep-alive\r\n"
    printf "\r\n"
) | nc localhost 8080
