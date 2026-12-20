# ERD

## Uygulanmış (Sprint 1)

```mermaid
erDiagram
  APP_USER ||--o{ USER_ROLE : has
  ROLE ||--o{ USER_ROLE : grants
  ROLE ||--o{ ROLE_PERMISSION : includes
  PERMISSION ||--o{ ROLE_PERMISSION : in
  CATEGORY ||--o{ PRODUCT : contains

  APP_USER {
    bigint id PK
    varchar username UK
    varchar email UK
    varchar password_hash
    varchar display_name
    boolean enabled
    boolean locked
    bigint version
    timestamptz created_at
    timestamptz updated_at
  }
  ROLE { bigint id PK
    varchar code UK
    varchar description }
  PERMISSION { bigint id PK
    varchar code UK
    varchar description }
  USER_ROLE { bigint user_id PK
    bigint role_id PK }
  ROLE_PERMISSION { bigint role_id PK
    bigint permission_id PK }
  CATEGORY {
    bigint id PK
    varchar name UK
    varchar slug UK
    bigint version
  }
  PRODUCT {
    bigint id PK
    varchar sku UK
    varchar name
    text description
    numeric price
    varchar currency
    int stock_quantity
    varchar status
    bigint category_id FK
    bigint version
    timestamptz created_at
    varchar created_by
    timestamptz updated_at
    varchar updated_by
  }
```

## Planlanan domain'ler (özet)

```mermaid
erDiagram
  CUSTOMER ||--o{ CUSTOMER_ORDER : places
  CUSTOMER_ORDER ||--|{ ORDER_ITEM : contains
  PRODUCT ||--o{ ORDER_ITEM : referenced
  PRODUCT ||--|| INVENTORY : stock
  CUSTOMER_ORDER ||--o| PAYMENT : paid_by
  CUSTOMER_ORDER ||--o| SHIPMENT : shipped_by
  BANK_ACCOUNT ||--o{ LEDGER_ENTRY : records
  MONEY_TRANSFER ||--|{ LEDGER_ENTRY : produces
  ORGANIZATION ||--o{ PROJECT : owns
  PROJECT ||--o{ TASK : has
  RESOURCE ||--o{ RESERVATION : booked
  PLAN ||--o{ SUBSCRIPTION : subscribed
  NOTIFICATION ||--o{ DELIVERY_ATTEMPT : tries
```

Her domain ilgili faza girdiğinde ayrıntılı ERD bu dosyaya eklenecek.
