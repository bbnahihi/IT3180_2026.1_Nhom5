# Sơ đồ BlueMoon

[Mở bộ draw.io gồm 22 trang](BlueMoon.drawio) · [Mẫu thiết kế trong mã nguồn](../guides/DESIGN_PATTERNS.md)

Trong diagrams.net, chọn **File → Open from → Device** rồi chọn tệp `.drawio`. Các hình và đường nối đều chỉnh sửa được. Với Mermaid, mở từng tệp `.mmd` trong trình soạn thảo có hỗ trợ Mermaid 11 hoặc xem trực tiếp các mục bên dưới.

| Loại | Nội dung | draw.io | Mermaid |
| --- | --- | --- | --- |
| Use Case | Chức năng theo vai trò | [Mở](use-case/use-case.drawio) | [Mã nguồn](use-case/use-case.mmd) |
| Activity | Đăng nhập và mở phiên | [Mở](activity/login.drawio) | [Mã nguồn](activity/login.mmd) |
| Activity | Phát hành kỳ thu tháng | [Mở](activity/issue-billing.drawio) | [Mã nguồn](activity/issue-billing.mmd) |
| Activity | Ghi nhận thanh toán | [Mở](activity/record-payment.drawio) | [Mã nguồn](activity/record-payment.mmd) |
| Class | Căn hộ, phương tiện và khoản phải thu | [Mở](class/domain.drawio) | [Mã nguồn](class/domain.mmd) |
| Class | Dịch vụ và lớp truy cập dữ liệu | [Mở](class/services.drawio) | [Mã nguồn](class/services.mmd) |
| Sequence | Xác thực người dùng | [Mở](sequence/login.drawio) | [Mã nguồn](sequence/login.mmd) |
| Sequence | Xem trước và phát hành kỳ thu | [Mở](sequence/issue-billing.drawio) | [Mã nguồn](sequence/issue-billing.mmd) |
| Sequence | Ghi phiếu thu và báo cho cư dân | [Mở](sequence/record-payment.drawio) | [Mã nguồn](sequence/record-payment.mmd) |
| Component | Thành phần phần mềm | [Mở](component/component.drawio) | [Mã nguồn](component/component.mmd) |
| Deployment | Máy trạm và dịch vụ Docker | [Mở](deployment/deployment.drawio) | [Mã nguồn](deployment/deployment.mmd) |
| Database ERD | Toàn bộ cơ sở dữ liệu | [Mở](erd/overview.drawio) | [Mã nguồn](erd/overview.mmd) |
| Database ERD | Tài khoản và khôi phục truy cập | [Mở](erd/identity.drawio) | [Mã nguồn](erd/identity.mmd) |
| Database ERD | Căn hộ, cư trú và bàn giao chủ hộ | [Mở](erd/household.drawio) | [Mã nguồn](erd/household.mmd) |
| Database ERD | Phương tiện, khách và thẻ ra vào | [Mở](erd/vehicles.drawio) | [Mã nguồn](erd/vehicles.mmd) |
| Database ERD | Phản ánh, đánh giá và biểu quyết | [Mở](erd/community.drawio) | [Mã nguồn](erd/community.mmd) |
| Database ERD | Đơn giá, hóa đơn và đóng góp | [Mở](erd/rates.drawio) | [Mã nguồn](erd/rates.mmd) |
| Database ERD | Kỳ thu, bảng kê và lãi chậm nộp | [Mở](erd/billing.drawio) | [Mã nguồn](erd/billing.mmd) |
| Database ERD | Thanh toán, điều chỉnh và tiền dư | [Mở](erd/payments.drawio) | [Mã nguồn](erd/payments.mmd) |
| Database ERD | Báo chuyển khoản và đối soát ngân hàng | [Mở](erd/bank.drawio) | [Mã nguồn](erd/bank.mmd) |
| Database ERD | Thông báo thu phí và cảnh báo | [Mở](erd/notices.drawio) | [Mã nguồn](erd/notices.mmd) |
| Database ERD | Chi phí và nhà thầu | [Mở](erd/expenses.drawio) | [Mã nguồn](erd/expenses.mmd) |

## Phạm vi và ký hiệu

- **Use Case** mô tả các chức năng tiêu biểu. Mermaid dùng hình bo tròn cho ca sử dụng và nhãn «actor» cho tác nhân. Các đường nối thể hiện vai trò tham gia.
- **Activity và Sequence** có ba cặp tương ứng. Giao diện là ứng dụng JavaFX hoặc các trang web. Luồng thanh toán mô tả kế toán ghi phiếu trực tiếp.
- **Class** tách các bản ghi dữ liệu khỏi lớp dịch vụ. Sơ đồ giữ các thuộc tính và phương thức chính.
- **Component và Deployment** mô tả thành phần phần mềm và nơi chạy. Cấu hình Tunnel là tùy chọn. Desktop và web dùng hai vùng lưu trữ độc lập theo cấu hình mặc định.
- **ERD** gồm 44 bảng, 343 cột và 85 khóa ngoại. Bản tổng thể tập trung vào khóa. Mỗi trang chi tiết trình bày đủ cột của nhóm chính, kèm các bảng tham chiếu rút gọn. PK là khóa chính, FK là khóa ngoại, UK là khóa duy nhất một cột. Dấu ? cho phép NULL. Khóa chính ghép được đánh dấu trên từng cột thành phần.
- Trong ERD, đường liền biểu diễn quan hệ định danh, đường đứt là quan hệ còn lại. Vòng tròn chỉ mức tối thiểu bằng 0, gạch đứng chỉ 1, chân quạ chỉ nhiều. Nhãn là cột tham chiếu ở bảng con. Các dòng quan hệ dùng tên thật của bảng MySQL.

Đối chiếu với [mã Java](../../src/main/java/com/bluemoon), [năm tệp SQL](../../src/main/resources/db), [cấu hình desktop](../../compose.yaml), [web](../../compose.web.yaml) và [Tunnel](../../compose.tunnel.yaml).

## Use Case

<details>
<summary>Chức năng theo vai trò</summary>

