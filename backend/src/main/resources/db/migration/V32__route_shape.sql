-- The route's shape, so a cached drive can still be checked for low bridges and weight limits.
-- Kept as the encoded polyline the router sent: a few hundred bytes for a drive that would be tens
-- of kilobytes as coordinates, and the decoding is already in the app.
--
-- Nullable on purpose. Rows cached before this column existed have no shape, and a route whose
-- shape could not be read has none either. Both have to read as "not known", never as "no roads".
ALTER TABLE route_cache ADD COLUMN shape TEXT;
