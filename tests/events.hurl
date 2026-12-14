
POST {{host}}/api/travel-plans
Content-Type: application/json
{
  "title": "Event Sourcing Trip",
  "budget": 1000.00,
  "currency": "EUR"
}

HTTP 201
[Captures]
es_plan_id: jsonpath "$.id"

PUT {{host}}/api/travel-plans/{{es_plan_id}}
Content-Type: application/json
{
  "budget": 1500.00,
  "version": 1
}

HTTP 200
[Asserts]
jsonpath "$.version" == 2
jsonpath "$.budget" == 1500.00

POST {{host}}/api/travel-plans/{{es_plan_id}}/locations
Content-Type: application/json
{
  "name": "Louvre"
}

HTTP 201
[Captures]
es_loc_a: jsonpath "$.id"

POST {{host}}/api/travel-plans/{{es_plan_id}}/locations
Content-Type: application/json
{
  "name": "Eiffel Tower"
}

HTTP 201
[Captures]
es_loc_b: jsonpath "$.id"

POST {{host}}/api/travel-plans/{{es_plan_id}}/locations
Content-Type: application/json
{
  "name": "Notre-Dame"
}

HTTP 201
[Captures]
es_loc_c: jsonpath "$.id"

PUT {{host}}/api/locations/{{es_loc_b}}
Content-Type: application/json
{
  "visit_order": 1,
  "version": 1
}

HTTP 200
[Asserts]
jsonpath "$.visit_order" == 1
jsonpath "$.version" == 2

PUT {{host}}/api/travel-plans/{{es_plan_id}}
Content-Type: application/json
{
  "title": "Lost update",
  "version": 1
}

HTTP 409
[Asserts]
jsonpath "$.current_version" == 2

DELETE {{host}}/api/locations/{{es_loc_c}}

HTTP 204

GET {{host}}/api/travel-plans/{{es_plan_id}}/history

HTTP 200
[Asserts]
jsonpath "$" count == 7
jsonpath "$[0].stream_version" == 1
jsonpath "$[0].event_type" == "TravelPlanCreated"
jsonpath "$[0].data.title" == "Event Sourcing Trip"
jsonpath "$[1].event_type" == "TravelPlanUpdated"
jsonpath "$[1].data.changed" count == 1
jsonpath "$[1].data.changed[0]" == "budget"
jsonpath "$[2].event_type" == "LocationAdded"
jsonpath "$[2].data.location_id" == "{{es_loc_a}}"
jsonpath "$[2].data.visit_order" == 1
jsonpath "$[4].data.visit_order" == 3
jsonpath "$[5].event_type" == "LocationUpdated"
jsonpath "$[5].data.visit_order" == 1
jsonpath "$[6].event_type" == "LocationRemoved"
jsonpath "$[6].stream_version" == 7
jsonpath "$[6].occurred_at" exists

GET {{host}}/api/travel-plans/{{es_plan_id}}

HTTP 200
[Asserts]
jsonpath "$.version" == 2
jsonpath "$.locations" count == 2
jsonpath "$.locations[0].id" == "{{es_loc_b}}"
jsonpath "$.locations[1].id" == "{{es_loc_a}}"
jsonpath "$.locations[1].visit_order" == 2
jsonpath "$.locations[1].version" == 2

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/2

HTTP 200
[Asserts]
jsonpath "$.budget" == 1500.00
jsonpath "$.version" == 2
jsonpath "$.locations" count == 0

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/5

HTTP 200
[Asserts]
jsonpath "$.locations" count == 3
jsonpath "$.locations[0].id" == "{{es_loc_a}}"
jsonpath "$.locations[1].id" == "{{es_loc_b}}"
jsonpath "$.locations[2].id" == "{{es_loc_c}}"

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/6

HTTP 200
[Asserts]
jsonpath "$.locations[0].id" == "{{es_loc_b}}"
jsonpath "$.locations[0].version" == 2
jsonpath "$.locations[1].id" == "{{es_loc_a}}"

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/99

HTTP 404

DELETE {{host}}/api/travel-plans/{{es_plan_id}}

HTTP 204

GET {{host}}/api/travel-plans/{{es_plan_id}}

HTTP 404

GET {{host}}/api/travel-plans/{{es_plan_id}}/history

HTTP 200
[Asserts]
jsonpath "$" count == 8
jsonpath "$[7].event_type" == "TravelPlanDeleted"

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/8

HTTP 404

GET {{host}}/api/travel-plans/{{es_plan_id}}/history/7

HTTP 200
[Asserts]
jsonpath "$.locations" count == 2

PUT {{host}}/api/travel-plans/{{es_plan_id}}
Content-Type: application/json
{
  "title": "Too late",
  "version": 2
}

HTTP 404

GET {{host}}/api/travel-plans/00000000-0000-4000-8000-000000000000/history

HTTP 404
