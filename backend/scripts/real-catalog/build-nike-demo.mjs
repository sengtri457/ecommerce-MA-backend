// Rebuilds the four <department>/nike-demo.sql files from nike.com product pages.
// PRIVATE UNIVERSITY DEMO ONLY: names, text, photos and trademarks belong to Nike.
// Run: node build-nike-demo.mjs   (about a minute; writes nothing unless every check passes)
import assert from 'node:assert/strict';
import { mkdirSync, writeFileSync } from 'node:fs';

// [category, type, title, nike.com/t/ path, featured on Home]. The position is the product's ID: only append or swap.
const DEPARTMENTS = {
  women: {
    prefix: 'a3100001',
    types: { sneakers: 'Sneakers', 't-shirts': 'T-Shirts', sweatshirts: 'Sweatshirts', jackets: 'Jackets', pants: 'Pants', 'crossbody-bags': 'Crossbody Bags' },
    products: [
      ['shoes', 'sneakers', 'Nike Air Max 90 Premium', 'air-max-90-premium-womens-shoes-2ZsM2w/JA5947-001', true],
      ['shoes', 'sneakers', 'Nike Air Max 95 Big Bubble', 'air-max-95-big-bubble-womens-shoes-C8qkmu3G/JA6021-001', true],
      ['shoes', 'sneakers', 'Nike Dunk Low Suede', 'dunk-low-suede-womens-shoes-ZmBKraBJ/IO4244-109', false],
      ['shoes', 'sneakers', 'Nike P-6000', 'p-6000-womens-shoes-SGxVgg/IV2501-004', false],
      ['shoes', 'sneakers', 'Nike Zoom Vomero 5', 'zoom-vomero-5-womens-shoes-81TPKW/IR4327-101', false],
      ['clothing', 'sweatshirts', 'Nike Studio Fleece 1/4-Zip Top', 'studio-fleece-medium-weight-womens-1-4-zip-top-ZWvHBgRx/IV4886-274', false],
      ['clothing', 't-shirts', 'Nike Sportswear Striped T-Shirt', 'sportswear-womens-mod-cropped-striped-t-shirt-gxdCt556/IV1459-487', false],
      ['clothing', 'pants', 'Nike Sportswear Utility Cargo Pants', 'sportswear-womens-loose-mid-rise-utility-cargo-pants-98uZx6WK/IO2454-487', false],
      ['clothing', 'jackets', 'Nike Sportswear Oversized Woven Jacket', 'sportswear-womens-oversized-woven-jacket-mxc3wc6f/JA6149-010', false],
      ['bags', 'crossbody-bags', 'Nike Aura Crescent Crossbody Bag', 'aura-crescent-crossbody-bag-11l-dCUH0vV5/IM1644-236', false],
    ],
  },
  men: {
    prefix: 'a3200001',
    types: { sneakers: 'Sneakers', 't-shirts': 'T-Shirts', hoodies: 'Hoodies', jackets: 'Jackets', shorts: 'Shorts' },
    products: [
      ['shoes', 'sneakers', 'Nike P-6000', 'p-6000-mens-shoes-nX3hJMZg/JA7683-100', true],
      ['shoes', 'sneakers', 'Nike Air Liquid Max', 'air-liquid-max-mens-shoes-7jzaqGDl/IQ7634-100', true],
      ['shoes', 'sneakers', 'Nike V5 RNR', 'v5-rnr-mens-shoes-WHxi2GRN/HJ5228-020', false],
      ['clothing', 't-shirts', "Nike Sportswear Men's T-Shirt", 'sportswear-mens-t-shirt-elkcFPY1/JF6187-100', false],
      ['shoes', 'sneakers', 'Nike Air Max 90', 'air-max-90-mens-shoes-bAZ6AeHT/DM0029-029', false],
      ['shoes', 'sneakers', "Nike Air Force 1 '07", 'air-force-1-07-mens-shoes-DZejrQoC/FJ4146-137', false],
      ['clothing', 'hoodies', 'Nike Tech Fleece Windrunner Hoodie', 'tech-mens-fleece-windrunner-full-zip-jacket-VhlPRq/HV0949-238', false],
      ['clothing', 'hoodies', 'Nike Club Pullover Fleece Hoodie', 'club-mens-pullover-fleece-hoodie-00eeWNwD/FN3859-072', false],
      ['clothing', 'jackets', 'Nike Windrunner Lined Jacket', 'windrunner-mens-lined-jacket-Pn9n82sg/HV8369-600', false],
      ['clothing', 'shorts', 'Nike Club Woven Flow Shorts', 'club-mens-woven-flow-shorts-vw2WpQ/FN3307-451', false],
    ],
  },
  kids: {
    prefix: 'a3300001',
    types: { 'kids-sneakers': 'Kids Sneakers', 'kids-hoodies': 'Kids Hoodies', 'kids-pants': 'Kids Pants', 'kids-outerwear': 'Kids Outerwear', 'kids-tops': 'Kids Tops' },
    products: [
      ['shoes', 'kids-sneakers', 'Nike Dunk Low (Little Kids)', 'dunk-low-little-kids-shoes-C6spohtb/JA7313-010', true],
      ['shoes', 'kids-sneakers', 'Nike V5 RNR (Little Kids)', 'v5-rnr-little-kids-shoes-q7J7zaKi/IZ5064-100', false],
      ['shoes', 'kids-sneakers', 'Nike Vomero 5 (Big Kids)', 'vomero-5-big-kids-shoes-SKhO5HIO/IM9467-001', false],
      ['shoes', 'kids-sneakers', 'Nike Air Max 90 (Little Kids)', 'air-max-90-little-kids-shoes-1wzwJM/IR2963-013', false],
      ['shoes', 'kids-sneakers', 'Nike Free Ride (Big Kids)', 'free-ride-big-kids-running-shoes-mNjnRIhi/IO1642-106', false],
      ['clothing', 'kids-hoodies', 'Nike Studio Fleece Girls\' Oversized Hoodie', 'sportswear-studio-fleece-girls-oversized-pullover-hoodie-0ur4TDUY/IM4964-247', true],
      ['clothing', 'kids-pants', 'Nike Club Fleece Joggers (Big Kids)', 'sportswear-club-fleece-big-kids-joggers-T0hdCuPA/FD3008-450', false],
      ['clothing', 'kids-hoodies', 'Nike Club Fleece Hoodie (Big Kids)', 'sportswear-club-fleece-big-kids-pullover-hoodie-cPR5dZJY/FD3000-450', false],
      ['clothing', 'kids-outerwear', "Nike Tech Boys' Woven Jacket", 'sportswear-tech-big-kids-boys-full-zip-woven-jacket-VKdcwTNd/IW0732-010', false],
      ['clothing', 'kids-tops', "Nike Dri-FIT Girls' Long-Sleeve Top", 'sport-essentials-big-kids-girls-dri-fit-long-sleeve-training-top-PnwxcSg5/IR6426-010', false],
    ],
  },
  accessories: {
    prefix: 'a3400001',
    types: { travel: 'Travel', socks: 'Socks', headwear: 'Headwear', backpacks: 'Backpacks', 'duffel-bags': 'Duffel Bags' },
    products: [
      ['essentials', 'travel', 'Nike Medium Checked Luggage', 'medium-checked-luggage-26-hardshell-96l-Vd8iy0LG/IO0771-657', true],
      ['essentials', 'socks', 'Nike Everyday Elevated Ankle Socks (3 Pairs)', 'everyday-elevated-ankle-socks-3-pairs-NUCK6Wva/HQ8030-914', false],
      ['essentials', 'headwear', 'Nike Pro Hyperwarm Hood', 'pro-hyperwarm-hood-YHvsi6cY/NHK63-058', false],
      ['bags-leather', 'backpacks', 'Nike Brasilia Backpack (30L)', 'brasilia-backpack-extra-large-30l-f3HkZIlR/IB4400-657', true],
      ['bags-leather', 'duffel-bags', 'Nike Brasilia Duffel Bag (60L)', 'brasilia-training-duffel-bag-medium-60l-2pYWTjne/IB4392-084', false],
      ['bags-leather', 'backpacks', 'Nike Heritage Backpack (23L)', 'heritage-backpack-2-23l-NiUsnqqw/IB4343-010', false],
      ['bags-leather', 'duffel-bags', 'Nike Utility Power Duffel Bag (51L)', 'utility-power-2-duffel-bag-medium-51l-bJqMgp/FN4208-010', false],
      ['essentials', 'headwear', 'Nike Dri-FIT Club Swoosh Cap', 'dri-fit-club-structured-swoosh-cap-kxvJ3j/FB5625-140', false],
      ['essentials', 'headwear', 'Nike Peak Tall-Cuff Beanie', 'peak-tall-cuff-beanie-with-metal-futura-logo-k8Dt4cSW/IQ1439-303', false],
      ['essentials', 'socks', 'Nike Elite Cushioned Crew Socks', 'elite-2-cushioned-crew-socks-1-pair-qW0BM1/HM0285-100', false],
    ],
  },
};