```mermaid
---
title: "Chức năng theo vai trò"
---
flowchart LR
    subgraph G0["BlueMoon · Ban quản trị"]
        direction LR
        ADMIN["«actor» Ban quản trị"]
            uc00(["Quản lý tài khoản và phân quyền"])
            uc01(["Quản lý căn hộ và nhân khẩu"])
            uc02(["Đăng ký và ngừng gửi xe"])
            uc03(["Quản lý thẻ ra vào"])
            uc04(["Xử lý phản ánh và duyệt khách"])
            uc05(["Mở lại kỳ thu đã chốt"])
    ADMIN --- uc00
    ADMIN --- uc01
    ADMIN --- uc02
    ADMIN --- uc03
    ADMIN --- uc04
    ADMIN --- uc05
    end
    subgraph G1["BlueMoon · Kế toán"]
        direction LR
        ACCOUNTANT["«actor» Kế toán"]
            uc10(["Lập và phát hành kỳ thu"])
            uc11(["Ghi nhận và điều chỉnh phiếu thu"])
            uc12(["Đối chiếu sao kê ngân hàng"])
            uc13(["Ghi nhận hóa đơn tiện ích"])
            uc14(["Quản lý chi phí và đóng góp"])
            uc15(["Chốt sổ kỳ thu"])
    ACCOUNTANT --- uc10
    ACCOUNTANT --- uc11
    ACCOUNTANT --- uc12
    ACCOUNTANT --- uc13
    ACCOUNTANT --- uc14
    ACCOUNTANT --- uc15
    end
    subgraph G2["BlueMoon · Cư dân"]
        direction LR
        RESIDENT["«actor» Cư dân"]
            uc20(["Xem bảng kê và công nợ của hộ"])
            uc21(["Báo chuyển khoản kèm mã giao dịch"])
            uc22(["Tra cứu biên lai và sao kê năm"])
            uc23(["Đọc thông báo và cảnh báo"])
            uc24(["Gửi phản ánh và đăng ký khách"])
            uc25(["Tham gia biểu quyết"])
    RESIDENT --- uc20
    RESIDENT --- uc21
    RESIDENT --- uc22
    RESIDENT --- uc23
    RESIDENT --- uc24
    RESIDENT --- uc25
    end
    G0 ~~~ G1 ~~~ G2
```

</details>

## Activity

<details>
<summary>Đăng nhập và mở phiên</summary>

```mermaid
---
title: "Đăng nhập và mở phiên"
---
flowchart TD
    start((●))
    start --> s0("Nhập thông tin đăng nhập")
    s0 --> s1("Chuẩn hóa định danh và tìm tài khoản")
    s1 --> s2{"Tài khoản hợp lệ và không bị khóa?"}
    s2 -->|Có| s3{"Mật khẩu đúng?"}
    s3 -->|Có| s4{"Phiên còn hợp lệ?"}
    s4 -->|Có| s5("Đặt lại bộ đếm đăng nhập sai")
    s5 --> s6("Mở màn hình theo vai trò")
    s6 --> finish((◉))
    s2 -->|Không| err2("Từ chối đăng nhập")
    err2 --> stop2((◉))
    s3 -->|Không| err3("Ghi lần sai và kiểm tra ngưỡng khóa")
    err3 --> stop3((◉))
    s4 -->|Không| err4("Từ chối phiên đã hết hiệu lực")
    err4 --> stop4((◉))
```

</details>

<details>
<summary>Phát hành kỳ thu tháng</summary>

```mermaid
---
title: "Phát hành kỳ thu tháng"
---
flowchart TD
    start((●))
    start --> s0("Chọn kỳ thu và yêu cầu xem trước")
    s0 --> s1{"Kỳ và đơn giá hợp lệ?"}
    s1 -->|Có| s2("Tính phí, tiện ích và lãi áp dụng. Hiện bản xem trước")
    s2 --> s3("Kế toán xác nhận phát hành")
    s3 --> s4("Mở giao dịch, lập kỳ và tính lại các khoản thu")
    s4 --> s5{"Khớp với bản xem trước?"}
    s5 -->|Có| s6("Bù trừ tiền dư đủ điều kiện và xác nhận giao dịch")
    s6 --> s7("Mở bảng kê theo từng căn hộ")
    s7 --> finish((◉))
    s1 -->|Không| err1("Báo kỳ hoặc đơn giá không hợp lệ")
    err1 --> s0
    s5 -->|Không| err5("Hoàn tác giao dịch và yêu cầu xem trước lại")
    err5 --> s0
```

</details>

<details>
<summary>Ghi nhận thanh toán</summary>

```mermaid
---
title: "Ghi nhận thanh toán"
---
flowchart TD
    start((●))
    start --> s0("Chọn khoản nợ và nhập thông tin phiếu thu")
    s0 --> s1{"Thu vượt dư nợ?"}
    s1 -->|Không| s2("Kiểm tra người nộp, ngày thu và mã giao dịch")
    s2 --> s3("Khóa mã giao dịch và dòng công nợ")
    s3 --> s4{"Mã mới, kỳ mở và số dư hợp lệ?"}
    s4 -->|Có| s5("Lưu phiếu, gạch nợ và ghi có phần dư nếu có")
    s5 --> s6("Ghi thông báo cho tài khoản cư dân và xác nhận giao dịch")
    s6 --> s7("Trả biên lai và cập nhật công nợ")
    s7 --> finish((◉))
    s1 -->|Có| err1("Yêu cầu xác nhận phần tiền dư")
    err1 -->|Đồng ý| s2
    err1 -->|Sửa số tiền| s0
    s4 -->|Không| err4("Hoàn tác và báo nguyên nhân")
    err4 --> stop4((◉))
```

</details>

## Class

<details>
<summary>Căn hộ, phương tiện và khoản phải thu</summary>

```mermaid
---
title: "Căn hộ, phương tiện và khoản phải thu"
---
classDiagram
    direction TB
    class Apartment {
        <<record>>
        -Long id
        -String code
        -BigDecimal areaM2
        -LocalDate householdMoveInDate
    }
    class Resident {
        <<record>>
        -Long id
        -long apartmentId
        -String fullName
        -LocalDate moveOutDate
    }
    class Vehicle {
        <<record>>
        -long id
        -long apartmentId
        -VehicleType type
        -LocalDate registeredFrom
        -LocalDate stoppedOn
    }
    class BillingPeriod {
        <<record>>
        -long id
        -int year
        -int month
        -LocalDate dueDate
        -boolean closed
    }
    class ChargeSummary {
        <<record>>
        -long periodId
        -long apartmentId
        -CalculationBasis basis
        -BigDecimal amount
        -VehicleDays vehicleDays
    }
    class VehicleDays {
        <<record>>
        -int total
        -int monthDays
        +formula(basis, price) String
    }
    class FeeType {
        <<record>>
        -long id
        -String code
        -CalculationBasis basis
        -BigDecimal unitPrice
    }
    class PaymentRecord {
        <<record>>
        -long id
        -BigDecimal amount
        -BigDecimal appliedAmount
        -PaymentMethod method
    }
    Apartment "1" -- "0..*" Resident : cư trú
    Apartment "1" -- "0..*" Vehicle : đăng ký
    Apartment "1" -- "0..*" ChargeSummary : phải thu
    BillingPeriod "1" -- "0..*" ChargeSummary : phát hành
    ChargeSummary "1" -- "0..1" VehicleDays : ngày gửi
    FeeType "1" -- "0..*" ChargeSummary : đơn giá
    ChargeSummary "1" -- "0..*" PaymentRecord : thu tiền
```

</details>

<details>
<summary>Dịch vụ và lớp truy cập dữ liệu</summary>

