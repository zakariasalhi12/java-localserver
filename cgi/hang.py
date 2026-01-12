#!/usr/bin/env python3
import sys
import time

sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write("\r\n")

# Hang the process indefinitely to test server timeouts
while True:
    time.sleep(1)