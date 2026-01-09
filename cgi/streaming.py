#!/usr/bin/env python3
import sys
import time

sys.stdout.write("Set-Cookie: sessionId=abc123\r\n")
sys.stdout.write("Set-Cookie: sessionId1=abc123\r\n")

sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write("Content-length: 5\r\n")
sys.stdout.write("\r\n") 

# Simulate a long-running process with slow output
for i in range(5):
    # print(f"Line {i+1}: Processing...")
    sys.stdout.flush()
    time.sleep(1)

print("Done!")
sys.stdout.flush()

