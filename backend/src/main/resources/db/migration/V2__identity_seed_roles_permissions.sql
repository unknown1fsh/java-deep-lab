-- Reference data only. No users and no password hashes here (see DemoUserSeeder).
INSERT INTO role (code, description) VALUES
    ('SUPER_ADMIN', 'Tüm yetkiler'),
    ('ADMIN',       'Sistem yöneticisi'),
    ('MANAGER',     'Ürün ve sipariş yöneticisi (silme yetkisi yok)'),
    ('EMPLOYEE',    'Çalışan'),
    ('CUSTOMER',    'Müşteri'),
    ('AUDITOR',     'Denetçi (salt okunur + audit)'),
    ('SUPPORT',     'Destek'),
    ('GUEST',       'Misafir');

INSERT INTO permission (code, description) VALUES
    ('USER_READ',      'Kullanıcıları görüntüle'),
    ('USER_CREATE',    'Kullanıcı oluştur'),
    ('USER_UPDATE',    'Kullanıcı güncelle'),
    ('USER_DELETE',    'Kullanıcı sil'),
    ('PRODUCT_READ',   'Ürünleri görüntüle'),
    ('PRODUCT_CREATE', 'Ürün oluştur'),
    ('PRODUCT_UPDATE', 'Ürün güncelle'),
    ('PRODUCT_DELETE', 'Ürün sil'),
    ('ORDER_READ',     'Siparişleri görüntüle'),
    ('ORDER_APPROVE',  'Sipariş onayla'),
    ('ORDER_CANCEL',   'Sipariş iptal et'),
    ('PAYMENT_REFUND', 'Ödeme iadesi'),
    ('REPORT_VIEW',    'Raporları görüntüle'),
    ('AUDIT_VIEW',     'Audit kayıtlarını görüntüle');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r CROSS JOIN permission p WHERE r.code = 'SUPER_ADMIN';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN (
    'USER_READ','USER_CREATE','USER_UPDATE','USER_DELETE',
    'PRODUCT_READ','PRODUCT_CREATE','PRODUCT_UPDATE','PRODUCT_DELETE',
    'ORDER_READ','ORDER_APPROVE','ORDER_CANCEL','PAYMENT_REFUND','REPORT_VIEW')
WHERE r.code = 'ADMIN';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN (
    'PRODUCT_READ','PRODUCT_CREATE','PRODUCT_UPDATE','ORDER_READ','ORDER_APPROVE','REPORT_VIEW')
WHERE r.code = 'MANAGER';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN ('PRODUCT_READ','ORDER_READ')
WHERE r.code = 'EMPLOYEE';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN ('PRODUCT_READ','ORDER_READ','ORDER_CANCEL')
WHERE r.code = 'CUSTOMER';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN (
    'USER_READ','PRODUCT_READ','ORDER_READ','REPORT_VIEW','AUDIT_VIEW')
WHERE r.code = 'AUDITOR';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code IN ('USER_READ','PRODUCT_READ','ORDER_READ')
WHERE r.code = 'SUPPORT';

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r JOIN permission p ON p.code = 'PRODUCT_READ'
WHERE r.code = 'GUEST';