```mermaid
---
title: "Dịch vụ và lớp truy cập dữ liệu"
---
classDiagram
    direction TB
    class AuthService {
        <<service>>
        -AppRepository repository
        +login() AppUser
    }
    class VehicleService {
        <<service>>
        -AppRepository repository
        +register() void
        +deactivate() void
    }
    class BillingService {
        <<service>>
        -AppRepository repository
        +preview() BillingPreview
        +issue() BillingPeriod
        +supplement() BillingPreview
    }
    class CollectionService {
        <<service>>
        -AppRepository repository
        +recordPayment() PaymentReceipt
        +correctPayment() PaymentCorrection
    }
    class AppRepository {
        <<repository>>
        -Database database
        +previewPeriod() BillingPreview
        +issuePeriod() BillingPeriod
        +recordPayment() PaymentReceipt
        +registerVehicle() void
    }
    class Database {
        <<JDBC>>
        -String url
        +openConnection() Connection
    }
    class DatabaseProvider {
        <<singleton>>
        +DatabaseProvider INSTANCE
        -Database database
        +getDatabase() Database
    }
    DatabaseProvider --> Database : cấu hình mặc định
    class BillingRules {
        <<utility>>
        +parkingFee() BigDecimal
        +calculate() BigDecimal
        +validatePayment() void
        +status() ChargeStatus
    }
    AuthService --> AppRepository
    VehicleService --> AppRepository
    BillingService --> AppRepository
    CollectionService --> AppRepository
    AppRepository --> Database : kết nối
    AppRepository ..> BillingRules : tính phí
```

</details>

## Sequence

<details>
<summary>Xác thực người dùng</summary>

```mermaid
---
title: "Xác thực người dùng"
---
sequenceDiagram
    autonumber
    actor P0 as Người dùng
    participant P1 as Giao diện
    participant P2 as AuthService
    participant P3 as AppRepository
    participant P4 as BCrypt
    P0->>P1: Gửi thông tin đăng nhập
    P1->>P2: login(identifier, password)
    P2->>P3: findLoginCredential(identifier)
    P3-->>P2: Thông tin tài khoản và khóa
    P2->>P4: checkpw() nếu tài khoản được phép đăng nhập
    P4-->>P2: Kết quả đối chiếu mật khẩu
    alt Mật khẩu đúng và phiên hợp lệ
    P2->>P3: resetLoginFailures()
    P2-->>P1: AppUser
    P1-->>P0: Hiện trang theo vai trò
    else Mật khẩu sai
    P2->>P3: recordLoginFailure()
    P2-->>P1: Từ chối hoặc báo tạm khóa
    P1-->>P0: Hiển thị thông báo
    end
```

</details>

<details>
<summary>Xem trước và phát hành kỳ thu</summary>

```mermaid
---
title: "Xem trước và phát hành kỳ thu"
---
sequenceDiagram
    autonumber
    actor P0 as Kế toán
    participant P1 as Giao diện
    participant P2 as BillingService
    participant P3 as AppRepository
    participant P4 as MySQL
    P0->>P1: Chọn kỳ và hạn nộp
    P1->>P2: preview()
    P2->>P3: previewPeriod()
    P3->>P4: Đọc đơn giá và ngày gửi xe
    P3-->>P2: BillingPreview và mã xác nhận
    P2-->>P1: Hiển thị số khoản và tổng tiền
    P0->>P1: Xác nhận phát hành
    P1->>P2: issue(..., preview)
    P2->>P3: issuePeriod()
    P3->>P4: Lập kỳ, lưu khoản thu và lãi
    alt Dữ liệu khớp bản xem trước
    P3->>P4: Bù trừ số dư và COMMIT
    P3-->>P2: BillingPeriod
    P2-->>P1: Kỳ thu đã phát hành
    P1-->>P0: Mở bảng kê
    else Bản xem trước đã thay đổi
    P3->>P4: ROLLBACK
    P3-->>P2: Báo dữ liệu thay đổi
    P2-->>P1: Yêu cầu xem trước lại
    end
```

</details>

<details>
<summary>Ghi phiếu thu và báo cho cư dân</summary>

```mermaid
---
title: "Ghi phiếu thu và báo cho cư dân"
---
sequenceDiagram
    autonumber
    actor P0 as Kế toán
    participant P1 as Giao diện
    participant P2 as CollectionService
    participant P3 as AppRepository
    participant P4 as MySQL
    P0->>P1: Xác nhận số tiền và mã thu
    P1->>P2: recordPayment()
    P2->>P3: recordPayment() sau kiểm tra
    P3->>P4: Khóa mã và kiểm tra trùng
    P3->>P4: Khóa khoản thu, kiểm tra kỳ
    P4-->>P3: Số dư hiện tại
    alt Khoản thu hợp lệ
    P3->>P4: INSERT payments
    P3->>P4: Lưu tiền dư nếu có
    P3->>P4: Lưu cảnh báo và COMMIT
    P3-->>P2: PaymentReceipt
    P2-->>P1: Tiền nhận, áp dụng và dư
    P1-->>P0: Hiện biên lai
    else Trùng mã, kỳ khóa hoặc số dư thay đổi
    P3->>P4: ROLLBACK
    P3-->>P2: Lỗi ghi sổ
    P2-->>P1: Yêu cầu kiểm tra lại
    end
```

</details>

## Component

<details>
<summary>Thành phần phần mềm</summary>

```mermaid
---
title: "Thành phần phần mềm"
---
flowchart TB
    fx["«component»<br/>JavaFX<br/>BlueMoonApplication · MainShell"]
    web["«component»<br/>Web HTTP<br/>WebApp · các lớp Pages"]
    core["«component»<br/>Dịch vụ nghiệp vụ<br/>Tài khoản, căn hộ, phương tiện, cộng đồng<br/>Kỳ thu, công nợ, thu chi và thông báo"]
    rules["«component»<br/>Quy tắc dùng chung<br/>AccessRules · BillingRules"]
    domain["«component»<br/>Mô hình miền<br/>Domain · ResidentNotice"]
    repo["«component»<br/>Truy cập dữ liệu<br/>AppRepository và các repository chuyên biệt"]
    conn["«component»<br/>Kết nối JDBC<br/>Database · MySQL Connector/J"]
    db(["MySQL 8.4<br/>bluemoon"])
    boot["«component»<br/>Khởi tạo lược đồ<br/>DatabaseBootstrap"]
    fx -.-> core
    web -.-> core
    core -.-> rules
    core -.-> domain
    core -.-> repo
    repo -.-> conn
    repo -.-> rules
    repo -.-> domain
    conn -.-> db
    boot -.-> conn
```

</details>

## Deployment

<details>
<summary>Máy trạm và dịch vụ Docker</summary>