// US to EU, checked against nike.com/nl on 2026-12-31. Only the common sizes we stock.
const EU_SIZES = {
  men: { 8: '41', 8.5: '42', 9.5: '43', 10: '44', 11: '45', 12: '46' },
  women: { 5.5: '36', 6.5: '37.5', 7: '38', 8: '39', 8.5: '40', 9.5: '41' },
  kids: { '11C': '28', '12C': '29.5', '12.5C': '30', '13C': '31', '1Y': '32', '3Y': '35', '4Y': '36', '5Y': '37.5', '5.5Y': '38', '6Y': '38.5', '6.5Y': '39', '7Y': '40' },
};
const CLOTHING_SIZES = { XS: 'XS', S: 'S', 'S/M': 'S/M', M: 'M', 'M/L': 'M/L', L: 'L', 'L/XL': 'L/XL', XL: 'XL', '2XL': 'XXL', 'ONE SIZE': 'One Size' };

// First match wins, so specific shades come before the plain colour words.
const COLORS = [
  ['multi', 'Multi', '#8A8A8A'],
  ['black|anthracite|off noir', 'Black', '#111111'],
  ['navy|obsidian|midnight', 'Navy', '#1B2A41'],
  ['burgundy|maroon|team red|dark beetroot', 'Burgundy', '#6D1F2F'],
  ['pink|rose|fuchsia|hibiscus', 'Pink', '#F4B6C6'],
  ['purple|violet|lilac|plum|agate', 'Purple', '#7A5C99'],
  ['orange|crimson|mango', 'Orange', '#E8702A'],
  ['red|berry|crush', 'Red', '#C8102E'],
  ['green|olive|fir|jade|mint|cargo|sequoia|abyss|teal', 'Green', '#4B6B4F'],
  ['blue|royal|indigo|aqua|denim|legend|polar', 'Blue', '#2F5DA8'],
  ['yellow|gold|volt|amarillo|citron', 'Yellow', '#E6C229'],
  ['brown|tan|cacao|taupe|mocha|earth|wheat|flax', 'Brown', '#7B5A3E'],
  ['bone|sail|cream|ivory|khaki|sand|oat|coconut|palomino|phantom|birch|muslin|stone|particle|hemp|pearl|linen', 'Cream', '#EDE6D6'],
  ['gr[ea]y|silver|platinum|smoke|pewter|charcoal|dust|fog|iron|heather|gridiron', 'Grey', '#A9A9A9'],
  ['white', 'White', '#FFFFFF'],
];

