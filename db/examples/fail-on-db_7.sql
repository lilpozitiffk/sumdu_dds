ALTER TABLE travel_plans ADD COLUMN test_column TEXT;
DO $$
BEGIN
    IF current_database() = 'db_7' THEN
        RAISE EXCEPTION 'simulated failure in %', current_database();
    END IF;
END
$$;
