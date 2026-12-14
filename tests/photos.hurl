
POST {{host}}/api/travel-plans
Content-Type: application/json
{
  "title": "Photo Test Plan"
}

HTTP 201
[Captures]
photo_plan_id: jsonpath "$.id"

POST {{host}}/api/travel-plans/{{photo_plan_id}}/locations
Content-Type: application/json
{
  "name": "Old Town Square"
}

HTTP 201
[Captures]
photo_location_id: jsonpath "$.id"
location_last_char: jsonpath "$.id" regex "(.)$"

POST {{host}}/api/locations/{{photo_location_id}}/photos
Content-Type: application/json
{
  "content_type": "application/pdf",
  "size_bytes": 949
}

HTTP 400
[Asserts]
jsonpath "$.error" == "Validation error"

POST {{host}}/api/locations/{{photo_location_id}}/photos
Content-Type: application/json
{
  "content_type": "image/jpeg",
  "size_bytes": 10485761
}

HTTP 400

POST {{host}}/api/locations/00000000-0000-4000-8000-000000000000/photos
Content-Type: application/json
{
  "content_type": "image/jpeg",
  "size_bytes": 949
}

HTTP 404

POST {{host}}/api/locations/{{photo_location_id}}/photos
Content-Type: application/json
{
  "content_type": "image/jpeg",
  "size_bytes": 949
}

HTTP 201
[Captures]
photo_id: jsonpath "$.photo_id"
upload_url: jsonpath "$.upload_url"
[Asserts]
jsonpath "$.method" == "PUT"
jsonpath "$.headers['Content-Type']" == "image/jpeg"
jsonpath "$.upload_url" contains "X-Amz-Signature="
jsonpath "$.confirm_url" == "/api/photos/{{photo_id}}/confirm"

GET {{host}}/api/photos/{{photo_id}}

HTTP 200
[Asserts]
jsonpath "$.id" endsWith "{{location_last_char}}"
jsonpath "$.status" == "pending"
jsonpath "$.download_url" not exists
jsonpath "$.object_key" not exists

POST {{host}}/api/photos/{{photo_id}}/confirm

HTTP 409

PUT {{upload_url}}
Content-Type: image/png
base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAUDBAQEAwUEBAQFBQUGBwwIBwcHBw8LCwkMEQ8SEhEPERETFhwXExQaFRERGCEYGh0dHx8fExciJCIeJBweHx7/2wBDAQUFBQcGBw4ICA4eFBEUHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh7/wAARCAAwAEADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD5hgsunFX4LL2rWgsvatCCy6cV+lVcYebgMftqZEFl04q/BZe1a8Fl7VfgsunFedVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21MmCy9qvwWXTitaCy6cVfgsvavOq4w+zwGP21POoLLpxV+Cy9q1oLL2rQgsunFdNXGH8YYDH7GRBZdOK0ILL2rWgsvar8Fl04rzquMPs8Bj9jJgsvar8Fl04rXgsunFX4LL2rzquMPs8Bj9jJgsvar8Fl04rWgsunFaEFl7V5tXGH2eAx+x5zBZdOKvwWXtWvBZe1X4LLpxXVVxh/GGAx+2pkwWXTir8Fl7VrQWXtWhBZdOK82rjD7PAY/bUyILL2q/BZdOK14LL2q/BZe1edVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21P/2Q==;

HTTP 403

PUT {{upload_url}}
Content-Type: image/jpeg
base64,dGhpcyBpcyBwbGFpbiB0ZXh0LCBub3QgYSBwaWN0dXJlCg==;

HTTP 403

PUT {{upload_url}}
Content-Type: image/jpeg
base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAUDBAQEAwUEBAQFBQUGBwwIBwcHBw8LCwkMEQ8SEhEPERETFhwXExQaFRERGCEYGh0dHx8fExciJCIeJBweHx7/2wBDAQUFBQcGBw4ICA4eFBEUHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh7/wAARCAAwAEADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD5hgsunFX4LL2rWgsvatCCy6cV+lVcYebgMftqZEFl04q/BZe1a8Fl7VfgsunFedVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21MmCy9qvwWXTitaCy6cVfgsvavOq4w+zwGP21POoLLpxV+Cy9q1oLL2rQgsunFdNXGH8YYDH7GRBZdOK0ILL2rWgsvar8Fl04rzquMPs8Bj9jJgsvar8Fl04rXgsunFX4LL2rzquMPs8Bj9jJgsvar8Fl04rWgsunFaEFl7V5tXGH2eAx+x5zBZdOKvwWXtWvBZe1X4LLpxXVVxh/GGAx+2pkwWXTir8Fl7VrQWXtWhBZdOK82rjD7PAY/bUyILL2q/BZdOK14LL2q/BZe1edVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21P/2Q==;

