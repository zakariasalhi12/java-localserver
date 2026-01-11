#!/usr/bin/env python3
import sys
import time

# This script tries to set Content-Length, but the server should ignore it and use chunked encoding.
body = "This is a fixed length body."
length = len(body)

sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write(f"Content-Length: {length}\r\n")
sys.stdout.write("\r\n") # End of headers
sys.stdout.flush()

time.sleep(0.5)
sys.stdout.write(body)
sys.stdout.flush()
