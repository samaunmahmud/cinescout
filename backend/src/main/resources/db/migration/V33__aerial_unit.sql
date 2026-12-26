-- The aerial unit's aircraft and the height its shots are flown at, per project. A production flies one aerial
-- unit, so these sit beside the project's other working thresholds rather than on each scene. All four are
-- nullable: a production with no drone work leaves them unset and gets no aerial section in its logistics.
-- The limits are the manufacturer's published wind figures in km/h; the height is metres above ground and is
-- capped at 180, the highest level the forecast reports wind at.
ALTER TABLE projects
    ADD COLUMN aerial_aircraft      TEXT    CHECK (char_length(aerial_aircraft) <= 120),
    ADD COLUMN aerial_in_flight_kmh INTEGER CHECK (aerial_in_flight_kmh BETWEEN 5 AND 200),
    ADD COLUMN aerial_takeoff_kmh   INTEGER CHECK (aerial_takeoff_kmh BETWEEN 5 AND 200),
    ADD COLUMN aerial_height_m      INTEGER CHECK (aerial_height_m BETWEEN 1 AND 180);

-- An aerial unit is either described or not: the three figures stand or fall together.
ALTER TABLE projects
    ADD CONSTRAINT ck_projects_aerial_complete CHECK (
        (aerial_in_flight_kmh IS NULL AND aerial_takeoff_kmh IS NULL AND aerial_height_m IS NULL)
        OR (aerial_in_flight_kmh IS NOT NULL AND aerial_takeoff_kmh IS NOT NULL AND aerial_height_m IS NOT NULL)
    );
