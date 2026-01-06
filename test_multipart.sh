#!/bin/bash
BOUNDARY="---------------------------974767299852498929531610575"
BODY=$(cat <<END
-----------------------------974767299852498929531610575
Content-Disposition: form-data; name="description"

some text
-----------------------------974767299852498929531610575
Content-Disposition: form-data; name="myFile"; filename="foo.txt"
Content-Type: text/plain

(content of the uploaded file)
-----------------------------974767299852498929531610575--
END
)

# Convert newlines to CRLF
BODY_CRLF=$(echo "$BODY" | sed 's/$/\r/')
LENGTH=$(echo -n "$BODY_CRLF" | wc -c)

echo "Sending Multipart Request (Length: $LENGTH)..."

(
    printf "POST /upload HTTP/1.1\r\n"
    printf "Host: localhost:8080\r\n"
    printf "Content-Type: multipart/form-data; boundary=$BOUNDARY\r\n"
    printf "Content-Length: $LENGTH\r\n"
    printf "\r\n"
    echo -n "$BODY_CRLF"
) | nc localhost 8080