```mermaid
---
title: "Máy trạm và dịch vụ Docker"
---
flowchart TB
    subgraph A["Desktop · compose.yaml"]
        direction LR
        desk["«device»  Máy trạm<br/>Java 25 · JavaFX<br/>BlueMoonApplication"]
        my["«container»  mysql<br/>MySQL 8.4 · 3306"]
        data["«volume»<br/>bluemoon-nhom5-data"]
        desk -->|"JDBC · 127.0.0.1:3307"| my
        my -->|"/var/lib/mysql"| data
    end
    subgraph B["Web · compose.web.yaml"]
        direction LR
        browser["«device»<br/>Trình duyệt"]
        proxy["«container»  proxy<br/>Caddy 2<br/>HTTPS · Basic Auth"]
        app["«container»  app<br/>Java 25 · WebApp<br/>HTTP 8090"]
        db["«container»  db<br/>MySQL 8.4 · 3306<br/>Volume web-data"]
        browser -->|"HTTPS 8443 → 443"| proxy
        proxy -->|"HTTP · 8090"| app
        app -->|"JDBC · 3306"| db
    end
    subgraph C["Tùy chọn · compose.tunnel.yaml"]
        direction LR
        cf["«external»<br/>Cloudflare"]
        agent["«container»<br/>cloudflared"]
        origin["«origin»  proxy<br/>Caddy · HTTP 80<br/>Dùng lại proxy của web"]
        cf -->|"Tunnel"| agent
        agent -->|"HTTP · proxy:80"| origin
    end
    A ~~~ B ~~~ C
```

</details>

## Database ERD

<details>
<summary>Toàn bộ cơ sở dữ liệu</summary>

```mermaid
---
title: "Toàn bộ cơ sở dữ liệu"
---
erDiagram
    direction LR
    apartments {
        BIGINT id PK
        VARCHAR code UK "VARCHAR(20)"
        VARCHAR household_code UK "VARCHAR(20)"
        VARCHAR location "VARCHAR(255) ?"
        DECIMAL area_m2 "DECIMAL(10,2)"
        VARCHAR household_name "VARCHAR(120)"
        VARCHAR contact_phone "VARCHAR(32)"
        DATE move_in_date
        DATE household_move_in_date "?"
        ENUM occupancy_status
        BOOLEAN active
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    app_users {
        BIGINT id PK
        VARCHAR username UK "VARCHAR(64)"
        VARCHAR password_hash "VARCHAR(100)"
        VARCHAR display_name "VARCHAR(120)"
        VARCHAR email UK "VARCHAR(254) ?"
        VARCHAR phone UK "VARCHAR(20) ?"
        ENUM role
        BIGINT apartment_id FK "?"
        BOOLEAN active
        BIGINT session_version
        TIMESTAMP created_at
    }
    account_login_state {
        BIGINT user_id PK, FK
    }
    password_reset_events {
        BIGINT id PK
        BIGINT user_id FK
    }
    residents {
        BIGINT id PK
        BIGINT apartment_id FK
    }
    account_recovery {
        BIGINT user_id PK, FK
        BIGINT resident_id FK, UK
    }
    residence_changes {
        BIGINT id PK
        BIGINT resident_id FK
        BIGINT recorded_by FK
    }
    vehicles {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT registered_by FK
    }
    fee_types {
        BIGINT id PK
    }
    contribution_campaigns {
        BIGINT fee_type_id PK, FK
        BIGINT created_by FK
    }
    fee_rates {
        BIGINT id PK
        BIGINT fee_type_id FK
        BIGINT created_by FK
    }
    utility_bills {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT recorded_by FK
    }
    resident_requests {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT created_by FK
    }
    billing_periods {
        BIGINT id PK
        BIGINT created_by FK
    }
    billing_period_events {
        BIGINT id PK
        BIGINT billing_period_id FK
        BIGINT changed_by FK
    }
    resident_notices {
        BIGINT id PK
        BIGINT billing_period_id FK
        BIGINT apartment_id FK
        BIGINT sent_by FK "?"
    }
    resident_notice_emails {
        BIGINT id PK
        BIGINT notice_id FK
    }
    emergency_notices {
        BIGINT id PK
        BIGINT sent_by FK
    }
    emergency_notice_recipients {
        BIGINT notice_id PK, FK
        BIGINT recipient_id PK, FK
    }
    reminder_schedule {
        TINYINT id PK
    }
    charges {
        BIGINT id PK
        BIGINT billing_period_id FK
        BIGINT apartment_id FK
        BIGINT fee_type_id FK
    }
    payments {
        BIGINT id PK
        BIGINT charge_id FK
        BIGINT recorded_by FK
    }
    pending_payment_alerts {
        BIGINT recipient_id PK, FK
        BIGINT payment_id PK, FK
    }
    payment_corrections {
        BIGINT id PK
        BIGINT payment_id FK
        BIGINT recorded_by FK
    }
    payment_reference_locks {
        VARCHAR reference_key PK "VARCHAR(120)"
    }
    contributions {
        BIGINT id PK
        BIGINT fee_type_id FK
        BIGINT apartment_id FK
        BIGINT recorded_by FK
    }
    bank_transactions {
        BIGINT id PK
        BIGINT imported_by FK
        BIGINT payment_id FK, UK "?"
        BIGINT contribution_id FK, UK "?"
        BIGINT matched_by FK "?"
    }
    expenses {
        BIGINT id PK
        BIGINT recorded_by FK
    }
    expense_history {
        BIGINT id PK
        BIGINT expense_id FK
        BIGINT edited_by FK
    }
    transfer_submissions {
        BIGINT id PK
        BIGINT charge_id FK
        BIGINT submitted_by FK
        BIGINT reviewed_by FK "?"
        BIGINT payment_id FK, UK "?"
    }
    apartment_credits {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT source_payment_id FK, UK
    }
    credit_applications {
        BIGINT id PK
        BIGINT credit_id FK
        BIGINT charge_id FK
    }
    household_accounts {
        BIGINT user_id PK, FK
        BIGINT resident_id FK "?"
        BIGINT created_by FK "?"
    }
    household_handovers {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT previous_head_id FK
        BIGINT new_head_id FK
        BIGINT recipient_id FK
        BIGINT changed_by FK
    }
    maintenance_ratings {
        BIGINT request_id PK, FK
        BIGINT rated_by FK
    }
    overnight_guests {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT registered_by FK
        BIGINT reviewed_by FK "?"
    }
    community_polls {
        BIGINT id PK
        BIGINT created_by FK
        BIGINT closed_by FK "?"
    }
    community_poll_options {
        BIGINT id PK
        BIGINT poll_id FK
    }
    community_votes {
        BIGINT poll_id PK, FK
        BIGINT apartment_id PK, FK
        BIGINT option_id FK
    }
    access_cards {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT changed_by FK
    }
    contractors {
        BIGINT id PK
        BIGINT created_by FK
    }
    contractor_expenses {
        BIGINT expense_id PK, FK
        BIGINT contractor_id FK
        BIGINT linked_by FK
    }
    late_fee_policies {
        BIGINT id PK
        BIGINT fee_type_id FK
        BIGINT changed_by FK
    }
    late_fee_decisions {
        BIGINT source_charge_id PK, FK
        BIGINT policy_id FK
        BIGINT posted_charge_id FK, UK "?"
        BIGINT decided_by FK
    }
    apartments |o..o{ app_users : "apartment_id"
    app_users ||--o| account_login_state : "user_id"
    app_users ||..o{ password_reset_events : "user_id"
    apartments ||..o{ residents : "apartment_id"
    app_users ||--o| account_recovery : "user_id"
    residents ||..o| account_recovery : "resident_id"
    residents ||..o{ residence_changes : "resident_id"
    app_users ||..o{ residence_changes : "recorded_by"
    apartments ||..o{ vehicles : "apartment_id"
    app_users ||..o{ vehicles : "registered_by"
    fee_types ||--o| contribution_campaigns : "fee_type_id"
    app_users ||..o{ contribution_campaigns : "created_by"
    fee_types ||..o{ fee_rates : "fee_type_id"
    app_users ||..o{ fee_rates : "created_by"
    apartments ||..o{ utility_bills : "apartment_id"
    app_users ||..o{ utility_bills : "recorded_by"
    apartments ||..o{ resident_requests : "apartment_id"
    app_users ||..o{ resident_requests : "created_by"
    app_users ||..o{ billing_periods : "created_by"
    billing_periods ||..o{ billing_period_events : "billing_period_id"
    app_users ||..o{ billing_period_events : "changed_by"
    billing_periods ||..o{ resident_notices : "billing_period_id"
    apartments ||..o{ resident_notices : "apartment_id"
    app_users |o..o{ resident_notices : "sent_by"
    resident_notices ||..o{ resident_notice_emails : "notice_id"
    app_users ||..o{ emergency_notices : "sent_by"
    emergency_notices ||--o{ emergency_notice_recipients : "notice_id"
    app_users ||--o{ emergency_notice_recipients : "recipient_id"
    billing_periods ||..o{ charges : "billing_period_id"
    apartments ||..o{ charges : "apartment_id"
    fee_types ||..o{ charges : "fee_type_id"
    charges ||..o{ payments : "charge_id"
    app_users ||..o{ payments : "recorded_by"
    app_users ||--o{ pending_payment_alerts : "recipient_id"
    payments ||--o{ pending_payment_alerts : "payment_id"
    payments ||..o{ payment_corrections : "payment_id"
    app_users ||..o{ payment_corrections : "recorded_by"
    fee_types ||..o{ contributions : "fee_type_id"
    apartments ||..o{ contributions : "apartment_id"
    app_users ||..o{ contributions : "recorded_by"
    contributions |o..o| bank_transactions : "contribution_id"
    app_users ||..o{ bank_transactions : "imported_by"
    app_users |o..o{ bank_transactions : "matched_by"
    payments |o..o| bank_transactions : "payment_id"
    app_users ||..o{ expenses : "recorded_by"
    expenses ||..o{ expense_history : "expense_id"
    app_users ||..o{ expense_history : "edited_by"
    charges ||..o{ transfer_submissions : "charge_id"
    app_users ||..o{ transfer_submissions : "submitted_by"
    app_users |o..o{ transfer_submissions : "reviewed_by"
    payments |o..o| transfer_submissions : "payment_id"
    apartments ||..o{ apartment_credits : "apartment_id"
    payments ||..o| apartment_credits : "source_payment_id"
    apartment_credits ||..o{ credit_applications : "credit_id"
    charges ||..o{ credit_applications : "charge_id"
    app_users ||--o| household_accounts : "user_id"
    residents |o..o{ household_accounts : "resident_id"
    app_users |o..o{ household_accounts : "created_by"
    apartments ||..o{ household_handovers : "apartment_id"
    residents ||..o{ household_handovers : "previous_head_id"
    residents ||..o{ household_handovers : "new_head_id"
    app_users ||..o{ household_handovers : "recipient_id"
    app_users ||..o{ household_handovers : "changed_by"
    resident_requests ||--o| maintenance_ratings : "request_id"
    app_users ||..o{ maintenance_ratings : "rated_by"
    apartments ||..o{ overnight_guests : "apartment_id"
    app_users ||..o{ overnight_guests : "registered_by"
    app_users |o..o{ overnight_guests : "reviewed_by"
    app_users ||..o{ community_polls : "created_by"
    app_users |o..o{ community_polls : "closed_by"
    community_polls ||..o{ community_poll_options : "poll_id"
    community_poll_options ||..o{ community_votes : "poll_id, option_id"
    apartments ||--o{ community_votes : "apartment_id"
    apartments ||..o{ access_cards : "apartment_id"
    app_users ||..o{ access_cards : "changed_by"
    app_users ||..o{ contractors : "created_by"
    expenses ||--o| contractor_expenses : "expense_id"
    contractors ||..o{ contractor_expenses : "contractor_id"
    app_users ||..o{ contractor_expenses : "linked_by"
    fee_types ||..o{ late_fee_policies : "fee_type_id"
    app_users ||..o{ late_fee_policies : "changed_by"
    charges ||--o| late_fee_decisions : "source_charge_id"
    late_fee_policies ||..o{ late_fee_decisions : "policy_id"
    charges |o..o| late_fee_decisions : "posted_charge_id"
    app_users ||..o{ late_fee_decisions : "decided_by"
```