// Nike's first colour word is not always the colour you see. These were checked against the photos.
const COLOR_FIXES = {
  'JA7683-100': 'Black', 'IQ7634-100': 'Grey', 'DM0029-027': 'Green', 'FN3307-025': 'White',
  'IO4244-109': 'Burgundy', 'HJ5996-101': 'Grey', 'IV2501-102': 'Pink', 'IV4886-274': 'Brown',
  'JA7313-010': 'Brown', 'IR2963-104': 'Black', 'IM4964-247': 'Brown', 'IM4964-051': 'White',
  'IB4392-654': 'Burgundy', 'IB4343-654': 'Burgundy', 'IQ1439-654': 'Burgundy', 'HM0285-613': 'Burgundy', 'FN4208-104': 'Cream',
};

function colorOf(product) {
  const main = COLOR_FIXES[product.styleColor] ?? product.colorDescription.split('/')[0];
  const hit = COLORS.find(([words]) => new RegExp(`\\b(${words})\\b`, 'i').test(main));
  return hit && { name: hit[1], hex: hit[2] };
}

async function fetchProduct(path) {
  const response = await fetch(`https://www.nike.com/t/${path}`);
  assert(response.ok, `${path}: HTTP ${response.status}`);
  const json = (await response.text()).match(/<script id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/)?.[1];
  const page = json && JSON.parse(json).props.pageProps;
  assert(page?.selectedProduct, `${path}: no product data on the page`);
  assert.equal(page.selectedProduct.styleColor, path.split('/')[1], `${path}: Nike served another colour`);
  return page;
}

const photosOf = (product) =>
  product.contentImages
    .filter((c) => c.cardType === 'image' && c.properties.portrait?.url)
    .map((c) => c.properties.portrait.url.replace('/t_default/', '/t_web_pw_592_v2/f_auto/'));

