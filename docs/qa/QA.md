# Hướng dẫn kiểm thử

## Tiêu chí đạt

Một case đạt khi kết quả thực tế khớp expected xác định từ yêu cầu, có bằng chứng và môi trường tái hiện được. Không cho đạt chỉ vì màn hình không báo lỗi, code có test hay Maven build xanh.

Mỗi case ghi: commit, môi trường, trạng thái dữ liệu ban đầu, các bước, expected, actual, kết luận, nơi lưu bằng chứng. Kết luận dùng một trong bốn: Đạt, Không đạt, Bị chặn, Chưa chạy. Test bị bỏ qua ghi là Chưa chạy.

## Chuẩn bị môi trường

Cần JDK 25, Docker Desktop chạy Linux containers và phiên Windows có giao diện. Ghi phiên bản từ `.\mvnw.cmd -version`, `docker version` và commit từ `git rev-parse HEAD`. Tại thư mục gốc repo, chạy trong tiến trình riêng:

```powershell
powershell.exe -NoProfile -File .\test-isolated.ps1
```

Script mở MySQL 8.4 tạm trên localhost, nạp `schema.sql` và `database/demo-data.sql` vào bản sao `bluemoon` có quyền tạo bảng tạm cho `MySqlBankVarianceTest`. Các test migration, điều chỉnh, chốt sổ, cảnh báo và nhân khẩu dùng schema riêng (`billing_qa`, `corrections_qa`, `close_qa`, `notices_qa`, `bluemoon_residence_qa`). `MySqlPagingTest` đo p95 cho 20 lượt đọc mỗi danh sách với 12.000 dòng trên `paging_qa`; đây là số đo cục bộ, không phải cam kết thời gian đáp ứng khi nhiều người dùng đồng thời. Không trỏ các test này vào dữ liệu thật. Script dừng container tự xóa khi kết thúc. Không chạy Maven đồng thời trong cùng checkout.

Đọc `target/surefire-reports` và ảnh trong `target/ui-review`. `DesktopAcceptanceTest` kiểm tra đăng nhập, thứ tự Tab trong biểu mẫu đăng nhập, menu theo vai trò, lọc tầng, nút sửa căn hộ và menu chốt sổ. Bài kiểm tra mở từng mục điều hướng ở cả hai giao diện sáng và tối với ba kích thước vùng nội dung. Chỉ số cuối tên ảnh điều hướng bắt đầu từ 0, ứng với thứ tự trong tệp `<vai trò>-navigation.txt`.

Với UI-27, bài kiểm thử xác minh số điện thoại của tài khoản thử trong MySQL tạm rồi thao tác trên JavaFX. Khi nhập sai mã, lỗi phải xuất hiện và con trỏ trở về ô OTP. Khi nhập đúng mã demo và đặt lại mật khẩu, mật khẩu cũ phải bị từ chối và mật khẩu mới phải mở đúng màn hình cư dân. Ảnh `UI-27-recovery.png` chỉ chụp biểu mẫu trống. Cần thử riêng thao tác **Yêu cầu mã mới**, bàn phím trên các màn hình khác, trình đọc màn hình và máy in. Nếu chạy Maven trực tiếp mà không cấu hình môi trường tương ứng, ghi các test bị skip là Chưa chạy.

### Đối chiếu các thay đổi với kiểm thử