</details>

<details>
<summary>Tài khoản và khôi phục truy cập</summary>

```mermaid
---
title: "Tài khoản và khôi phục truy cập"
---
erDiagram
    direction LR
    app_users {
        BIGINT id PK
        VARCHAR username UK "VARCHAR(64)"
        VARCHAR password_hash "VARCHAR(100)"
        VARCHAR display_name "VARCHAR(120)"
        VARCHAR email UK "VARCHAR(254) ?"
        VARCHAR phone UK "VARCHAR(20) ?"
        ENUM role
        BIGINT apartment_id FK "?"
        BOOLEAN active
        BIGINT session_version
        TIMESTAMP created_at
    }
    account_login_state {
        BIGINT user_id PK, FK
        TINYINT failed_attempts "TINYINT UNSIGNED"
        DATETIME locked_until "?"
    }
    password_reset_events {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR administrator_username "VARCHAR(64) ?"
        TIMESTAMP reset_at
    }
    account_recovery {
        BIGINT user_id PK, FK
        BIGINT resident_id FK, UK
        VARCHAR verified_national_id "VARCHAR(12)"
        VARCHAR verified_phone "VARCHAR(20)"
        CHAR challenge_id UK "CHAR(36) ?"
        BINARY otp_mac "BINARY(32) ?"
        TIMESTAMP requested_at "?"
        TINYINT failed_attempts "TINYINT UNSIGNED"
    }
    apartments {
        BIGINT id PK
    }
    residents {
        BIGINT id PK
    }
    apartments |o..o{ app_users : "apartment_id"
    app_users ||--o| account_login_state : "user_id"
    app_users ||..o{ password_reset_events : "user_id"
    app_users ||--o| account_recovery : "user_id"
    residents ||..o| account_recovery : "resident_id"
```

</details>

<details>
<summary>Căn hộ, cư trú và bàn giao chủ hộ</summary>

