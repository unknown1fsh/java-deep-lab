-- Categories are stable reference data. Products are seeded by the Product CRUD Lab reset script
-- (classpath:laboratories/seed/product-crud-lab.sql) so that "reset" and "first start" share one source.
INSERT INTO category (name, slug, created_by, updated_by) VALUES
    ('Books',       'books',       'flyway', 'flyway'),
    ('Hardware',    'hardware',    'flyway', 'flyway'),
    ('Courses',     'courses',     'flyway', 'flyway'),
    ('Merchandise', 'merchandise', 'flyway', 'flyway');