HTTP 200

POST {{host}}/api/photos/{{photo_id}}/confirm

HTTP 200
[Captures]
download_url: jsonpath "$.download_url"
object_url: jsonpath "$.download_url" regex "^([^?]+)"
[Asserts]
jsonpath "$.status" == "uploaded"
jsonpath "$.size_bytes" == 949
jsonpath "$.uploaded_at" exists

POST {{host}}/api/photos/{{photo_id}}/confirm

HTTP 200
[Asserts]
jsonpath "$.status" == "uploaded"

GET {{download_url}}

HTTP 200
[Asserts]
header "Content-Type" == "image/jpeg"
bytes count == 949

GET {{object_url}}

HTTP 403

GET {{host}}/api/locations/{{photo_location_id}}/photos

HTTP 200
[Asserts]
jsonpath "$" count == 1
jsonpath "$[0].id" == "{{photo_id}}"
jsonpath "$[0].download_url" exists

POST {{host}}/api/locations/{{photo_location_id}}/photos
Content-Type: application/json
{
  "content_type": "image/jpeg",
  "size_bytes": 34
}

HTTP 201
[Captures]
fake_photo_id: jsonpath "$.photo_id"
fake_upload_url: jsonpath "$.upload_url"

PUT {{fake_upload_url}}
Content-Type: image/jpeg
base64,dGhpcyBpcyBwbGFpbiB0ZXh0LCBub3QgYSBwaWN0dXJlCg==;

HTTP 200

POST {{host}}/api/photos/{{fake_photo_id}}/confirm

HTTP 400
[Asserts]
jsonpath "$.details[0]" contains "does not match"

GET {{host}}/api/locations/{{photo_location_id}}/photos

HTTP 200
[Asserts]
jsonpath "$" count == 1

DELETE {{host}}/api/photos/{{photo_id}}

HTTP 204

GET {{download_url}}

HTTP 404

GET {{host}}/api/photos/{{photo_id}}

HTTP 404

POST {{host}}/api/locations/{{photo_location_id}}/photos
Content-Type: application/json
{
  "content_type": "image/jpeg",
  "size_bytes": 949
}

HTTP 201
[Captures]
second_photo_id: jsonpath "$.photo_id"
second_upload_url: jsonpath "$.upload_url"

PUT {{second_upload_url}}
Content-Type: image/jpeg
base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAUDBAQEAwUEBAQFBQUGBwwIBwcHBw8LCwkMEQ8SEhEPERETFhwXExQaFRERGCEYGh0dHx8fExciJCIeJBweHx7/2wBDAQUFBQcGBw4ICA4eFBEUHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh7/wAARCAAwAEADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD5hgsunFX4LL2rWgsvatCCy6cV+lVcYebgMftqZEFl04q/BZe1a8Fl7VfgsunFedVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21MmCy9qvwWXTitaCy6cVfgsvavOq4w+zwGP21POoLLpxV+Cy9q1oLL2rQgsunFdNXGH8YYDH7GRBZdOK0ILL2rWgsvar8Fl04rzquMPs8Bj9jJgsvar8Fl04rXgsunFX4LL2rzquMPs8Bj9jJgsvar8Fl04rWgsunFaEFl7V5tXGH2eAx+x5zBZdOKvwWXtWvBZe1X4LLpxXVVxh/GGAx+2pkwWXTir8Fl7VrQWXtWhBZdOK82rjD7PAY/bUyILL2q/BZdOK14LL2q/BZe1edVxh9ngMftqZMFl7VfgsunFa0Fl04rQgsvavOq4w+0wGP21P/2Q==;

HTTP 200

POST {{host}}/api/photos/{{second_photo_id}}/confirm

HTTP 200
[Captures]
second_download_url: jsonpath "$.download_url"

DELETE {{host}}/api/travel-plans/{{photo_plan_id}}

HTTP 204

GET {{host}}/api/photos/{{fake_photo_id}}

HTTP 404

GET {{host}}/api/photos/{{second_photo_id}}

HTTP 404

GET {{second_download_url}}

HTTP 404
