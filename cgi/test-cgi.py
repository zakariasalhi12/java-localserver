#!/usr/bin/env python3

import os
from urllib.parse import parse_qs

# Parse query string
qs = parse_qs(os.environ.get("QUERY_STRING", ""))

name = qs.get("name", ["Unknown"])[0]
age = qs.get("age", ["Unknown"])[0]

print(f"""
<!DOCTYPE html>
<html>
<head>
    <title>CGI Test</title>
</head>
<body>
    <h1>CGI is working</h1>
    <p>Name: {name}</p>
    <p>Age: {age}</p>
</body>
</html>
""")
