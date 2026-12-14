#!/bin/sh
set -eu
cat > /tmp/s3.json <<JSON
{
  "identities": [
    {
      "name": "traveler-api",
      "credentials": [{"accessKey": "${S3_ACCESS_KEY}", "secretKey": "${S3_SECRET_KEY}"}],
      "actions": ["Read:${S3_BUCKET}", "Write:${S3_BUCKET}", "List:${S3_BUCKET}", "Admin:${S3_BUCKET}"]
    }
  ]
}
JSON
chmod 644 /tmp/s3.json
exec /entrypoint.sh server -dir=/data -s3 -s3.port=8333 -s3.config=/tmp/s3.json
