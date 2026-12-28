-- The shop is now called ClothesDev. A name an admin already changed is left alone.
ALTER TABLE store_settings ALTER COLUMN store_name SET DEFAULT 'ClothesDev';

UPDATE store_settings
SET store_name = 'ClothesDev'
WHERE store_name = 'MA Atelier';