```mermaid
---
title: "Căn hộ, cư trú và bàn giao chủ hộ"
---
erDiagram
    direction LR
    apartments {
        BIGINT id PK
        VARCHAR code UK "VARCHAR(20)"
        VARCHAR household_code UK "VARCHAR(20)"
        VARCHAR location "VARCHAR(255) ?"
        DECIMAL area_m2 "DECIMAL(10,2)"
        VARCHAR household_name "VARCHAR(120)"
        VARCHAR contact_phone "VARCHAR(32)"
        DATE move_in_date
        DATE household_move_in_date "?"
        ENUM occupancy_status
        BOOLEAN active
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    residents {
        BIGINT id PK
        BIGINT apartment_id FK
        VARCHAR full_name "VARCHAR(50)"
        DATE date_of_birth
        ENUM gender
        VARCHAR national_id "VARCHAR(12) ?"
        ENUM relationship
        DATE move_in_date
        DATE move_out_date "?"
        BIGINT head_apartment_id UK "?"
        VARCHAR active_national_id UK "VARCHAR(12) ?"
        TIMESTAMP created_at
    }
    residence_changes {
        BIGINT id PK
        BIGINT resident_id FK
        ENUM status
        DATE start_date
        DATE end_date "?"
        VARCHAR reason "VARCHAR(500)"
        BIGINT recorded_by FK
        TIMESTAMP recorded_at
    }
    household_accounts {
        BIGINT user_id PK, FK
        BIGINT resident_id FK "?"
        BIGINT created_by FK "?"
        TIMESTAMP linked_at
        TIMESTAMP revoked_at "?"
        BIGINT current_resident_id UK "?"
    }
    household_handovers {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT previous_head_id FK
        BIGINT new_head_id FK
        BIGINT recipient_id FK
        BIGINT changed_by FK
        TIMESTAMP changed_at
        BIGINT last_payment
        BIGINT last_contribution
        BIGINT last_notice
    }
    app_users {
        BIGINT id PK
    }
    apartments ||..o{ residents : "apartment_id"
    residents ||..o{ residence_changes : "resident_id"
    app_users ||..o{ residence_changes : "recorded_by"
    app_users ||--o| household_accounts : "user_id"
    residents |o..o{ household_accounts : "resident_id"
    app_users |o..o{ household_accounts : "created_by"
    apartments ||..o{ household_handovers : "apartment_id"
    residents ||..o{ household_handovers : "previous_head_id"
    residents ||..o{ household_handovers : "new_head_id"
    app_users ||..o{ household_handovers : "recipient_id"
    app_users ||..o{ household_handovers : "changed_by"
```

</details>

<details>
<summary>Phương tiện, khách và thẻ ra vào</summary>

```mermaid
---
title: "Phương tiện, khách và thẻ ra vào"
---
erDiagram
    direction LR
    vehicles {
        BIGINT id PK
        BIGINT apartment_id FK
        ENUM vehicle_type
        VARCHAR license_plate "VARCHAR(16)"
        BOOLEAN active
        VARCHAR active_license_plate UK "VARCHAR(16) ?"
        BIGINT registered_by FK
        TIMESTAMP registered_at
        DATE registered_from "?"
        DATE stopped_on "?"
    }
    overnight_guests {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT registered_by FK
        VARCHAR guest_name "VARCHAR(120)"
        DATE arrival
        DATE departure
        ENUM status
        TIMESTAMP registered_at
        BIGINT reviewed_by FK "?"
        TIMESTAMP reviewed_at "?"
    }
    access_cards {
        BIGINT id PK
        BIGINT apartment_id FK
        VARCHAR code UK "VARCHAR(40)"
        ENUM status
        BIGINT changed_by FK
        TIMESTAMP updated_at
    }
    apartments {
        BIGINT id PK
    }
    app_users {
        BIGINT id PK
    }
    apartments ||..o{ vehicles : "apartment_id"
    app_users ||..o{ vehicles : "registered_by"
    apartments ||..o{ overnight_guests : "apartment_id"
    app_users ||..o{ overnight_guests : "registered_by"
    app_users |o..o{ overnight_guests : "reviewed_by"
    apartments ||..o{ access_cards : "apartment_id"
    app_users ||..o{ access_cards : "changed_by"
```

</details>

<details>
<summary>Phản ánh, đánh giá và biểu quyết</summary>

```mermaid
---
title: "Phản ánh, đánh giá và biểu quyết"
---
erDiagram
    direction LR
    resident_requests {
        BIGINT id PK
        BIGINT apartment_id FK
        VARCHAR reporter_name "VARCHAR(120)"
        ENUM category
        VARCHAR subject "VARCHAR(120)"
        VARCHAR description "VARCHAR(1500)"
        ENUM status
        VARCHAR handling_note "VARCHAR(1000) ?"
        BIGINT created_by FK
        TIMESTAMP created_at
        TIMESTAMP updated_at
        BIGINT revision
    }
    maintenance_ratings {
        BIGINT request_id PK, FK
        BIGINT rated_by FK
        TINYINT stars
        VARCHAR feedback "VARCHAR(500)"
        TIMESTAMP rated_at
    }
    community_polls {
        BIGINT id PK
        VARCHAR question "VARCHAR(240)"
        BIGINT created_by FK
        TIMESTAMP created_at
        BIGINT closed_by FK "?"
        TIMESTAMP closed_at "?"
    }
    community_poll_options {
        BIGINT id PK
        BIGINT poll_id FK
        VARCHAR label "VARCHAR(120)"
    }
    community_votes {
        BIGINT poll_id PK, FK
        BIGINT apartment_id PK, FK
        BIGINT option_id FK
        TIMESTAMP voted_at
    }
    apartments {
        BIGINT id PK
    }
    app_users {
        BIGINT id PK
    }
    apartments ||..o{ resident_requests : "apartment_id"
    app_users ||..o{ resident_requests : "created_by"
    resident_requests ||--o| maintenance_ratings : "request_id"
    app_users ||..o{ maintenance_ratings : "rated_by"
    app_users ||..o{ community_polls : "created_by"
    app_users |o..o{ community_polls : "closed_by"
    community_polls ||..o{ community_poll_options : "poll_id"
    community_poll_options ||..o{ community_votes : "poll_id, option_id"
    apartments ||--o{ community_votes : "apartment_id"
```

</details>

<details>
<summary>Đơn giá, hóa đơn và đóng góp</summary>

