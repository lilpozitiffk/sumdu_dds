POST {{host}}/api/travel-plans
Content-Type: application/json
{
  "title": "Location Versioning Plan"
}
HTTP 201
[Captures]
plan_id: jsonpath "$.id"

POST {{host}}/api/travel-plans/{{plan_id}}/locations
Content-Type: application/json
{
  "name": "Paris",
  "budget": 50.00,
  "notes": "Book tickets"
}
HTTP 201
[Captures]
paris_id: jsonpath "$.id"
[Asserts]
jsonpath "$.version" == 1
jsonpath "$.visit_order" == 1

POST {{host}}/api/travel-plans/{{plan_id}}/locations
Content-Type: application/json
{
  "name": "Rome"
}
HTTP 201
[Captures]
rome_id: jsonpath "$.id"

POST {{host}}/api/travel-plans/{{plan_id}}/locations
Content-Type: application/json
{
  "name": "Madrid"
}
HTTP 201
[Captures]
madrid_id: jsonpath "$.id"
[Asserts]
jsonpath "$.visit_order" == 3

PUT {{host}}/api/locations/{{paris_id}}
Content-Type: application/json
{
  "budget": 75.00,
  "version": 1
}
HTTP 200
[Asserts]
jsonpath "$.budget" == 75.00
jsonpath "$.notes" == "Book tickets"
jsonpath "$.version" == 2

PUT {{host}}/api/locations/{{paris_id}}
Content-Type: application/json
{
  "notes": "Tickets booked!",
  "version": 1
}
HTTP 409
[Asserts]
jsonpath "$.error" contains "Conflict"
jsonpath "$.error" contains "modified"
jsonpath "$.current_version" == 2

PUT {{host}}/api/locations/{{paris_id}}
Content-Type: application/json
{
  "notes": "Tickets booked!",
  "version": 2
}
HTTP 200
[Asserts]
jsonpath "$.budget" == 75.00
jsonpath "$.notes" == "Tickets booked!"
jsonpath "$.version" == 3

PUT {{host}}/api/locations/{{paris_id}}
Content-Type: application/json
{
  "notes": "No version"
}
HTTP 400
[Asserts]
jsonpath "$.error" contains "Validation error"

PUT {{host}}/api/locations/{{madrid_id}}
Content-Type: application/json
{
  "visit_order": 1,
  "version": 1
}
HTTP 200
[Asserts]
jsonpath "$.visit_order" == 1
jsonpath "$.version" == 2

GET {{host}}/api/travel-plans/{{plan_id}}
HTTP 200
[Asserts]
jsonpath "$.locations" count == 3
jsonpath "$.locations[0].name" == "Madrid"
jsonpath "$.locations[1].name" == "Paris"
jsonpath "$.locations[2].name" == "Rome"
jsonpath "$.locations[1].visit_order" == 2
jsonpath "$.locations[2].visit_order" == 3

PUT {{host}}/api/locations/{{rome_id}}
Content-Type: application/json
{
  "name": "Rome (stale)",
  "version": 1
}
HTTP 409
[Asserts]
jsonpath "$.current_version" == 2

DELETE {{host}}/api/travel-plans/{{plan_id}}
HTTP 204
