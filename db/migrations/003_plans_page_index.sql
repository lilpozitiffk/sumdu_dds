CREATE INDEX IF NOT EXISTS idx_travel_plans_page ON travel_plans (updated_at DESC, id);
DROP INDEX IF EXISTS idx_travel_plans_updated;