function sizesOf(product, department, category) {
  const table = category === 'shoes' ? EU_SIZES[department] : CLOTHING_SIZES;
  const available = new Set(product.sizes.map((s) => s.label));
  const order = Object.keys(table).sort((a, b) => parseFloat(table[a]) - parseFloat(table[b]) || 0);
  return order.filter((us) => available.has(us)).map((us) => table[us]).slice(0, 6);
}

const clean = (text) => text.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();

function toProduct(page, department, index, [category, type, title, path, featured]) {
  const main = page.selectedProduct;
  const details = main.productInfo.productDetails.flatMap((d) => d.body).map(clean);
  const care = details.filter((d) => /\b(wash|clean|dry)\b/i.test(d) && !/dri-fit/i.test(d));
  const material = details.filter((d) => !care.includes(d) && /\d%|\b(rubber|foam|leather|suede|mesh|polycarbonate|knit)\b/i.test(d));

  // Every colour gets the main price: the app's sale badge only knows the product's discount.
  // So colours that Nike sells at that price go first.
  const siblings = page.productGroups
    .flatMap((g) => Object.values(g.products))
    .filter((p) => p.styleColor !== main.styleColor && p.productInfo.fullTitle === main.productInfo.fullTitle)
    .sort((a, b) => (b.prices.currentPrice === main.prices.currentPrice) - (a.prices.currentPrice === main.prices.currentPrice));

  const colors = [];
  for (const product of [main, ...siblings]) {
    const color = colorOf(product);
    const sizes = sizesOf(product, department, category);
    const photos = photosOf(product);
    // One variant per colour + size, so two shades with the same simple name cannot both be listed.
    if (colors.length === 3 || !color || !sizes.length || !photos.length || colors.some((c) => c.name === color.name)) continue;
    colors.push({ ...color, sizes, photos, sku: `NIKE-${product.styleColor}` });
  }

  const { currentPrice: price, initialPrice: oldPrice } = main.prices;
  const item = {
    id: `${DEPARTMENTS[department].prefix}-0000-4000-8000-${String(index + 1).padStart(12, '0')}`,
    category, type, title, featured, price, oldPrice, colors,
    description: clean(main.productInfo.productDescription),
    material: material.join('. ') || null,
    care: care.join('. ') || null,
    discount: Math.round((1 - price / oldPrice) * 100),
    photos: [...(colors[0]?.photos.slice(0, 6) ?? []), ...colors.slice(1).map((c) => c.photos[0])],
  };

  assert(type in DEPARTMENTS[department].types, `${path}: unknown type ${type}`);
  assert(item.description, `${path}: no description`);
  assert(price > 0 && oldPrice >= price, `${path}: bad price ${price}/${oldPrice}`);
  assert.equal(colors[0]?.sku, `NIKE-${main.styleColor}`, `${path}: main colour "${main.colorDescription}" has no rule in COLORS, no sizes or no photos`);
  assert(Math.min(colors[0].photos.length, 6) >= 4, `${path}: only ${colors[0].photos.length} photos`);
  assert.equal(new Set(item.photos).size, item.photos.length, `${path}: repeated photo`);
  return item;
}

const q = (value) => (value === null ? 'NULL' : typeof value === 'string' ? `'${value.replaceAll("'", "''")}'` : String(value).toUpperCase());
const rows = (list) => list.map((r) => `    (${r.join(', ')})`).join(',\n');

