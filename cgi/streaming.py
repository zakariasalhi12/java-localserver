#!/usr/bin/env python3
import sys
import time

# Required CGI headers
print("Content-Type: text/plain")
print()

# Simulate a long-running process with slow output
for i in range(5):
    print(f"Line {i+1}: Processing...")
    sys.stdout.flush()
    time.sleep(1)

print("Done!")
sys.stdout.flush()

