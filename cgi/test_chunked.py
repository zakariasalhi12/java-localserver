#!/usr/bin/env python3
import sys
import time

# Helper script to test chunked encoding
# We must use \r\n for headers because the server parser is strict.

sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write("X-Custom-Header: Test\r\n")
sys.stdout.write("\r\n") # End of headers
sys.stdout.flush()

# Output some data
# Body data doesn't strictly need \r\n unless we care about formatting, but let's use it for consistency/netcat
sys.stdout.write("Chunk 1\n")
sys.stdout.flush()
time.sleep(0.5)
sys.stdout.write("Chunk 2\n")
sys.stdout.flush()
