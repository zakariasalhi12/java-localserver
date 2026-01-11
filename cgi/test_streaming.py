#!/usr/bin/env python3
import sys
import time

# 1. Print valid CGI Headers
sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write("Transfer-Encoding: chunked\r\n") 
sys.stdout.write("\r\n")

# Flush headers immediately so the server sees them
sys.stdout.flush()

# Padding to force browser implementation to flush (browsers often buffer 4KB)
sys.stdout.write("<!-- " + (" " * 4096) + " -->\r\n")
sys.stdout.flush()

# 2. Simulate slow streaming
messages = [
    "First line of data...",
    "Second line, waiting...",
    "Third line, almost done...",
    "Final line, goodbye!"
]

for msg in messages:
    # Print the line
    print(msg)
    
    # CRITICAL: Flush stdout. 
    # Without this, Python itself buffers the output.
    # But even WITH this, the OS Pipe + Java 'available()' might fail 
    # if we don't fix the server Side.
    sys.stdout.flush()
    
    # Sleep to force the server to wait/poll
    time.sleep(1.5)
