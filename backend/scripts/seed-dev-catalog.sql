-- ============================================================================
-- MA E-Commerce: Idempotent Development Seed Dataset
-- Purpose: Populate catalog, variants, images, banners, promos, settings, and
--          a local dev customer/address for Flutter & Swagger testing.
-- Safe to run multiple times; DO NOT place in db/migration/ (dev-only).
-- ============================================================================

BEGIN;

-- 1. Departments (defensive guard alongside V1 base rows)
INSERT INTO departments (slug, name, display_order) VALUES
    ('women',       'Women',       1),
    ('men',         'Men',         2),
    ('kids',        'Kids',        3),
    ('accessories', 'Accessories', 4)
ON CONFLICT (slug) DO NOTHING;

-- 2. Categories across all 4 departments
INSERT INTO categories (department_id, slug, name, display_order) VALUES
    ((SELECT id FROM departments WHERE slug = 'women'),       'clothing',     'Clothing',       1),
    ((SELECT id FROM departments WHERE slug = 'women'),       'shoes',        'Shoes',          2),
    ((SELECT id FROM departments WHERE slug = 'women'),       'bags',         'Bags',           3),
    ((SELECT id FROM departments WHERE slug = 'men'),         'clothing',     'Clothing',       1),
    ((SELECT id FROM departments WHERE slug = 'men'),         'shoes',        'Shoes',          2),
    ((SELECT id FROM departments WHERE slug = 'kids'),        'clothing',     'Clothing',       1),
    ((SELECT id FROM departments WHERE slug = 'kids'),        'shoes',        'Shoes',          2),
    ((SELECT id FROM departments WHERE slug = 'accessories'), 'bags-leather', 'Bags & Leather', 1),
    ((SELECT id FROM departments WHERE slug = 'accessories'), 'essentials',   'Essentials',     2)
ON CONFLICT (department_id, slug) DO NOTHING;

-- 3. Subcategories (11 subcategories across all 4 departments)
INSERT INTO subcategories (category_id, slug, name) VALUES
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing'),
     'coats', 'Coats'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing'),
     'dresses', 'Dresses'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing'),
     'knitwear', 'Knitwear'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'shoes'),
     'heels', 'Heels'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'bags'),
     'leather-bags', 'Leather Bags'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'clothing'),
     'tailoring', 'Tailoring'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'shoes'),
     'sneakers', 'Sneakers'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'clothing'),
     'kids-outerwear', 'Kids Outerwear'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'shoes'),
     'kids-sneakers', 'Kids Sneakers'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'bags-leather'),
     'small-leather', 'Small Leather Goods'),
    ((SELECT c.id FROM categories c JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'essentials'),
     'eyewear', 'Eyewear')
ON CONFLICT (category_id, slug) DO NOTHING;

-- 4. Products (12 atelier products covering < $100 and >= $100 shipping thresholds)
INSERT INTO products (
    uuid_id, subcategory_id, title, brand, description, material, care,
    base_price, original_price, discount_percent, rating, review_count,
    is_new, is_featured, is_active
) VALUES
    ('a1000001-0000-4000-8000-000000000001',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing' AND s.slug = 'coats'),
     'Atelier Cashmere Overcoat', 'MA Atelier',
     'Tailored double-faced overcoat with structured shoulders and horn buttons.',
     '90% Virgin Wool, 10% Cashmere', 'Dry clean only',
     296.00, 370.00, 20, 4.9, 18, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000002',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing' AND s.slug = 'dresses'),
     'Silk Bias Slip Dress', 'MA Atelier',
     'Fluid midi dress cut on the bias for a draped evening silhouette.',
     '100% Mulberry Silk', 'Hand wash cold or dry clean',
     180.00, 200.00, 10, 4.8, 12, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000003',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing' AND s.slug = 'knitwear'),
     'Ribbed Merino Crewneck', 'MA Studio',
     'Fine-gauge ribbed knit sweater with elongated cuffs.',
     '100% Extra-Fine Merino Wool', 'Hand wash cold, dry flat',
     85.00, 85.00, 0, 4.7, 9, FALSE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000004',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'shoes' AND s.slug = 'heels'),
     'Sculpted Slingback Heel', 'MA Atelier',
     'Pointed-toe leather slingback with cushioned footbed.',
     '100% Italian Calfskin', 'Wipe with soft dry cloth',
     154.00, 220.00, 30, 4.9, 14, TRUE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-000000000005',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'bags' AND s.slug = 'leather-bags'),
     'Noir Structured Tote', 'MA Atelier',
     'Architectural everyday tote with suede lining and detachable strap.',
     'Full-Grain Pebbled Leather', 'Condition with neutral leather balm',
     240.00, 240.00, 0, 5.0, 21, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000006',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'clothing' AND s.slug = 'tailoring'),
     'Double-Breasted Wool Blazer', 'MA Atelier',
     'Half-canvas tailored blazer with peak lapels and horn closures.',
     '100% Super 120s Wool', 'Dry clean only',
     263.50, 310.00, 15, 4.8, 11, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000007',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'clothing' AND s.slug = 'tailoring'),
     'Crisp Poplin Atelier Shirt', 'MA Studio',
     'Minimalist concealed-placket shirt in breathable cotton poplin.',
     '100% Organic Cotton', 'Machine wash cold gentle cycle',
     76.50, 90.00, 15, 4.6, 7, FALSE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-000000000008',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'shoes' AND s.slug = 'sneakers'),
     'Minimalist Calfskin Trainer', 'MA Atelier',
     'Low-profile tonal sneaker hand-stitched onto a natural rubber cup sole.',
     'Italian Calfskin Upper, Natural Rubber Sole', 'Spot clean with damp cloth',
     165.00, 165.00, 0, 4.9, 16, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000009',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'clothing' AND s.slug = 'kids-outerwear'),
     'Quilted Cotton Heritage Jacket', 'MA Junior',
     'Lightweight diamond-quilted layer with soft cotton lining.',
     '100% Cotton Shell, Recycled Fill', 'Machine wash cold',
     68.00, 80.00, 15, 4.8, 6, TRUE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-00000000000a',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'shoes' AND s.slug = 'kids-sneakers'),
     'Canvas Everyday Low Sneaker', 'MA Junior',
     'Durable organic canvas sneaker with dual strap closure.',
     'Organic Cotton Canvas, Rubber Sole', 'Spot clean only',
     52.00, 52.00, 0, 4.7, 5, FALSE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-00000000000b',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'bags-leather' AND s.slug = 'small-leather'),
     'Bifold Calfskin Cardholder', 'MA Atelier',
     'Six-slot slim cardholder with hand-painted edge finishing.',
     '100% Smooth Calfskin', 'Keep away from moisture',
     48.00, 60.00, 20, 4.9, 25, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-00000000000c',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'essentials' AND s.slug = 'eyewear'),
     'Acetate Frame Sunglasses', 'MA Studio',
     'Sculpted Japanese acetate frame with UV400 tinted lenses.',
     'Cellulose Acetate, CR-39 Lenses', 'Clean with microfiber cloth',
     112.00, 140.00, 20, 4.8, 10, TRUE, FALSE, TRUE)