```mermaid
---
title: "Đơn giá, hóa đơn và đóng góp"
---
erDiagram
    direction LR
    fee_types {
        BIGINT id PK
        VARCHAR code UK "VARCHAR(32)"
        VARCHAR name "VARCHAR(120)"
        BOOLEAN required
        ENUM calculation_basis
        BOOLEAN active
        TIMESTAMP created_at
    }
    fee_rates {
        BIGINT id PK
        BIGINT fee_type_id FK
        DECIMAL unit_price "DECIMAL(15,2)"
        DATE effective_from
        BIGINT created_by FK
        TIMESTAMP created_at
    }
    utility_bills {
        BIGINT id PK
        SMALLINT period_year
        TINYINT period_month "TINYINT UNSIGNED"
        BIGINT apartment_id FK
        ENUM utility_type
        DECIMAL amount "DECIMAL(13,0)"
        VARCHAR provider "VARCHAR(100)"
        VARCHAR reference "VARCHAR(120) ?"
        BIGINT recorded_by FK
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    contribution_campaigns {
        BIGINT fee_type_id PK, FK
        DATE start_date
        DATE end_date
        BIGINT created_by FK
        TIMESTAMP created_at
    }
    contributions {
        BIGINT id PK
        BIGINT fee_type_id FK
        BIGINT apartment_id FK
        DATE received_on
        DECIMAL amount "DECIMAL(15,0)"
        ENUM method
        VARCHAR reference "VARCHAR(120) ?"
        VARCHAR reference_key UK "VARCHAR(120) ?"
        VARCHAR note "VARCHAR(500) ?"
        BIGINT recorded_by FK
    }
    app_users {
        BIGINT id PK
    }
    apartments {
        BIGINT id PK
    }
    fee_types ||--o| contribution_campaigns : "fee_type_id"
    app_users ||..o{ contribution_campaigns : "created_by"
    fee_types ||..o{ fee_rates : "fee_type_id"
    app_users ||..o{ fee_rates : "created_by"
    apartments ||..o{ utility_bills : "apartment_id"
    app_users ||..o{ utility_bills : "recorded_by"
    fee_types ||..o{ contributions : "fee_type_id"
    apartments ||..o{ contributions : "apartment_id"
    app_users ||..o{ contributions : "recorded_by"
```

</details>

<details>
<summary>Kỳ thu, bảng kê và lãi chậm nộp</summary>

```mermaid
---
title: "Kỳ thu, bảng kê và lãi chậm nộp"
---
erDiagram
    direction LR
    billing_periods {
        BIGINT id PK
        SMALLINT period_year
        TINYINT period_month
        DATE issue_date
        DATE due_date
        BIGINT created_by FK
        TIMESTAMP created_at
        BOOLEAN closed
    }
    billing_period_events {
        BIGINT id PK
        BIGINT billing_period_id FK
        BOOLEAN closed
        BIGINT changed_by FK
        TIMESTAMP changed_at
        VARCHAR reason "VARCHAR(255)"
    }
    charges {
        BIGINT id PK
        BIGINT billing_period_id FK
        BIGINT apartment_id FK
        BIGINT fee_type_id FK
        VARCHAR apartment_code_snapshot "VARCHAR(20) ?"
        VARCHAR household_name_snapshot "VARCHAR(120) ?"
        ENUM calculation_basis_snapshot
        DECIMAL quantity_snapshot "DECIMAL(10,2)"
        DECIMAL unit_price_snapshot "DECIMAL(15,2)"
        DATE service_move_in_date_snapshot "?"
        INT vehicle_days_snapshot "INT UNSIGNED ?"
        DECIMAL amount "DECIMAL(15,0)"
        TIMESTAMP created_at
    }
    late_fee_policies {
        BIGINT id PK
        BIGINT fee_type_id FK
        BOOLEAN enabled
        BOOLEAN auto_on_issue
        INT grace_days "?"
        DECIMAL annual_percent "DECIMAL(9,6) ?"
        DATE effective_from "?"
        VARCHAR approval_reference "VARCHAR(255) ?"
        BIGINT changed_by FK
        TIMESTAMP changed_at
    }
    late_fee_decisions {
        BIGINT source_charge_id PK, FK
        BIGINT policy_id FK
        DATE due_date
        DATE as_of_date
        DECIMAL principal "DECIMAL(15,0)"
        INT interest_days
        DECIMAL interest_amount "DECIMAL(20,0)"
        BIGINT posted_charge_id FK, UK "?"
        VARCHAR waiver_reason "VARCHAR(255) ?"
        BIGINT decided_by FK
        BOOLEAN automatic
        TIMESTAMP decided_at "TIMESTAMP(6)"
    }
    app_users {
        BIGINT id PK
    }
    apartments {
        BIGINT id PK
    }
    fee_types {
        BIGINT id PK
    }
    app_users ||..o{ billing_periods : "created_by"
    billing_periods ||..o{ billing_period_events : "billing_period_id"
    app_users ||..o{ billing_period_events : "changed_by"
    billing_periods ||..o{ charges : "billing_period_id"
    apartments ||..o{ charges : "apartment_id"
    fee_types ||..o{ charges : "fee_type_id"
    fee_types ||..o{ late_fee_policies : "fee_type_id"
    app_users ||..o{ late_fee_policies : "changed_by"
    charges ||--o| late_fee_decisions : "source_charge_id"
    late_fee_policies ||..o{ late_fee_decisions : "policy_id"
    charges |o..o| late_fee_decisions : "posted_charge_id"
    app_users ||..o{ late_fee_decisions : "decided_by"
```

</details>

<details>
<summary>Thanh toán, điều chỉnh và tiền dư</summary>

```mermaid
---
title: "Thanh toán, điều chỉnh và tiền dư"
---
erDiagram
    direction LR
    payments {
        BIGINT id PK
        BIGINT charge_id FK
        TIMESTAMP paid_at
        TIMESTAMP recorded_at "?"
        VARCHAR payer_name "VARCHAR(50)"
        DECIMAL amount "DECIMAL(15,0)"
        DECIMAL applied_amount "DECIMAL(15,0)"
        ENUM method
        VARCHAR reference "VARCHAR(120) ?"
        VARCHAR reference_key UK "VARCHAR(120) ?"
        VARCHAR note "VARCHAR(500) ?"
        BIGINT recorded_by FK
    }
    payment_corrections {
        BIGINT id PK
        BIGINT payment_id FK
        ENUM kind
        DECIMAL cash_delta "DECIMAL(15,0)"
        DECIMAL allocation_delta "DECIMAL(15,0)"
        DATE effective_date
        VARCHAR reason "VARCHAR(500)"
        BIGINT recorded_by FK
        TIMESTAMP recorded_at
        VARCHAR idempotency_key UK "VARCHAR(120)"
    }
    payment_reference_locks {
        VARCHAR reference_key PK "VARCHAR(120)"
    }
    apartment_credits {
        BIGINT id PK
        BIGINT apartment_id FK
        BIGINT source_payment_id FK, UK
        DECIMAL amount "DECIMAL(15,0)"
        DECIMAL remaining_amount "DECIMAL(15,0)"
        TIMESTAMP created_at
    }
    credit_applications {
        BIGINT id PK
        BIGINT credit_id FK
        BIGINT charge_id FK
        DECIMAL amount "DECIMAL(15,0)"
        TIMESTAMP applied_at
    }
    charges {
        BIGINT id PK
    }
    app_users {
        BIGINT id PK
    }
    apartments {
        BIGINT id PK
    }
    charges ||..o{ payments : "charge_id"
    app_users ||..o{ payments : "recorded_by"
    payments ||..o{ payment_corrections : "payment_id"
    app_users ||..o{ payment_corrections : "recorded_by"
    apartments ||..o{ apartment_credits : "apartment_id"
    payments ||..o| apartment_credits : "source_payment_id"
    apartment_credits ||..o{ credit_applications : "credit_id"
    charges ||..o{ credit_applications : "charge_id"
```

