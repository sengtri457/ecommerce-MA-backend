-- ============================================================================
-- MA E-Commerce: Comprehensive Idempotent Development Seed Dataset
-- Purpose: Populate ALL active commerce tables (catalog, 24 gallery images,
--          variants, banners, promos, settings, warehouse, reviews, addresses,
--          wishlist, cart, orders, order history, inventory reservations,
--          payment transactions, payment history, promotion usages, refunds)
--          for Flutter mobile and Scalar/Swagger testing.
-- Safe to run multiple times on both Supabase PostgreSQL and local Docker DB.
-- DO NOT place in db/migration/ (dev/staging-only seed script).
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
     296.00, 370.00, 20, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000002',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing' AND s.slug = 'dresses'),
     'Silk Bias Slip Dress', 'MA Atelier',
     'Fluid midi dress cut on the bias for a draped evening silhouette.',
     '100% Mulberry Silk', 'Hand wash cold or dry clean',
     180.00, 200.00, 10, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000003',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'clothing' AND s.slug = 'knitwear'),
     'Ribbed Merino Crewneck', 'MA Studio',
     'Fine-gauge ribbed knit sweater with elongated cuffs.',
     '100% Extra-Fine Merino Wool', 'Hand wash cold, dry flat',
     85.00, 85.00, 0, 5.0, 0, FALSE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000004',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'shoes' AND s.slug = 'heels'),
     'Sculpted Slingback Heel', 'MA Atelier',
     'Pointed-toe leather slingback with cushioned footbed.',
     '100% Italian Calfskin', 'Wipe with soft dry cloth',
     154.00, 220.00, 30, 5.0, 0, TRUE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-000000000005',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'women' AND c.slug = 'bags' AND s.slug = 'leather-bags'),
     'Noir Structured Tote', 'MA Atelier',
     'Architectural everyday tote with suede lining and detachable strap.',
     'Full-Grain Pebbled Leather', 'Condition with neutral leather balm',
     240.00, 240.00, 0, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000006',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'clothing' AND s.slug = 'tailoring'),
     'Double-Breasted Wool Blazer', 'MA Atelier',
     'Half-canvas tailored blazer with peak lapels and horn closures.',
     '100% Super 120s Wool', 'Dry clean only',
     263.50, 310.00, 15, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000007',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'clothing' AND s.slug = 'tailoring'),
     'Crisp Poplin Atelier Shirt', 'MA Studio',
     'Minimalist concealed-placket shirt in breathable cotton poplin.',
     '100% Organic Cotton', 'Machine wash cold gentle cycle',
     76.50, 90.00, 15, 5.0, 0, FALSE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-000000000008',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'men' AND c.slug = 'shoes' AND s.slug = 'sneakers'),
     'Minimalist Calfskin Trainer', 'MA Atelier',
     'Low-profile tonal sneaker hand-stitched onto a natural rubber cup sole.',
     'Italian Calfskin Upper, Natural Rubber Sole', 'Spot clean with damp cloth',
     165.00, 165.00, 0, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-000000000009',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'clothing' AND s.slug = 'kids-outerwear'),
     'Quilted Cotton Heritage Jacket', 'MA Junior',
     'Lightweight diamond-quilted layer with soft cotton lining.',
     '100% Cotton Shell, Recycled Fill', 'Machine wash cold',
     68.00, 80.00, 15, 5.0, 0, TRUE, FALSE, TRUE),

    ('a1000001-0000-4000-8000-00000000000a',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'kids' AND c.slug = 'shoes' AND s.slug = 'kids-sneakers'),
     'Canvas Everyday Low Sneaker', 'MA Junior',
     'Durable organic canvas sneaker with dual strap closure.',
     'Organic Cotton Canvas, Rubber Sole', 'Spot clean only',
     52.00, 52.00, 0, 5.0, 0, FALSE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-00000000000b',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'bags-leather' AND s.slug = 'small-leather'),
     'Bifold Calfskin Cardholder', 'MA Atelier',
     'Six-slot slim cardholder with hand-painted edge finishing.',
     '100% Smooth Calfskin', 'Keep away from moisture',
     48.00, 60.00, 20, 5.0, 0, TRUE, TRUE, TRUE),

    ('a1000001-0000-4000-8000-00000000000c',
     (SELECT s.id FROM subcategories s JOIN categories c ON c.id = s.category_id JOIN departments d ON d.id = c.department_id WHERE d.slug = 'accessories' AND c.slug = 'essentials' AND s.slug = 'eyewear'),
     'Acetate Frame Sunglasses', 'MA Studio',
     'Sculpted Japanese acetate frame with UV400 tinted lenses.',
     'Cellulose Acetate, CR-39 Lenses', 'Clean with microfiber cloth',
     112.00, 140.00, 20, 5.0, 0, TRUE, FALSE, TRUE)
ON CONFLICT (uuid_id) DO NOTHING;

