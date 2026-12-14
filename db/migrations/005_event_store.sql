
CREATE TABLE IF NOT EXISTS event_streams (
    stream_id UUID PRIMARY KEY,
    version INTEGER NOT NULL CHECK (version > 0),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS events (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stream_id UUID NOT NULL REFERENCES event_streams(stream_id),
    stream_version INTEGER NOT NULL CHECK (stream_version > 0),
    event_type VARCHAR(50) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT unique_stream_version UNIQUE (stream_id, stream_version)
);

CREATE OR REPLACE FUNCTION forbid_event_change()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'events are append-only';
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE TRIGGER events_append_only
    BEFORE UPDATE OR DELETE ON events
    FOR EACH ROW EXECUTE FUNCTION forbid_event_change();

DROP TRIGGER IF EXISTS update_travel_plans_updated_at ON travel_plans;

INSERT INTO event_streams (stream_id, version, updated_at)
SELECT p.id, 1, NOW()
FROM travel_plans p
WHERE NOT EXISTS (SELECT 1 FROM event_streams s WHERE s.stream_id = p.id);

INSERT INTO events (stream_id, stream_version, event_type, payload, occurred_at)
SELECT p.id, 1, 'TravelPlanImported',
       jsonb_build_object(
           'title', p.title,
           'description', p.description,
           'start_date', p.start_date,
           'end_date', p.end_date,
           'budget', p.budget,
           'currency', p.currency,
           'is_public', p.is_public,
           'version', p.version,
           'created_at', p.created_at,
           'updated_at', p.updated_at,
           'locations', COALESCE((
               SELECT jsonb_agg(jsonb_build_object(
                          'location_id', l.id,
                          'name', l.name,
                          'address', l.address,
                          'latitude', l.latitude,
                          'longitude', l.longitude,
                          'visit_order', l.visit_order,
                          'arrival_date', l.arrival_date,
                          'departure_date', l.departure_date,
                          'budget', l.budget,
                          'notes', l.notes,
                          'version', l.version,
                          'created_at', l.created_at) ORDER BY l.visit_order)
               FROM locations l
               WHERE l.travel_plan_id = p.id), '[]'::jsonb)),
       NOW()
FROM travel_plans p
WHERE NOT EXISTS (SELECT 1 FROM events e WHERE e.stream_id = p.id);