function toSql(department, items) {
  const { prefix, types } = DEPARTMENTS[department];
  const usedTypes = [...new Set(items.map((i) => `${i.category}|${i.type}`))].map((t) => t.split('|'));
  const variants = items.flatMap((item, n) =>
    item.colors.map((c, m) => [
      q(item.id), q(c.sku), q(c.name), q(c.hex), `ARRAY[${c.sizes.map(q).join(',')}]`,
      6 + ((n * 5 + m * 3) % 12), n * 10 + m,
    ]),
  );
  const today = new Date().toISOString().slice(0, 10);

  return `-- Nike demo products: ${department}. PRIVATE UNIVERSITY DEMO ONLY.
-- Names, text, photos and trademarks belong to Nike. Do not publish this file or sell from it.
-- Everything here is from nike.com, ${today}, except stock, which is made up. Shoe sizes are EU.
-- Generated by ../build-nike-demo.mjs: change the list there, not this file.
-- Run: paste into the Supabase SQL Editor. Safe to run again.
-- Remove: UPDATE products SET is_active = FALSE WHERE uuid_id::text LIKE '${prefix}-%';

BEGIN;

-- 1. Types these products need
INSERT INTO subcategories (category_id, slug, name)
SELECT c.id, t.slug, t.name
FROM (VALUES
${rows(usedTypes.map(([category, type]) => [q(category), q(type), q(types[type])]))}
) AS t(category, slug, name)
JOIN departments d ON d.slug = '${department}'
JOIN categories c  ON c.department_id = d.id AND c.slug = t.category
ON CONFLICT (category_id, slug) DO NOTHING;

-- 2. Products: id, category, type, title, description, material, care, price, price before discount, discount %, featured on Home
INSERT INTO products (
    uuid_id, subcategory_id, title, brand, description, material, care,
    base_price, original_price, discount_percent, is_new, is_featured
)
SELECT v.id::uuid,
       (SELECT s.id FROM subcategories s
          JOIN categories c  ON c.id = s.category_id
          JOIN departments d ON d.id = c.department_id
         WHERE d.slug = '${department}' AND c.slug = v.category AND s.slug = v.type),
       v.title, 'Nike', v.description, v.material, v.care, v.price, v.old_price, v.discount, TRUE, v.featured
FROM (VALUES
${rows(items.map((i) => [q(i.id), q(i.category), q(i.type), q(i.title), q(i.description), q(i.material), q(i.care), i.price.toFixed(2), i.oldPrice.toFixed(2), i.discount, q(i.featured)]))}
) AS v(id, category, type, title, description, material, care, price, old_price, discount, featured)
ON CONFLICT (uuid_id) DO UPDATE SET
    subcategory_id = EXCLUDED.subcategory_id, title = EXCLUDED.title, brand = EXCLUDED.brand,
    description = EXCLUDED.description, material = EXCLUDED.material, care = EXCLUDED.care,
    base_price = EXCLUDED.base_price, original_price = EXCLUDED.original_price,
    discount_percent = EXCLUDED.discount_percent,
    is_new = EXCLUDED.is_new, is_featured = EXCLUDED.is_featured, updated_at = NOW();

-- 3. Photos (replaced on every run): main colour first, then one photo of each other colour
DELETE FROM product_images
WHERE product_id IN (SELECT id FROM products WHERE uuid_id::text LIKE '${prefix}-%');

INSERT INTO product_images (product_id, image_url, display_order)
SELECT p.id, v.url, v.pos
FROM (VALUES
${rows(items.flatMap((i) => i.photos.map((url, n) => [q(i.id), q(url), n + 1])))}
) AS v(id, url, pos)
JOIN products p ON p.uuid_id = v.id::uuid;

-- 4. Colours, sizes and stock. Old variants are hidden, not deleted, because orders can point to them.
--    A re-run leaves the stock of existing variants alone.
UPDATE product_variants SET is_active = FALSE
WHERE product_id IN (SELECT id FROM products WHERE uuid_id::text LIKE '${prefix}-%');

INSERT INTO product_variants (product_id, sku, color_name, color_hex, size, stock_quantity)
SELECT p.id, v.sku || '-' || TRANSLATE(UPPER(z.size), ' /', ''), v.color, v.hex, z.size, v.stock
FROM (VALUES
${rows(variants)}
) AS v(id, sku, color, hex, sizes, stock, pos)
CROSS JOIN LATERAL unnest(v.sizes) WITH ORDINALITY AS z(size, n)
JOIN products p ON p.uuid_id = v.id::uuid
ORDER BY v.pos, z.n
ON CONFLICT (product_id, color_name, size) DO UPDATE SET
    color_hex = EXCLUDED.color_hex, is_active = TRUE;

COMMIT;
`;
}

const files = [];
for (const [department, { products }] of Object.entries(DEPARTMENTS)) {
  assert.equal(products.length, 10, `${department} needs 10 products`);
  const items = [];
  for (const [index, entry] of products.entries()) {
    items.push(toProduct(await fetchProduct(entry[3]), department, index, entry));
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  files.push([department, toSql(department, items)]);
  for (const i of items) {
    console.log(`${department.padEnd(11)} ${i.title.padEnd(46)} $${i.price}  ${i.photos.length} photos  ${i.colors.map((c) => `${c.name}[${c.sizes}]`).join(' ')}`);
  }
}

for (const [department, sql] of files) {
  mkdirSync(new URL(`${department}/`, import.meta.url), { recursive: true });
  writeFileSync(new URL(`${department}/nike-demo.sql`, import.meta.url), sql);
}
console.log('Wrote 4 files.');