</details>

<details>
<summary>Báo chuyển khoản và đối soát ngân hàng</summary>

```mermaid
---
title: "Báo chuyển khoản và đối soát ngân hàng"
---
erDiagram
    direction LR
    transfer_submissions {
        BIGINT id PK
        BIGINT charge_id FK
        BIGINT submitted_by FK
        VARCHAR payer_name "VARCHAR(50)"
        DATE transferred_on
        DECIMAL amount "DECIMAL(15,0)"
        VARCHAR reference "VARCHAR(120)"
        ENUM status
        VARCHAR active_reference "VARCHAR(120) ?"
        TIMESTAMP submitted_at
        TIMESTAMP reviewed_at "?"
        BIGINT reviewed_by FK "?"
        VARCHAR review_note "VARCHAR(500) ?"
        BIGINT payment_id FK, UK "?"
    }
    bank_transactions {
        BIGINT id PK
        VARCHAR reference "VARCHAR(120)"
        VARCHAR reference_key UK "VARCHAR(120) ?"
        DATE booked_on
        DECIMAL amount "DECIMAL(15,0)"
        VARCHAR payer_name "VARCHAR(50)"
        VARCHAR description "VARCHAR(500)"
        BIGINT imported_by FK
        TIMESTAMP imported_at
        BIGINT payment_id FK, UK "?"
        BIGINT contribution_id FK, UK "?"
        BIGINT matched_by FK "?"
        TIMESTAMP matched_at "?"
    }
    contributions {
        BIGINT id PK
    }
    app_users {
        BIGINT id PK
    }
    payments {
        BIGINT id PK
    }
    charges {
        BIGINT id PK
    }
    contributions |o..o| bank_transactions : "contribution_id"
    app_users ||..o{ bank_transactions : "imported_by"
    app_users |o..o{ bank_transactions : "matched_by"
    payments |o..o| bank_transactions : "payment_id"
    charges ||..o{ transfer_submissions : "charge_id"
    app_users ||..o{ transfer_submissions : "submitted_by"
    app_users |o..o{ transfer_submissions : "reviewed_by"
    payments |o..o| transfer_submissions : "payment_id"
```

</details>

<details>
<summary>Thông báo thu phí và cảnh báo</summary>

```mermaid
---
title: "Thông báo thu phí và cảnh báo"
---
erDiagram
    direction LR
    resident_notices {
        BIGINT id PK
        BIGINT billing_period_id FK
        BIGINT apartment_id FK
        VARCHAR apartment_code "VARCHAR(20)"
        ENUM kind
        VARCHAR delivery_key "VARCHAR(24)"
        VARCHAR period_snapshot "VARCHAR(7) ?"
        DATE due_date_snapshot "?"
        MEDIUMTEXT body_snapshot "?"
        DECIMAL amount "DECIMAL(15,0)"
        BIGINT sent_by FK "?"
        TIMESTAMP sent_at
    }
    resident_notice_emails {
        BIGINT id PK
        BIGINT notice_id FK
        BIGINT recipient_id
        VARCHAR address "VARCHAR(254)"
        BIGINT queued_by
        ENUM status
        TIMESTAMP queued_at
        TIMESTAMP finished_at "?"
    }
    emergency_notices {
        BIGINT id PK
        VARCHAR message "VARCHAR(1000)"
        BIGINT sent_by FK
        VARCHAR sender_name "VARCHAR(120)"
        TIMESTAMP sent_at
    }
    emergency_notice_recipients {
        BIGINT notice_id PK, FK
        BIGINT recipient_id PK, FK
        TIMESTAMP acknowledged_at "?"
    }
    pending_payment_alerts {
        BIGINT recipient_id PK, FK
        BIGINT payment_id PK, FK
    }
    reminder_schedule {
        TINYINT id PK
        BOOLEAN enabled
        TINYINT interval_days "TINYINT UNSIGNED"
        DATE last_run "?"
    }
    billing_periods {
        BIGINT id PK
    }
    apartments {
        BIGINT id PK
    }
    app_users {
        BIGINT id PK
    }
    payments {
        BIGINT id PK
    }
    billing_periods ||..o{ resident_notices : "billing_period_id"
    apartments ||..o{ resident_notices : "apartment_id"
    app_users |o..o{ resident_notices : "sent_by"
    resident_notices ||..o{ resident_notice_emails : "notice_id"
    app_users ||..o{ emergency_notices : "sent_by"
    emergency_notices ||--o{ emergency_notice_recipients : "notice_id"
    app_users ||--o{ emergency_notice_recipients : "recipient_id"
    app_users ||--o{ pending_payment_alerts : "recipient_id"
    payments ||--o{ pending_payment_alerts : "payment_id"
```

</details>

<details>
<summary>Chi phí và nhà thầu</summary>

```mermaid
---
title: "Chi phí và nhà thầu"
---
erDiagram
    direction LR
    expenses {
        BIGINT id PK
        DATE expense_date
        BIGINT revision
        VARCHAR category "VARCHAR(100)"
        VARCHAR description "VARCHAR(500)"
        DECIMAL amount "DECIMAL(15,0)"
        BIGINT recorded_by FK
        TIMESTAMP created_at
    }
    expense_history {
        BIGINT id PK
        BIGINT expense_id FK
        DATE before_date
        VARCHAR before_category "VARCHAR(100)"
        VARCHAR before_description "VARCHAR(500)"
        DECIMAL before_amount "DECIMAL(15,0)"
        DATE after_date
        VARCHAR after_category "VARCHAR(100)"
        VARCHAR after_description "VARCHAR(500)"
        DECIMAL after_amount "DECIMAL(15,0)"
        BIGINT edited_by FK
        TIMESTAMP edited_at
    }
    contractors {
        BIGINT id PK
        VARCHAR name "VARCHAR(120)"
        VARCHAR service "VARCHAR(100)"
        VARCHAR phone "VARCHAR(20) ?"
        BIGINT created_by FK
    }
    contractor_expenses {
        BIGINT expense_id PK, FK
        BIGINT contractor_id FK
        BIGINT linked_by FK
        TIMESTAMP linked_at
    }
    app_users {
        BIGINT id PK
    }
    app_users ||..o{ expenses : "recorded_by"
    expenses ||..o{ expense_history : "expense_id"
    app_users ||..o{ expense_history : "edited_by"
    app_users ||..o{ contractors : "created_by"
    expenses ||--o| contractor_expenses : "expense_id"
    contractors ||..o{ contractor_expenses : "contractor_id"
    app_users ||..o{ contractor_expenses : "linked_by"
```

</details>
