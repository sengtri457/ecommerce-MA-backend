-- Real products: accessories
-- Photos: Supabase Storage > catalog-media/products/accessories/<product-name>/1.jpg, 2.jpg
-- Run:    paste this file into the Supabase SQL Editor. Safe to run again after an edit.
--
-- Types you can use (category / subcategory):
--   bags-leather / small-leather
--   essentials / eyewear
--
-- Need a new type? Edit this, remove the dashes, and put it right after BEGIN:
-- INSERT INTO subcategories (category_id, slug, name)
-- SELECT c.id, 'new-type', 'New Type' FROM categories c JOIN departments d ON d.id = c.department_id
-- WHERE d.slug = 'accessories' AND c.slug = 'bags-leather' ON CONFLICT (category_id, slug) DO NOTHING;

BEGIN;

-- ===== PRODUCT 1 ===== For another product, copy from here to END PRODUCT.
-- Then change the ID in all 4 places (...0002, ...0003) and use new SKUs.
-- The price is 0 on purpose: the database refuses this file until you fill it in.
INSERT INTO products (
    uuid_id, subcategory_id, title, brand, description, material, care,
    base_price, original_price, discount_percent, is_new, is_featured
) VALUES (
    'a2400001-0000-4000-8000-000000000001',
    (SELECT s.id FROM subcategories s
       JOIN categories c  ON c.id = s.category_id
       JOIN departments d ON d.id = c.department_id
      WHERE d.slug = 'accessories' AND c.slug = 'bags-leather' AND s.slug = 'small-leather'),
    'PRODUCT NAME', 'ClothesDev',
    'DESCRIPTION', 'MATERIAL', 'HOW TO WASH',
    0.00,   -- price the customer pays
    0.00,   -- price before discount (same as above if there is none)
    0,      -- discount percent
    TRUE,   -- new
    FALSE   -- featured on the Home tab
)
ON CONFLICT (uuid_id) DO UPDATE SET
    subcategory_id = EXCLUDED.subcategory_id, title = EXCLUDED.title,
    brand = EXCLUDED.brand, description = EXCLUDED.description,
    material = EXCLUDED.material, care = EXCLUDED.care,
    base_price = EXCLUDED.base_price, original_price = EXCLUDED.original_price,
    discount_percent = EXCLUDED.discount_percent,
    is_new = EXCLUDED.is_new, is_featured = EXCLUDED.is_featured, updated_at = NOW();

-- Photos: replaced on every run. 1 = the main photo.
DELETE FROM product_images WHERE product_id =
    (SELECT id FROM products WHERE uuid_id = 'a2400001-0000-4000-8000-000000000001');

INSERT INTO product_images (product_id, image_url, display_order)
SELECT p.id, i.url, i.pos
FROM products p,
     (VALUES ('https://YOUR-REF.supabase.co/storage/v1/object/public/catalog-media/products/accessories/PRODUCT-NAME/1.jpg', 1),
             ('https://YOUR-REF.supabase.co/storage/v1/object/public/catalog-media/products/accessories/PRODUCT-NAME/2.jpg', 2)
     ) AS i(url, pos)
WHERE p.uuid_id = 'a2400001-0000-4000-8000-000000000001';

-- One row per colour + size. Stock is only set the first time, so a re-run cannot undo sales.
INSERT INTO product_variants (product_id, sku, color_name, color_hex, size, stock_quantity)
SELECT p.id, v.sku, v.color, v.hex, v.size, v.stock
FROM products p,
     (VALUES ('ACC-0001-BLK-S', 'Black', '#111111', 'S', 10),
             ('ACC-0001-BLK-M', 'Black', '#111111', 'M', 10)
     ) AS v(sku, color, hex, size, stock)
WHERE p.uuid_id = 'a2400001-0000-4000-8000-000000000001'
ON CONFLICT (sku) DO UPDATE SET
    color_name = EXCLUDED.color_name, color_hex = EXCLUDED.color_hex, size = EXCLUDED.size;
-- ===== END PRODUCT =====

COMMIT;
