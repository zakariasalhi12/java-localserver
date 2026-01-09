#!/usr/bin/env python3

import os
import sys
from urllib.parse import parse_qs

# --- QUERY STRING ---
qs = parse_qs(os.environ.get("QUERY_STRING", ""))
name = qs.get("name", [""])[0]
age = qs.get("age", [""])[0]

# --- POST BODY ---
try:
    length = int(os.environ.get("CONTENT_LENGTH", 0))
except ValueError:
    length = 0

post_body = sys.stdin.read(length) if length > 0 else ""

sys.stdout.write("Content-Type: text/html\r\n")
body = f"""
<!DOCTYPE html>
<html>
<head>
    <title>CGI Test POST</title>
</head>
<body>
    <h1>CGI Test</h1>
    <p>Query name: {name}</p>
    <p>Query age: {age}</p>
    <p>POST body: {post_body}</p>
</body>
</html>
"""
sys.stdout.write(f"Content-Length: {len(body.encode('utf-8'))}\r\n\r\n")
sys.stdout.write(body)
sys.exit(0)
