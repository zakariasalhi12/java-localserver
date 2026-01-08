#!/bin/bash
set -e

echo "Building project..."
make > /dev/null

echo "Starting server..."
java -cp bin server.Main -c config.conf > server_verify.log 2>&1 &
SERVER_PID=$!
sleep 2

# Create large file (50MB)
dd if=/dev/urandom of=www/large_async.dat bs=1M count=50 status=none
echo "Small file" > www/small_async.txt

echo "Starting slow large file download in background..."
# Rate limit to 1MB/s, so it takes ~50 seconds.
# We want to check if the server can serve the small file while this is happening.
curl --limit-rate 1M -s http://localhost:8080/large_async.dat > /dev/null &
CURL_PID=$!

sleep 1

echo "Requesting small file (should be instant)..."
START_TIME=$(date +%s%N)
curl -s http://localhost:8080/small_async.txt > download_small_async.txt
END_TIME=$(date +%s%N)
ELAPSED=$((($END_TIME - $START_TIME)/1000000))

echo "Small file request took $ELAPSED ms"

if [ $ELAPSED -gt 1000 ]; then
    echo "FAIL: Small file request blocked for too long!"
    kill $SERVER_PID
    kill $CURL_PID
    exit 1
else
    echo "SUCCESS: Small file served immediately."
fi

# Cleanup
kill $CURL_PID || true
kill $SERVER_PID
rm www/large_async.dat www/small_async.txt download_small_async.txt
