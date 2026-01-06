#!/bin/bash
# Create a large file (12MB)
echo "Generating 12MB payload..."
dd if=/dev/zero of=large_payload.dat bs=1M count=12 status=none

echo "Sending Request..."
# Use curl to send 12MB body. Expect 413.
curl -v -X POST --data-binary @large_payload.dat http://localhost:8080/upload

# Cleanup
rm large_payload.dat