-- 5. Product Images (24 images = 2 swipeable gallery photos per product)
INSERT INTO product_images (id, product_id, image_url, display_order) VALUES
    ('b1000001-0000-4000-8000-000000000001', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'https://images.unsplash.com/photo-1539533018447-63fcce2678e3?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000001', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'https://images.unsplash.com/photo-1548624313-0396c75e4b1a?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000002', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'https://images.unsplash.com/photo-1595777457583-95e059d581b8?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000002', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'https://images.unsplash.com/photo-1566174053879-31528523f8ae?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000003', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'https://images.unsplash.com/photo-1576566588028-4147f3842f27?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000003', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'https://images.unsplash.com/photo-1434389677669-e08b4cac3105?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000004', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'https://images.unsplash.com/photo-1543163521-1bf539c55dd2?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000004', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'https://images.unsplash.com/photo-1596702876489-9d11e5806161?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000005', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'https://images.unsplash.com/photo-1584917865442-de89df76afd3?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000005', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'https://images.unsplash.com/photo-1590874103328-eac38a683ce7?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000006', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'https://images.unsplash.com/photo-1507679799987-c73779587ccf?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000006', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006'), 'https://images.unsplash.com/photo-1593030761757-71fae45fa0e7?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000007', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000007'), 'https://images.unsplash.com/photo-1602810318383-e386cc2a3ccf?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000007', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000007'), 'https://images.unsplash.com/photo-1598033129183-c4f50c736f10?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000008', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008'), 'https://images.unsplash.com/photo-1549298916-b41d501d3772?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000008', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008'), 'https://images.unsplash.com/photo-1600269452121-4f2416e55c28?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-000000000009', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000009'), 'https://images.unsplash.com/photo-1519238263530-99bdd11df2ea?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-000000000009', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000009'), 'https://images.unsplash.com/photo-1503919545889-aef636e10ad4?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-00000000000a', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000a'), 'https://images.unsplash.com/photo-1514989940723-e8e51635b782?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-00000000000a', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000a'), 'https://images.unsplash.com/photo-1560769629-975ec94e6a86?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-00000000000b', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b'), 'https://images.unsplash.com/photo-1627123424574-724758594e93?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-00000000000b', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b'), 'https://images.unsplash.com/photo-1606503825008-909a67e63c3d?auto=format&fit=crop&w=900&q=80', 2),

    ('b1000001-0000-4000-8000-00000000000c', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000c'), 'https://images.unsplash.com/photo-1511499767150-a48a237f0083?auto=format&fit=crop&w=900&q=80', 1),
    ('b2000001-0000-4000-8000-00000000000c', (SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000c'), 'https://images.unsplash.com/photo-1572635196237-14b3f281503f?auto=format&fit=crop&w=900&q=80', 2)
ON CONFLICT (id) DO NOTHING;

-- 6. Product Variants (26 active variants across XS-XL, colors, and a price override)
INSERT INTO product_variants (
    product_id, sku, color_name, color_hex, size, stock_quantity, price_override, is_active
) VALUES
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-NOIR-S',  'Noir',      '#111111', 'S',  12, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-NOIR-M',  'Noir',      '#111111', 'M',  15, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001'), 'MA-DEV-COAT-CAMEL-L', 'Camel',     '#C19A6B', 'L',   8, 310.00, TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'MA-DEV-SLIP-IVR-XS',  'Ivory',     '#F5F0E6', 'XS', 10, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'MA-DEV-SLIP-IVR-S',   'Ivory',     '#F5F0E6', 'S',  14, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002'), 'MA-DEV-SLIP-NOIR-M',  'Noir',      '#111111', 'M',  11, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'MA-DEV-KNIT-GRY-S',   'Heather',   '#8E8E93', 'S',  18, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003'), 'MA-DEV-KNIT-GRY-M',   'Heather',   '#8E8E93', 'M',  20, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'MA-DEV-HEEL-BLK-M',   'Onyx',      '#1C1C1E', 'M',  10, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004'), 'MA-DEV-HEEL-ESP-L',   'Espresso',  '#4B3621', 'L',   9, NULL,   TRUE),

    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'MA-DEV-TOTE-NOIR-OS', 'Noir',      '#111111', 'M',  16, NULL,   TRUE),
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005'), 'MA-DEV-TOTE-COG-OS',  'Cognac',    '#8B4513', 'M',  10, NULL,   TRUE),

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
    ((SELECT id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b'), 'MA-DEV-CARD-NOIR-M',  'Noir',      '#111111', 'M',  20, NULL,   TRUE),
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

-- 8. Promotions (FIRST20 & ATELIER15 ready for live checkout; VIP10 used once below)
INSERT INTO promotions (
    code, discount_type, discount_value, min_order_amount, max_discount_amount,
    max_usage, times_used, max_usage_per_user, starts_at, expires_at, is_active
) VALUES
    ('FIRST20',   'PERCENTAGE',   20.00,   0.00, 50.00, 500, 0, 1,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days', TRUE),
    ('VIP10',     'FIXED_AMOUNT', 10.00,  50.00,  NULL, 500, 0, 3,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days', TRUE),
    ('ATELIER15', 'PERCENTAGE',   15.00, 100.00, 40.00, 500, 0, 2,
     NOW() - INTERVAL '1 day', NOW() + INTERVAL '90 days', TRUE)
ON CONFLICT (code) DO NOTHING;

-- 9. Store Settings & Warehouse default guards
INSERT INTO store_settings (store_name, support_email, support_phone, currency, exchange_rate_khr)
SELECT 'MA Atelier', 'contact@ma-atelier.com', '+855 23 999 888', 'USD', 4100.00
WHERE NOT EXISTS (SELECT 1 FROM store_settings);

INSERT INTO warehouses (name, address, city, country, location)
SELECT 'MA Central Atelier', 'Building 42, Norodom Blvd', 'Phnom Penh', 'Cambodia',
       ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326)
WHERE NOT EXISTS (SELECT 1 FROM warehouses WHERE name = 'MA Central Atelier');

-- 10. Fallback & community reviewer users (idempotent)
INSERT INTO users (id, email, full_name, phone_number, tier, role, is_active)
SELECT '11111111-1111-1111-1111-111111111111', 'dev.customer@ma-atelier.local', 'Dev Customer', '+85512345678', 'Member', 'ROLE_CUSTOMER', TRUE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = '11111111-1111-1111-1111-111111111111' OR email = 'dev.customer@ma-atelier.local');

INSERT INTO users (id, email, full_name, phone_number, tier, role, is_active)
SELECT '11111111-1111-1111-1111-111111111112', 'dev.admin@ma-atelier.local', 'Dev Admin', '+85512345000', 'Atelier', 'ROLE_ADMIN', TRUE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = '11111111-1111-1111-1111-111111111112' OR email = 'dev.admin@ma-atelier.local');

INSERT INTO users (id, email, full_name, phone_number, tier, role, is_active)
SELECT '11111111-1111-1111-1111-111111111113', 'sophia.chen@ma-atelier.local', 'Sophia Chen', '+85512999111', 'VIP', 'ROLE_CUSTOMER', TRUE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = '11111111-1111-1111-1111-111111111113' OR email = 'sophia.chen@ma-atelier.local');

-- 11. User-owned commerce data (addresses, wishlist, cart, orders, payments, refunds, reviews)
DO $$
DECLARE
    v_customer_id     UUID;
    v_admin_id        UUID;
    v_reviewer_a_id   UUID;
    v_reviewer_b_id   UUID;
    v_warehouse_id    UUID;
    v_addr_home_id    UUID := '22222222-2222-4000-8000-000000000001';
    v_addr_office_id  UUID := '22222222-2222-4000-8000-000000000002';
    v_order_addr_id   UUID;
    v_promo_vip10_id  UUID;

    v_prod_coat_id    INT;
    v_prod_slip_id    INT;
    v_prod_knit_id    INT;
    v_prod_heel_id    INT;
    v_prod_tote_id    INT;
    v_prod_blzr_id    INT;
    v_prod_snkr_id    INT;
    v_prod_card_id    INT;
    v_prod_eyew_id    INT;

    v_var_coat_m_id   UUID;
    v_var_slip_s_id   UUID;
    v_var_knit_m_id   UUID;
    v_var_snkr_m_id   UUID;
    v_var_card_m_id   UUID;

    v_ord_paid1_id    UUID := '33333333-3333-4000-8000-000000000001';
    v_ord_paid2_id    UUID := '33333333-3333-4000-8000-000000000002';
    v_ord_refund3_id  UUID := '33333333-3333-4000-8000-000000000003';
    v_ord_cancel4_id  UUID := '33333333-3333-4000-8000-000000000004';

    v_pay_1_id        UUID := '37777777-7777-4000-8000-000000000001';
    v_pay_2_id        UUID := '37777777-7777-4000-8000-000000000002';
    v_pay_3_id        UUID := '37777777-7777-4000-8000-000000000003';
    v_pay_4_id        UUID := '37777777-7777-4000-8000-000000000004';
BEGIN
    -- Prefer newest real active ROLE_CUSTOMER (e.g. Supabase Auth signup) over fallback user
    SELECT id INTO v_customer_id
    FROM users
    WHERE role = 'ROLE_CUSTOMER'
      AND is_active = TRUE
      AND id NOT IN (
          '11111111-1111-1111-1111-111111111111',
          '11111111-1111-1111-1111-111111111113'
      )
    ORDER BY created_at DESC
    LIMIT 1;

    IF v_customer_id IS NULL THEN
        SELECT id INTO v_customer_id
        FROM users
        WHERE id = '11111111-1111-1111-1111-111111111111'
           OR email = 'dev.customer@ma-atelier.local'
        ORDER BY created_at ASC
        LIMIT 1;
    END IF;

    -- Prefer newest real active ROLE_ADMIN over fallback admin
    SELECT id INTO v_admin_id
    FROM users
    WHERE role = 'ROLE_ADMIN'
      AND is_active = TRUE
      AND id <> '11111111-1111-1111-1111-111111111112'
    ORDER BY created_at DESC
    LIMIT 1;

    IF v_admin_id IS NULL THEN
        SELECT id INTO v_admin_id
        FROM users
        WHERE id = '11111111-1111-1111-1111-111111111112'
           OR email = 'dev.admin@ma-atelier.local'
        ORDER BY created_at ASC
        LIMIT 1;
    END IF;

    SELECT id INTO v_reviewer_a_id
    FROM users
    WHERE id = '11111111-1111-1111-1111-111111111113'
       OR email = 'sophia.chen@ma-atelier.local'
    LIMIT 1;

    SELECT id INTO v_reviewer_b_id
    FROM users
    WHERE id = '11111111-1111-1111-1111-111111111111'
       OR email = 'dev.customer@ma-atelier.local'
    LIMIT 1;

    SELECT id INTO v_warehouse_id FROM warehouses ORDER BY name ASC LIMIT 1;
    SELECT id INTO v_promo_vip10_id FROM promotions WHERE code = 'VIP10' LIMIT 1;

    SELECT id INTO v_prod_coat_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000001';
    SELECT id INTO v_prod_slip_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000002';
    SELECT id INTO v_prod_knit_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000003';
    SELECT id INTO v_prod_heel_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000004';
    SELECT id INTO v_prod_tote_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000005';
    SELECT id INTO v_prod_blzr_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000006';
    SELECT id INTO v_prod_snkr_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-000000000008';
    SELECT id INTO v_prod_card_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000b';
    SELECT id INTO v_prod_eyew_id FROM products WHERE uuid_id = 'a1000001-0000-4000-8000-00000000000c';

    SELECT id INTO v_var_coat_m_id FROM product_variants WHERE sku = 'MA-DEV-COAT-NOIR-M';
    SELECT id INTO v_var_slip_s_id FROM product_variants WHERE sku = 'MA-DEV-SLIP-IVR-S';
    SELECT id INTO v_var_knit_m_id FROM product_variants WHERE sku = 'MA-DEV-KNIT-GRY-M';
    SELECT id INTO v_var_snkr_m_id FROM product_variants WHERE sku = 'MA-DEV-SNKR-BNE-M';
    SELECT id INTO v_var_card_m_id FROM product_variants WHERE sku = 'MA-DEV-CARD-COG-M';

    RAISE NOTICE 'Seeding user-owned data for customer_id=% and admin_id=%', v_customer_id, v_admin_id;

    -- 11a. Addresses (Home default guarded against uq_user_addresses_single_default, Office secondary)
    INSERT INTO user_addresses (
        id, user_id, label, recipient_name, phone, street, city, country, postal_code, location, is_default
    )
    SELECT
        v_addr_home_id, v_customer_id, 'Home', 'Sok Dara', '+85512345678',
        'Building 42, Preah Norodom Blvd', 'Phnom Penh', 'Cambodia', '120101',
        ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326), TRUE
    WHERE NOT EXISTS (
        SELECT 1 FROM user_addresses WHERE user_id = v_customer_id AND is_default = TRUE
    )
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO user_addresses (
        id, user_id, label, recipient_name, phone, street, city, country, postal_code, location, is_default
    ) VALUES (
        v_addr_office_id, v_customer_id, 'Office', 'Sok Dara', '+85512345678',
        'Exchange Square, St 106, Wat Phnom', 'Phnom Penh', 'Cambodia', '120211',
        ST_SetSRID(ST_MakePoint(104.9182, 11.5738), 4326), FALSE
    )
    ON CONFLICT (id) DO NOTHING;

    SELECT id INTO v_order_addr_id
    FROM user_addresses
    WHERE user_id = v_customer_id
    ORDER BY is_default DESC, created_at ASC
    LIMIT 1;

    -- 11b. Wishlist (3 products)
    INSERT INTO user_wishlist (user_id, product_id) VALUES
        (v_customer_id, v_prod_slip_id),
        (v_customer_id, v_prod_tote_id),
        (v_customer_id, v_prod_eyew_id)
    ON CONFLICT (user_id, product_id) DO NOTHING;

    -- 11c. Shopping Bag (2 selected items totaling $133.00; unchecking one shows $2.50 shipping live)
    INSERT INTO user_cart_items (user_id, variant_id, quantity, is_selected) VALUES
        (v_customer_id, v_var_knit_m_id, 1, TRUE),
        (v_customer_id, v_var_card_m_id, 1, TRUE)
    ON CONFLICT (user_id, variant_id) DO NOTHING;

    -- 11d. Orders (4 states: PAID x2, REFUNDED, CANCELLED)
    INSERT INTO orders (
        id, order_number, idempotency_key, customer_id, promotion_id, warehouse_id,
        status, subtotal, shipping_fee, discount_amount, total_amount,
        shipping_address_id, recipient_name, recipient_phone, shipping_street, shipping_city, shipping_country,
        destination_location, payment_method, payment_currency, exchange_rate,
        khqr_md5, khqr_expires_at, payment_transaction_id, notes, created_at, updated_at
    ) VALUES
        -- Order 1: PAID, no refund & no customer review yet (ready to test BOTH in Flutter)
        (v_ord_paid1_id, 'MA-DEV-PAID-001', 'seed-order-paid-001', v_customer_id, NULL, v_warehouse_id,
         'PAID'::order_status_enum, 296.00, 0.00, 0.00, 296.00,
         v_order_addr_id, 'Sok Dara', '+85512345678', 'Building 42, Preah Norodom Blvd', 'Phnom Penh', 'Cambodia',
         ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326), 'BAKONG_KHQR', 'USD', 4100.00,
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c301', NOW() - INTERVAL '23 hours', 'BK-DEV-TX-0001',
         'Sample paid order ready for review or refund request testing.',
         NOW() - INTERVAL '1 day', NOW() - INTERVAL '1 day'),

        -- Order 2: PAID with VIP10 promo and REQUESTED refund
        (v_ord_paid2_id, 'MA-DEV-PAID-002', 'seed-order-paid-002', v_customer_id, v_promo_vip10_id, v_warehouse_id,
         'PAID'::order_status_enum, 180.00, 0.00, 10.00, 170.00,
         v_order_addr_id, 'Sok Dara', '+85512345678', 'Building 42, Preah Norodom Blvd', 'Phnom Penh', 'Cambodia',
         ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326), 'BAKONG_KHQR', 'USD', 4100.00,
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c302', NOW() - INTERVAL '47 hours', 'BK-DEV-TX-0002',
         'Sample paid order with VIP10 discount and active refund request.',
         NOW() - INTERVAL '2 days', NOW() - INTERVAL '2 days'),

        -- Order 3: REFUNDED with COMPLETED refund & payout reference
        (v_ord_refund3_id, 'MA-DEV-REFUND-003', 'seed-order-refund-003', v_customer_id, NULL, v_warehouse_id,
         'REFUNDED'::order_status_enum, 165.00, 0.00, 0.00, 165.00,
         v_order_addr_id, 'Sok Dara', '+85512345678', 'Building 42, Preah Norodom Blvd', 'Phnom Penh', 'Cambodia',
         ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326), 'BAKONG_KHQR', 'USD', 4100.00,
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c303', NOW() - INTERVAL '95 hours', 'BK-DEV-TX-0003',
         'Sample refunded order with completed payout.',
         NOW() - INTERVAL '4 days', NOW() - INTERVAL '3 days'),

        -- Order 4: CANCELLED unpaid order (< $100 subtotal with $2.50 shipping)
        (v_ord_cancel4_id, 'MA-DEV-CANCEL-004', 'seed-order-cancel-004', v_customer_id, NULL, v_warehouse_id,
         'CANCELLED'::order_status_enum, 85.00, 2.50, 0.00, 87.50,
         v_order_addr_id, 'Sok Dara', '+85512345678', 'Building 42, Preah Norodom Blvd', 'Phnom Penh', 'Cambodia',
         ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326), 'BAKONG_KHQR', 'USD', 4100.00,
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c304', NOW() - INTERVAL '71 hours', NULL,
         'Sample cancelled order before payment.',
         NOW() - INTERVAL '3 days', NOW() - INTERVAL '3 days')
    ON CONFLICT (id) DO NOTHING;

    -- 11e. Order Items (4 rows)
    INSERT INTO order_items (
        id, order_id, product_id, variant_id,
        snapshot_title, snapshot_brand, snapshot_color, snapshot_size,
        snapshot_unit_price, quantity, snapshot_image_url
    ) VALUES
        ('34444444-4444-4000-8000-000000000001', v_ord_paid1_id, v_prod_coat_id, v_var_coat_m_id,
         'Atelier Cashmere Overcoat', 'MA Atelier', 'Noir', 'M', 296.00, 1,
         'https://images.unsplash.com/photo-1539533018447-63fcce2678e3?auto=format&fit=crop&w=900&q=80'),
        ('34444444-4444-4000-8000-000000000002', v_ord_paid2_id, v_prod_slip_id, v_var_slip_s_id,
         'Silk Bias Slip Dress', 'MA Atelier', 'Ivory', 'S', 180.00, 1,
         'https://images.unsplash.com/photo-1595777457583-95e059d581b8?auto=format&fit=crop&w=900&q=80'),
        ('34444444-4444-4000-8000-000000000003', v_ord_refund3_id, v_prod_snkr_id, v_var_snkr_m_id,
         'Minimalist Calfskin Trainer', 'MA Atelier', 'Bone', 'M', 165.00, 1,
         'https://images.unsplash.com/photo-1549298916-b41d501d3772?auto=format&fit=crop&w=900&q=80'),
        ('34444444-4444-4000-8000-000000000004', v_ord_cancel4_id, v_prod_knit_id, v_var_knit_m_id,
         'Ribbed Merino Crewneck', 'MA Studio', 'Heather', 'M', 85.00, 1,
         'https://images.unsplash.com/photo-1576566588028-4147f3842f27?auto=format&fit=crop&w=900&q=80')
    ON CONFLICT (id) DO NOTHING;

    -- 11f. Order Status History (9 rows)
    INSERT INTO order_status_history (id, order_id, from_status, to_status, changed_by, note, changed_at) VALUES
        ('35555555-5555-4000-8000-000000000001', v_ord_paid1_id, NULL, 'PAYMENT_PENDING', v_customer_id, 'Order placed; awaiting payment', NOW() - INTERVAL '24 hours' - INTERVAL '5 minutes'),
        ('35555555-5555-4000-8000-000000000002', v_ord_paid1_id, 'PAYMENT_PENDING', 'PAID', NULL, 'Payment confirmed via Bakong KHQR', NOW() - INTERVAL '24 hours'),

        ('35555555-5555-4000-8000-000000000003', v_ord_paid2_id, NULL, 'PAYMENT_PENDING', v_customer_id, 'Order placed with promo VIP10', NOW() - INTERVAL '48 hours' - INTERVAL '5 minutes'),
        ('35555555-5555-4000-8000-000000000004', v_ord_paid2_id, 'PAYMENT_PENDING', 'PAID', NULL, 'Payment confirmed via Bakong KHQR', NOW() - INTERVAL '48 hours'),

        ('35555555-5555-4000-8000-000000000005', v_ord_refund3_id, NULL, 'PAYMENT_PENDING', v_customer_id, 'Order placed; awaiting payment', NOW() - INTERVAL '96 hours' - INTERVAL '5 minutes'),
        ('35555555-5555-4000-8000-000000000006', v_ord_refund3_id, 'PAYMENT_PENDING', 'PAID', NULL, 'Payment confirmed via Bakong KHQR', NOW() - INTERVAL '96 hours'),
        ('35555555-5555-4000-8000-000000000007', v_ord_refund3_id, 'PAID', 'REFUNDED', v_admin_id, 'Refund completed and inventory restocked', NOW() - INTERVAL '72 hours'),

        ('35555555-5555-4000-8000-000000000008', v_ord_cancel4_id, NULL, 'PAYMENT_PENDING', v_customer_id, 'Order placed; awaiting payment', NOW() - INTERVAL '72 hours' - INTERVAL '10 minutes'),
        ('35555555-5555-4000-8000-000000000009', v_ord_cancel4_id, 'PAYMENT_PENDING', 'CANCELLED', v_customer_id, 'Cancelled by customer', NOW() - INTERVAL '72 hours')
    ON CONFLICT (id) DO NOTHING;

    -- 11g. Inventory Reservations (4 rows matching order outcomes)
    INSERT INTO inventory_reservations (
        id, reservation_key, order_id, user_id, variant_id, quantity, status,
        expires_at, consumed_at, released_at, release_reason, created_at, updated_at
    ) VALUES
        ('36666666-6666-4000-8000-000000000001', 'seed:order:MA-DEV-PAID-001', v_ord_paid1_id, v_customer_id, v_var_coat_m_id, 1, 'CONSUMED',
         NOW() - INTERVAL '23 hours', NOW() - INTERVAL '24 hours', NULL, NULL, NOW() - INTERVAL '24 hours' - INTERVAL '5 minutes', NOW() - INTERVAL '24 hours'),
        ('36666666-6666-4000-8000-000000000002', 'seed:order:MA-DEV-PAID-002', v_ord_paid2_id, v_customer_id, v_var_slip_s_id, 1, 'CONSUMED',
         NOW() - INTERVAL '47 hours', NOW() - INTERVAL '48 hours', NULL, NULL, NOW() - INTERVAL '48 hours' - INTERVAL '5 minutes', NOW() - INTERVAL '48 hours'),
        ('36666666-6666-4000-8000-000000000003', 'seed:order:MA-DEV-REFUND-003', v_ord_refund3_id, v_customer_id, v_var_snkr_m_id, 1, 'CONSUMED',
         NOW() - INTERVAL '95 hours', NOW() - INTERVAL '96 hours', NULL, NULL, NOW() - INTERVAL '96 hours' - INTERVAL '5 minutes', NOW() - INTERVAL '96 hours'),
        ('36666666-6666-4000-8000-000000000004', 'seed:order:MA-DEV-CANCEL-004', v_ord_cancel4_id, v_customer_id, v_var_knit_m_id, 1, 'RELEASED',
         NOW() - INTERVAL '71 hours', NULL, NOW() - INTERVAL '72 hours', 'Cancelled by customer', NOW() - INTERVAL '72 hours' - INTERVAL '10 minutes', NOW() - INTERVAL '72 hours')
    ON CONFLICT (id) DO NOTHING;

    -- 11h. Payment Transactions (4 rows)
    INSERT INTO payment_transactions (
        id, order_id, provider, status, amount, currency, exchange_rate,
        merchant_account_id, bill_number, khqr_payload, khqr_md5, provider_transaction_id,
        expires_at, verified_at, failed_at, failure_reason, redacted_provider_metadata,
        created_at, updated_at
    ) VALUES
        (v_pay_1_id, v_ord_paid1_id, 'BAKONG_KHQR', 'PAID', 296.00, 'USD', 4100.00,
         'ma_atelier@bkrt', 'MA-DEV-PAID-001', '00020101021229300015ma_atelier@bkrt5204599953038405406296.005802KH6304SEED',
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c301', 'BK-DEV-TX-0001',
         NOW() - INTERVAL '23 hours', NOW() - INTERVAL '24 hours', NULL, NULL, '{"source":"seed","verified":true}',
         NOW() - INTERVAL '24 hours' - INTERVAL '4 minutes', NOW() - INTERVAL '24 hours'),

        (v_pay_2_id, v_ord_paid2_id, 'BAKONG_KHQR', 'PAID', 170.00, 'USD', 4100.00,
         'ma_atelier@bkrt', 'MA-DEV-PAID-002', '00020101021229300015ma_atelier@bkrt5204599953038405406170.005802KH6304SEED',
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c302', 'BK-DEV-TX-0002',
         NOW() - INTERVAL '47 hours', NOW() - INTERVAL '48 hours', NULL, NULL, '{"source":"seed","verified":true}',
         NOW() - INTERVAL '48 hours' - INTERVAL '4 minutes', NOW() - INTERVAL '48 hours'),

        (v_pay_3_id, v_ord_refund3_id, 'BAKONG_KHQR', 'REFUNDED', 165.00, 'USD', 4100.00,
         'ma_atelier@bkrt', 'MA-DEV-REFUND-003', '00020101021229300015ma_atelier@bkrt5204599953038405406165.005802KH6304SEED',
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c303', 'BK-DEV-TX-0003',
         NOW() - INTERVAL '95 hours', NOW() - INTERVAL '96 hours', NULL, NULL, '{"source":"seed","refunded":true}',
         NOW() - INTERVAL '96 hours' - INTERVAL '4 minutes', NOW() - INTERVAL '72 hours'),

        (v_pay_4_id, v_ord_cancel4_id, 'BAKONG_KHQR', 'FAILED', 87.50, 'USD', 4100.00,
         'ma_atelier@bkrt', 'MA-DEV-CANCEL-004', '00020101021229300015ma_atelier@bkrt520459995303840540587.505802KH6304SEED',
         'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c304', NULL,
         NOW() - INTERVAL '71 hours', NULL, NOW() - INTERVAL '72 hours', 'Cancelled by customer', '{"source":"seed","cancelled":true}',
         NOW() - INTERVAL '72 hours' - INTERVAL '9 minutes', NOW() - INTERVAL '72 hours')
    ON CONFLICT (id) DO NOTHING;

    -- 11i. Payment Status History (9 rows)
    INSERT INTO payment_status_history (id, payment_id, from_status, to_status, source, note, changed_at) VALUES
        ('38888888-8888-4000-8000-000000000001', v_pay_1_id, NULL, 'PENDING', 'INITIATE', 'KHQR generated', NOW() - INTERVAL '24 hours' - INTERVAL '4 minutes'),
        ('38888888-8888-4000-8000-000000000002', v_pay_1_id, 'PENDING', 'PAID', 'BAKONG_VERIFY', 'Bakong payment verified', NOW() - INTERVAL '24 hours'),

        ('38888888-8888-4000-8000-000000000003', v_pay_2_id, NULL, 'PENDING', 'INITIATE', 'KHQR generated', NOW() - INTERVAL '48 hours' - INTERVAL '4 minutes'),
        ('38888888-8888-4000-8000-000000000004', v_pay_2_id, 'PENDING', 'PAID', 'BAKONG_VERIFY', 'Bakong payment verified', NOW() - INTERVAL '48 hours'),

        ('38888888-8888-4000-8000-000000000005', v_pay_3_id, NULL, 'PENDING', 'INITIATE', 'KHQR generated', NOW() - INTERVAL '96 hours' - INTERVAL '4 minutes'),
        ('38888888-8888-4000-8000-000000000006', v_pay_3_id, 'PENDING', 'PAID', 'BAKONG_VERIFY', 'Bakong payment verified', NOW() - INTERVAL '96 hours'),
        ('38888888-8888-4000-8000-000000000007', v_pay_3_id, 'PAID', 'REFUNDED', 'ADMIN_REFUND', 'Refund payout BK-DEV-PAYOUT-0003 completed', NOW() - INTERVAL '72 hours'),

        ('38888888-8888-4000-8000-000000000008', v_pay_4_id, NULL, 'PENDING', 'INITIATE', 'KHQR generated', NOW() - INTERVAL '72 hours' - INTERVAL '9 minutes'),
        ('38888888-8888-4000-8000-000000000009', v_pay_4_id, 'PENDING', 'FAILED', 'CUSTOMER_CANCEL', 'Cancelled by customer', NOW() - INTERVAL '72 hours')
    ON CONFLICT (id) DO NOTHING;

    -- 11j. Promotion Usage (VIP10 on Order 2; keeps FIRST20 and ATELIER15 completely unused)
    IF v_promo_vip10_id IS NOT NULL THEN
        INSERT INTO promotion_usages (promotion_id, user_id, order_id, used_at)
        VALUES (v_promo_vip10_id, v_customer_id, v_ord_paid2_id, NOW() - INTERVAL '48 hours')
        ON CONFLICT (promotion_id, user_id, order_id) DO NOTHING;

        UPDATE promotions p
        SET times_used = sub.cnt
        FROM (
            SELECT promotion_id, COUNT(*)::int AS cnt
            FROM promotion_usages
            WHERE promotion_id = v_promo_vip10_id
            GROUP BY promotion_id
        ) sub
        WHERE p.id = sub.promotion_id AND p.times_used <> sub.cnt;
    END IF;

    -- 11k. Refund Requests (1 REQUESTED on Order 2, 1 COMPLETED on Order 3)
    INSERT INTO refund_requests (
        id, order_id, payment_transaction_id, customer_id, status, amount, currency,
        reason, customer_refund_account, idempotency_key,
        reviewed_by, reviewed_at, review_note, payout_reference,
        restock_inventory, restocked_at, completed_at, created_at, updated_at
    ) VALUES
        ('39999999-9999-4000-8000-000000000002', v_ord_paid2_id, v_pay_2_id, v_customer_id,
         'REQUESTED', 170.00, 'USD',
         'Sizing runs slightly loose; requesting refund.', 'dara.sok@aclb', 'seed-refund-req-002',
         NULL, NULL, NULL, NULL,
         FALSE, NULL, NULL, NOW() - INTERVAL '18 hours', NOW() - INTERVAL '18 hours'),

        ('39999999-9999-4000-8000-000000000003', v_ord_refund3_id, v_pay_3_id, v_customer_id,
         'COMPLETED', 165.00, 'USD',
         'Changed color preference after purchase.', 'dara.sok@aclb', 'seed-refund-req-003',
         v_admin_id, NOW() - INTERVAL '76 hours', 'Approved and refunded via Bakong.', 'BK-DEV-PAYOUT-0003',
         TRUE, NOW() - INTERVAL '72 hours', NOW() - INTERVAL '72 hours', NOW() - INTERVAL '80 hours', NOW() - INTERVAL '72 hours')
    ON CONFLICT (id) DO NOTHING;

    -- 11l. Product Reviews (8 rows; trg_sync_product_rating syncs products.rating & review_count)
    INSERT INTO product_reviews (id, product_id, user_id, rating, title, comment, created_at, updated_at) VALUES
        -- Current customer's own review on Silk Bias Slip Dress (tests GET /reviews/me hasReviewed=true)
        ('44444444-4444-4000-8000-000000000001', v_prod_slip_id, v_customer_id, 5.0,
         'Effortless drape', 'The mulberry silk drapes beautifully and feels luxurious in Phnom Penh weather.', NOW() - INTERVAL '36 hours', NOW() - INTERVAL '36 hours'),

        -- Community reviews on other products (Coat left unreviewed by v_customer_id for live review testing)
        ('44444444-4444-4000-8000-000000000002', v_prod_coat_id, v_reviewer_a_id, 5.0,
         'Impeccable tailoring', 'Structured shoulders, soft wool-cashmere handfeel, and true-to-size fit.', NOW() - INTERVAL '5 days', NOW() - INTERVAL '5 days'),
        ('44444444-4444-4000-8000-000000000003', v_prod_coat_id, v_reviewer_b_id, 4.5,
         'Timeless winter layer', 'Slightly long sleeves for petite frames, otherwise a flawless overcoat.', NOW() - INTERVAL '4 days', NOW() - INTERVAL '4 days'),
        ('44444444-4444-4000-8000-000000000004', v_prod_tote_id, v_reviewer_a_id, 5.0,
         'Fits everything cleanly', 'Holds a 14-inch laptop with structure intact. Suede interior is a lovely touch.', NOW() - INTERVAL '6 days', NOW() - INTERVAL '6 days'),
        ('44444444-4444-4000-8000-000000000005', v_prod_blzr_id, v_reviewer_b_id, 4.5,
         'Sharp silhouette', 'Breathable Super 120s wool that keeps its press all evening.', NOW() - INTERVAL '7 days', NOW() - INTERVAL '7 days'),
        ('44444444-4444-4000-8000-000000000006', v_prod_snkr_id, v_reviewer_a_id, 5.0,
         'Zero break-in time', 'Supple calfskin leather and very comfortable minimal cup sole.', NOW() - INTERVAL '8 days', NOW() - INTERVAL '8 days'),
        ('44444444-4444-4000-8000-000000000007', v_prod_card_id, v_reviewer_b_id, 5.0,
         'Clean slim profile', 'Edge paint is crisp and six cards fit snugly without bulk.', NOW() - INTERVAL '9 days', NOW() - INTERVAL '9 days'),
        ('44444444-4444-4000-8000-000000000008', v_prod_heel_id, v_reviewer_a_id, 4.5,
         'Sleek evening heel', 'Elegant pointed profile; padded footbed helps for longer events.', NOW() - INTERVAL '10 days', NOW() - INTERVAL '10 days')
    ON CONFLICT (product_id, user_id) DO NOTHING;
END $$;

COMMIT;