ON CONFLICT (uuid_id) DO NOTHING;

-- 5. Product Images
INSERT INTO product_images (id, product_id, image_url, display_order) VALUES
    ('b1000001-0000-4000-8000-000000000001', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'https://images.unsplash.com/photo-1539533018447-63fcce2678e3?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000002', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'https://images.unsplash.com/photo-1595777457583-95e059d581b8?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000003', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'https://images.unsplash.com/photo-1576566588028-4147f3842f27?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000004', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'https://images.unsplash.com/photo-1543163521-1bf539c55dd2?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000005', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'https://images.unsplash.com/photo-1584917865442-de89df76afd3?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000006', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'https://images.unsplash.com/photo-1507679799987-c73779587ccf?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000007', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000007'), 'https://images.unsplash.com/photo-1602810318383-e386cc2a3ccf?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000008', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008'), 'https://images.unsplash.com/photo-1549298916-b41d501d3772?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-000000000009', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000009'), 'https://images.unsplash.com/photo-1519238263530-99bdd11df2ea?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-00000000000a', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000a'), 'https://images.unsplash.com/photo-1514989940723-e8e51635b782?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-00000000000b', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b'), 'https://images.unsplash.com/photo-1627123424574-724758594e93?auto=format&fit=crop&w=900&q=80', 1),
    ('b1000001-0000-4000-8000-00000000000c', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000c'), 'https://images.unsplash.com/photo-1511499767150-a48a237f0083?auto=format&fit=crop&w=900&q=80', 1)
ON CONFLICT (id) DO NOTHING;

-- 6. Product Variants (SKUs covering XS-XL & shoes/one-size plus a price override)
INSERT INTO product_variants (
    product_id, sku, color_name, color_hex, size, stock_quantity, price_override, is_active
) VALUES
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-NOIR-S',  'Noir',      '#111111', 'S',  12, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-NOIR-M',  'Noir',      '#111111', 'M',  15, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-CAMEL-L', 'Camel',     '#C19A6B', 'L',   8, 310.00, TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'MA-DEV-SLIP-IVR-XS',  'Ivory',     '#F5F0E6', 'XS', 10, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'MA-DEV-SLIP-IVR-S',   'Ivory',     '#F5F0E6', 'S',  14, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'MA-DEV-KNIT-GRY-S',   'Heather',   '#8E8E93', 'S',  18, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'MA-DEV-KNIT-GRY-M',   'Heather',   '#8E8E93', 'M',  20, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'MA-DEV-HEEL-BLK-M',   'Onyx',      '#1C1C1E', 'M',  10, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'MA-DEV-HEEL-ESP-L',   'Espresso',  '#4B3621', 'L',   9, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'MA-DEV-TOTE-NOIR-OS', 'Noir',      '#111111', 'M',  16, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'MA-DEV-BLZR-CHR-M',   'Charcoal',  '#36454F', 'M',  12, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'MA-DEV-BLZR-CHR-L',   'Charcoal',  '#36454F', 'L',  10, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'MA-DEV-BLZR-CHR-XL',  'Charcoal',  '#36454F', 'XL',  8, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000007'), 'MA-DEV-SHRT-WHT-M',   'Optic',     '#FAFAFA', 'M',  22, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000007'), 'MA-DEV-SHRT-WHT-L',   'Optic',     '#FAFAFA', 'L',  18, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008'), 'MA-DEV-SNKR-BNE-M',   'Bone',      '#E3DAC9', 'M',  14, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008'), 'MA-DEV-SNKR-BNE-L',   'Bone',      '#E3DAC9', 'L',  12, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000009'), 'MA-DEV-KJKT-OLV-XS',  'Olive',     '#556B2F', 'XS', 15, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000009'), 'MA-DEV-KJKT-OLV-S',   'Olive',     '#556B2F', 'S',  15, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000a'), 'MA-DEV-KSNK-NVY-XS',  'Navy',      '#1B263B', 'XS', 20, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000a'), 'MA-DEV-KSNK-NVY-S',   'Navy',      '#1B263B', 'S',  20, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b'), 'MA-DEV-CARD-COG-M',   'Cognac',    '#8B4513', 'M',  25, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000c'), 'MA-DEV-EYEW-TRT-M',   'Tortoise',  '#6E472B', 'M',  15, NULL,   TRUE)
ON CONFLICT (sku) DO NOTHING;

-- 7. Active Hero Banners (3 scheduled banners)
INSERT INTO home_banners (
    id, title, subtitle, image_url, link_type, link_target, display_order, is_active, starts_at, expires_at
) VALUES
    ('c1000001-0000-4000-8000-000000000001',
     'ATELIER WINTER ARCHIVE',
     'Cashmere outerwear and sculptural tailoring, now live.',
     'https://images.unsplash.com/photo-1483985988635-7672837181c3?auto=format&fit=crop&w=1400&q=80',
     'DEPARTMENT', 'women', 1, TRUE,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days'),

    ('c1000001-0000-4000-8000-000000000002',
     'MONOLITH MEN''S TAILORING',
     'Fine Italian wool and minimalist leather essentials.',
     'https://images.unsplash.com/photo-1490578474895-699cd4e2cf59?auto=format&fit=crop&w=1400&q=80',
     'DEPARTMENT', 'men', 2, TRUE,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days'),

    ('c1000001-0000-4000-8000-000000000003',
     'CURATED LEATHER & EYEWEAR',
     'Up to 20% off signature small leather goods with FIRST20.',
     'https://images.unsplash.com/photo-1441986300917-64674bd600d8?auto=format&fit=crop&w=1400&q=80',
     'DEPARTMENT', 'accessories', 3, TRUE,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days')
ON CONFLICT (id) DO NOTHING;

-- 8. Promotions matching Flutter BagPromoCodeInput hint (FIRST20, VIP10)
INSERT INTO promotions (
    code, discount_type, discount_value, min_order_amount, max_discount_amount,
    max_usage, times_used, max_usage_per_user, starts_at, expires_at, is_active
) VALUES
    ('FIRST20', 'PERCENTAGE',   20.00,  0.00, 50.00, 500, 0, 1,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days', TRUE),
    ('VIP10',   'FIXED_AMOUNT', 10.00, 50.00,  NULL, 500, 0, 3,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days', TRUE)
ON CONFLICT (code) DO NOTHING;

-- 9. Store Settings default guard
INSERT INTO store_settings (store_name, support_email, support_phone, currency, exchange_rate_khr)
SELECT 'MA Atelier', 'contact@ma-atelier.com', '+855 23 999 888', 'USD', 4100.00
WHERE NOT EXISTS (SELECT 1 FROM store_settings);

-- 10. Optional local dev customer and default Phnom Penh address
INSERT INTO users (id, email, full_name, phone_number, tier, role, is_active)
SELECT
    '11111111-1111-1111-1111-111111111111',
    'dev.customer@ma-atelier.local',
    'Dev Customer',
    '+85512345678',
    'Member',
    'ROLE_CUSTOMER',
    TRUE
WHERE NOT EXISTS (
    SELECT 1 FROM users
    WHERE id = '11111111-1111-1111-1111-111111111111'
       OR email = 'dev.customer@ma-atelier.local'
);

INSERT INTO user_addresses (
    id, user_id, label, recipient_name, phone, street, city, country, postal_code, location, is_default
)
SELECT
    '22222222-2222-2222-2222-222222222222',
    '11111111-1111-1111-1111-111111111111',
    'Home',
    'Dev Customer',
    '+85512345678',
    'Building 42, Preah Norodom Blvd',
    'Phnom Penh',
    'Cambodia',
    '120101',
    ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326),
    TRUE
WHERE EXISTS (
    SELECT 1 FROM users WHERE id = '11111111-1111-1111-1111-111111111111'
)
AND NOT EXISTS (
    SELECT 1 FROM user_addresses
    WHERE user_id = '11111111-1111-1111-1111-111111111111' AND is_default = TRUE
)
ON CONFLICT (id) DO NOTHING;

COMMIT;
