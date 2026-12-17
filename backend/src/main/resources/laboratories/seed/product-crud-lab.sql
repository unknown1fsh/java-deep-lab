-- Product CRUD Lab seed. Synthetic data only. Executed on first start and on every lab reset.
TRUNCATE TABLE product RESTART IDENTITY;

INSERT INTO product (sku, name, description, price, currency, stock_quantity, status, category_id, created_by, updated_by) VALUES
 ('JDL-BOOK-001', 'Java Concurrency Deep Dive',      'Happens-before, JMM ve lock-free yapılar',          899.90, 'TRY', 25, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'books'),       'seed', 'seed'),
 ('JDL-BOOK-002', 'Transactions in Practice',        'Propagation, isolation ve locking üzerine',          749.50, 'TRY', 12, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'books'),       'seed', 'seed'),
 ('JDL-BOOK-003', 'Hibernate Internals',             'Persistence context, flush ve dirty checking',       820.00, 'TRY',  0, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'books'),       'seed', 'seed'),
 ('JDL-BOOK-004', 'Legacy EJB Handbook',             'Tarihsel referans',                                  150.00, 'TRY',  3, 'DISCONTINUED', (SELECT id FROM category WHERE slug = 'books'),       'seed', 'seed'),
 ('JDL-HW-001',   'Mechanical Keyboard TKL',         'Hot-swap, PBT keycaps',                             2499.00, 'TRY', 40, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'hardware'),    'seed', 'seed'),
 ('JDL-HW-002',   '4K Developer Monitor 27"',        'IPS, USB-C 90W',                                   12999.99, 'TRY',  7, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'hardware'),    'seed', 'seed'),
 ('JDL-HW-003',   'Standing Desk Frame',             'Çift motor',                                        8750.00, 'TRY',  2, 'DRAFT',        (SELECT id FROM category WHERE slug = 'hardware'),    'seed', 'seed'),
 ('JDL-CRS-001',  'Spring Security Masterclass',     'JWT, OAuth2, method security',                      1999.00, 'TRY', 999, 'ACTIVE',      (SELECT id FROM category WHERE slug = 'courses'),     'seed', 'seed'),
 ('JDL-CRS-002',  'Kafka for Java Engineers',        'Partition, consumer group, exactly-once',           2299.00, 'TRY', 999, 'ACTIVE',      (SELECT id FROM category WHERE slug = 'courses'),     'seed', 'seed'),
 ('JDL-CRS-003',  'JVM Performance Tuning',          'GC, JIT, JFR',                                      2499.00, 'TRY', 999, 'DRAFT',       (SELECT id FROM category WHERE slug = 'courses'),     'seed', 'seed'),
 ('JDL-MER-001',  'Duke Mug',                        '350 ml seramik kupa',                                249.90, 'TRY', 150, 'ACTIVE',      (SELECT id FROM category WHERE slug = 'merchandise'), 'seed', 'seed'),
 ('JDL-MER-002',  'NullPointerException T-Shirt',    'Pamuk, unisex',                                      399.00, 'TRY', 60, 'ACTIVE',       (SELECT id FROM category WHERE slug = 'merchandise'), 'seed', 'seed');