| Phần cần xác nhận | Kiểm thử tự động | Phần cần xác nhận thêm |
|---|---|---|
| F-01, F-05. Chốt sổ, phát hành phí tiện ích | `MySqlPeriodCloseTest`, `MySqlSprint2BillingTest` | Thao tác theo UI-29 trên bản sao dữ liệu |
| F-02, F-04, F-14. Căn hộ, tài khoản và phạm vi theo hộ | `MySqlBillingFlowTest`, `MySqlAccountLifecycleTest`, `MySqlHouseholdTest`, `DesktopAcceptanceTest` | Đối chiếu quyền xem phiếu thu chung trong hộ và quy trình bàn giao với ban quản trị |
| F-03. Danh sách nhân khẩu | `ResidentRosterExporterTest`, `ResidentRosterInlineTemplateTest`, `MySqlRecordPagesTest` | Đối chiếu bản xuất với mẫu XLSX được đơn vị tiếp nhận duyệt |
| F-06, F-07. Mã giao dịch và đối soát | `BankStatementTest`, `MySqlTransferSubmissionTest`, `MySqlWebFinanceTest`, `MySqlPaymentCorrectionTest`, `MySqlBankVarianceTest`, `MySqlBillingFlowTest` | [Đối chiếu phiếu và số dư trước và sau khi nhập CSV](#kiểm-tra-đối-soát-ngân-hàng) |
| F-08, F-13. Thông báo, email và cảnh báo khẩn | `MySqlResidentNoticeTest`, `ResidentNoticeServiceTest` | Chỉ dùng email mô phỏng khi demo. Chạy UI-28 bằng dữ liệu thử |
| F-09. Xuất và ký báo cáo | `MonthlyReportExportTest` | Chưa kiểm tra chứng thư được đơn vị phê duyệt |
| F-11. Phân trang và giới hạn xuất | `MySqlPagingTest`, `ResidentDirectoryTest` | Tải đồng thời và độ trễ khi mất kết nối |
| F-12. Cấu hình kết nối | `DatabaseProfileTest`, `WebOriginTest`, `cloudflare/proxy.test.js` | Kiểm tra domain, chứng chỉ và MySQL TLS trên môi trường đích |
| F-10, UX-02, UX-03, UX-04, UX-06. Web | `MySqlWebAppTest`, `MySqlWebFinanceTest`, `MySqlRecordPagesTest`, `test-web.ps1` | Đối chiếu thao tác bàn phím và bản in thực tế |
| SC-01 đến SC-03. Phát hành, thanh toán và cấn dư qua hai tháng | `MySqlWebFinanceTest#octoberAndNovemberAcceptanceScenarios` kiểm tra 16 khoản, tổng 10.161.750 đồng, cấn 75.000 đồng sang tháng sau và đối chiếu nợ trên Excel | Dùng schema `scenario_qa` trống để chạy lại SC-07 |
| SC-04. VietQR, thông báo cả kỳ và biên lai | `MySqlBillingWebTest` giải mã QR, kiểm tra mã BM, nội dung PDF và quyền với từng phiếu. `test-web.ps1` kiểm tra số trang A4 và tải tệp trên Chrome và Edge | Dùng thông tin người nhận giả. Cần kiểm tra máy in thực tế |
| SC-05. Phân quyền hồ sơ và thu phí | `AuthorizationTest`, `DesktopAcceptanceTest`, `MySqlRecordPagesTest`, `MySqlWebFinanceTest`, `MySqlHouseholdTest` | Kiểm tra quyền in cả kỳ, tổng phí theo căn, tài khoản chưa gắn căn, mốc bàn giao, quyền riêng tư của thành viên và 16 lần gửi biểu mẫu trái quyền |
| SC-06. Tiếp nhận P0508 | `MySqlWebFinanceTest#octoberAndNovemberAcceptanceScenarios` và `MySqlRecordPagesTest` | Khi chưa xác nhận thay chủ, giữ đúng hai nhân khẩu và một chủ hộ. Kỳ 01/2027 có hai khoản 802.500 và 561.750 đồng |
| US-025. Lọc theo ngày và lịch sử sửa chi | `MySqlExpenseCorrectionTest`, `MySqlWebFinanceTest`, `MySqlPeriodCloseTest`, `ExpenseHistoryTest`, `ExpenseViewTest` | Khi số tiền đổi từ 350 lên 400 rồi trở về 350, biểu mẫu đầu tiên phải bị từ chối và lịch sử chỉ có hai lần sửa |
| RAW-018. Phát hành đồng thời với thu tiền | `MySqlLateFeeTest` dùng hai kết nối trên `race_qa`. Kiểm tra cả nâng cấp, chính sách duyệt tay và hủy kỳ khi mã khoản lãi bị trùng | Nợ 1.000.000 đồng, thu 250.000 đồng trước khi phát hành. Lãi 3,65% trong 10 ngày là 750 đồng. Chỉ có một quyết định |
| Khách, đánh giá bảo trì, bỏ phiếu, thẻ, nhà thầu và lãi | `MySqlCommunityTest`, `MySqlFacilitiesTest`, `MySqlLateFeeTest`, `MySqlWebFinanceTest` | Chỉ dùng quy định giả lập. Không ghi nhận khoản thật hoặc điều khiển cửa |

### Kiểm tra đối soát ngân hàng

Chạy nhóm kiểm thử trên MySQL tạm từ thư mục gốc dự án.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-isolated.ps1 -Tests 'BankStatementTest,MySqlTransferSubmissionTest,MySqlBankVarianceTest,MySqlWebFinanceTest'
```

Khi kiểm tra thủ công, dùng dữ liệu giả trong môi trường riêng. Chuẩn bị một khoản còn nợ 400.000 đồng và một báo chuyển khoản 125.000 đồng. Dùng [mẫu CSV](../user-guide/USER_GUIDE.md#chuẩn-bị-csv) với mã khoản thu của môi trường thử. Tạo dữ liệu độc lập cho mỗi tình huống.

| Tình huống | Kết quả cần kiểm tra |
|---|---|
| Xác nhận trước, nhập CSV trùng mã, ngày và số tiền, nội dung thiếu `BM` | Dòng sao kê gắn với phiếu cũ. Bỏ lọc giao dịch chờ để kiểm tra mã phiếu. Còn nợ 275.000 đồng. |
| Nhập lại CSV vừa ghép | Vẫn một phiếu, còn nợ 275.000 đồng. |
| Đã xác nhận, mã ngân hàng khác, đúng `BM` và số tiền, lệch một ngày, chỉ khớp một phiếu | Chọn **Ghép với phiếu đã thu**. Kiểm tra mã phiếu cũ và số dư trước, sau thao tác. |
| Báo chuyển khoản đang chờ, nhập sao kê cùng ngày, khớp mã và số tiền | Chưa có phiếu trước khi duyệt. Sau khi xác nhận, cả hai bản ghi trỏ đến một phiếu. |
| Nhiều báo chuyển khoản cùng khớp hoặc mã `BM` mâu thuẫn với phiếu | Không tự ghi thêm tiền. Kiểm tra dòng chờ và các ngoại lệ của tháng. |

### Xác minh trình duyệt và triển khai

Chạy [kiểm tra web trong README](../../README.md#kiểm-thử) trên máy có Chrome, Edge và Docker. Kịch bản khởi động stack QA riêng trên `localhost:18443`, yêu cầu 401 nếu thiếu khóa, sau đó đăng nhập ba vai trò, kiểm tra `Origin`, cookie, logo, phông chữ, nhóm chức năng theo vai trò, giao diện sáng/tối sau khi tải lại, menu ở 390 px, tên bảng, tràn ngang, cảnh báo QR demo và tải PDF/XLSX quản trị. Với tài khoản kế toán, mỗi trình duyệt ghi 350 đồng vào một ngày riêng, lọc đúng ngày đó, kiểm tra số dòng, tổng chi và mở lịch sử sửa. Xem ảnh và cây trợ năng tại `target/web-review`. Chỉ ngoại lệ chứng chỉ localhost trong trình duyệt thử. Không suy diễn kết quả thành nghiệm thu mobile, trình đọc màn hình hay mọi luồng nhập liệu.

Khi phát hành kỳ thu trên Chrome và Edge, `test-web.ps1` thử gửi hai lần liên tiếp và kiểm tra chỉ một lần gửi được chấp nhận. Trên desktop, `DesktopAcceptanceTest` kiểm tra cả thao tác sửa tháng bị trùng và ghi nhận nộp dư. Sau khi lưu, người dùng phải thao tác được ngay trên màn hình chính.

Với [Docker và Named Tunnel](../operations/NAMED_TUNNEL.md), chạy `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1 -TunnelOrigin`. Bài thử kiểm tra cấu hình mạng kín và cổng host, yêu cầu HTTP 401 khi thiếu xác thực, sau đó kiểm tra `/healthz` và `/login` từ mạng Docker. DNS, HTTPS công khai và trạng thái connector cần kiểm tra riêng trên hostname triển khai.

Lệnh `npm.cmd --prefix cloudflare run check` chỉ dựng image và kiểm tra gói Worker, không phát hành. Sau khi triển khai thật cần thử lại `/healthz`, tạo quản trị viên trên database mới, đăng nhập/đăng xuất và kiểm tra dữ liệu sau khi khởi động lại. Không dùng tài khoản demo trên database thật.

### Kiểm tra không cần MySQL

```powershell
.\mvnw.cmd "-Dtest=AuthorizationTest,BillingRulesTest,ResidenceChangeServiceTest,CsvExporterTest,FeeNoticePrinterTest,DemoDataSqlTest" test
```

Lệnh trên chỉ chạy các lớp được chọn. `DemoDataSqlTest` đọc nội dung file SQL, không chạy SQL đó trên MySQL. Số test thực tế xem trong báo cáo Surefire của từng lượt.

## Kiểm tra trên database demo

Khởi động đúng database của project và chạy test hồi quy trên dữ liệu demo:

```powershell
docker compose up -d mysql
$env:BLUEMOON_IT_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon'
$env:BLUEMOON_IT_DB_USER = 'bluemoon_app'
$env:BLUEMOON_IT_DB_PASSWORD = 'bluemoon_dev'
$env:BLUEMOON_IT_EXISTING_DB = 'true'
.\mvnw.cmd '-Dtest=MySqlBillingFlowTest#existingDatabaseRateAndDuplicatePaymentRegression' test
Remove-Item Env:BLUEMOON_IT_EXISTING_DB, Env:BLUEMOON_IT_DB_URL, Env:BLUEMOON_IT_DB_USER, Env:BLUEMOON_IT_DB_PASSWORD
```

Test này tự tạo và dọn bản ghi thử. Không chạy đồng thời với người đang dùng database demo và không dùng `docker compose down -v`, vì lệnh đó xóa volume dữ liệu.

| Bước | Thao tác | Expected và bằng chứng |
|---|---|---|
| Khởi động | `docker compose up -d mysql`, mở app và đăng nhập tài khoản trong `demo-data.sql` | Ứng dụng dùng database `bluemoon`; không tạo database khác. |
| Đăng nhập và quyền | Kiểm tra lần lượt tài khoản quản trị, kế toán và cư dân mẫu | Mỗi role thấy đúng menu và phạm vi dữ liệu; lưu ảnh màn hình. |
| Dữ liệu demo | Tìm các căn A101, A204 và các kỳ đã có trong database | Mã căn, khoản thu, thanh toán và công nợ khớp dữ liệu MySQL; lưu truy vấn hoặc ảnh đối chiếu. |
| Hồi quy thanh toán | Chạy `MySqlBillingFlowTest#existingDatabaseRateAndDuplicatePaymentRegression` | Chỉ một phiếu được ghi khi gửi trùng; đơn giá đầu kỳ được dùng; bản ghi thử được dọn sau test. |
| Hồi quy cấp lại mật khẩu | Mở ứng dụng một lần để cập nhật schema nếu dùng volume cũ. Chạy `MySqlBillingFlowTest#existingDatabaseAdministratorAssistedPasswordReset` với cùng cấu hình MySQL. | Mật khẩu quản trị sai bị từ chối. Lần cấp lại hợp lệ xóa khóa tạm thời, vô hiệu hóa mật khẩu cũ và cho phép đăng nhập bằng mật khẩu mới. Các tài khoản thử được dọn sau test. |
| Đối soát | Mở bảng kê, công nợ, tổng quan và lịch sử thu | Tổng tiền trên UI khớp truy vấn read-only trên database demo. |
| In/CSV | Xem thông báo, in hoặc xuất CSV từ dữ liệu demo | Đúng hộ, khoản, kỳ, tiền và thông tin chuyển khoản; lưu bằng chứng. |
| UI | Tab/Enter, lỗi nhập, bảng rỗng, dữ liệu dài, cửa sổ 1080 × 700 và 1280 × 820 | Nhãn đọc được, focus rõ, menu cuộn tới cuối, không mất nút. |

Case nhận tiền phải đối chiếu số dòng trong `payments`, giá trị `applied_amount`, số dư và các charge liên quan. Ảnh toast thành công không đủ để kết luận số liệu đúng.

Phương tiện, tiện ích, yêu cầu cư dân, đóng góp và cư trú có case riêng trong [test case chức năng](QA_TEST_CASE_FUNCTIONAL.md). Hóa đơn tiện ích bị chặn sửa/xóa sau khi phát hành; đóng góp không tạo công nợ; biển số đang hoạt động không trùng nhau.

## Cách đọc kết quả

[Biên bản kiểm thử](QA_TEST_REPORT.md) ghi các lượt chạy lịch sử. Khi báo cáo kết quả mới, ghi rõ commit, ca chạy thủ công trên database demo hay tự động trong container tạm, nguồn dữ liệu ban đầu và số test bị bỏ qua.

Lượt JDK 21 trước đó dừng ở bước compile nên không có kết quả test. Lượt mở JavaFX với database rỗng chỉ cho biết app khởi động không exception.

## Case chưa được kết luận đạt

| Case | Tình trạng |
|---|---|
| Gửi lại cùng yêu cầu thu một phần, hoặc gửi đồng thời | Dùng cùng mã giao dịch; phải chỉ có một phiếu trong DB. Case MySQL ngày 25/11 đạt. Hai mã khác nhau cho cùng giao dịch thì chưa nhận diện được. |
| Giá tăng giữa tháng, phát hành sau ngày tăng | Theo yêu cầu phải dùng giá ngày đầu kỳ. Case MySQL ngày 25/11 đạt, cần chạy lại khi sửa chức năng tính phí. |
| Đổi mã căn/tên hộ rồi in lại chứng từ cũ | R-04 còn mở; kiểm tra mức thay đổi rồi đối chiếu chính sách giữ lịch sử. |
| Sửa tên liên hệ khác tên chủ hộ | R-05 còn mở; chưa kết luận hai trường cùng ý nghĩa. |
| MySQL chậm, bấm thao tác nhiều lần, in cả kỳ | R-06 chưa đủ kết quả; cần kiểm tra độ phản hồi và dữ liệu ghi lặp. |

Từng case đã có bằng chứng thì QA cho đạt được. Kết luận cho cả bản dựng thì phải đối chiếu yêu cầu và các lỗi chặn còn mở với PM.

Khi bị hỏi vì sao cho đạt một case, trả lời bằng mã case, dữ liệu đầu vào, expected tính độc lập, actual đối chiếu và nơi lưu bằng chứng. Ví dụ: "Căn 48 m² × 10.000 đồng = 480.000 đồng; bảng kê và DB đều ghi 480.000 đồng, chỉ có một charge cho căn/phí/kỳ. Case tính phí đạt. Case giá giữa tháng theo dõi riêng, chưa đạt." Ví dụ này chỉ dùng khi đã chạy thật trên bản dựng đang kiểm tra.
