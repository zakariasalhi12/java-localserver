#!/bin/bash
echo "Sending Pipelined Requests (No Sleep) to localhost:8080..."
(
    printf "POST /index.html HTTP/1.1\r\n"
    printf "Host: localhost\r\n"
    printf "Connection: keep-alive\r\n"
    printf "Transfer-Encoding: chunked\r\n\r\n"
    printf "4\r\n"
    printf "hell\r\n"
    printf "8\r\n"
    printf "12345678\r\n"
    printf "0\r\n\r\n"
    
    # printf "GET /api/v1/index.json HTTP/1.1\r\n"
    # printf "Host: default\r\n"
    # printf "Connection: keep-alive\r\n"
    # printf "\r\n"
    
    # printf "GET /v1/index.json HTTP/1.1\r\n"
    # printf "Host: default\r\n"
    # printf "Connection: close\r\n"
    # printf "\r\n"
) | nc localhost 8080
