# Kế hoạch kiểm thử

## Mục tiêu

Kiểm tra BlueMoon trước khi bàn giao, tập trung vào việc ứng dụng có làm đúng những gì ban quản trị và kế toán cần làm hằng tháng không: lập khoản phải thu, phát hành kỳ thu, thu tiền của cư dân, theo dõi công nợ.

Hai câu hỏi cần trả lời: nghiệp vụ thu phí có chạy đúng từ đầu đến cuối không, và người dùng có thao tác được trên giao diện thật không.

## Phạm vi

**Có kiểm tra:**

- Đăng nhập và phân quyền giữa ban quản trị với kế toán.
- Quản lý căn hộ, nhân khẩu và chủ hộ.
- Thiết lập khoản thu và đơn giá có ngày hiệu lực.
- Phát hành kỳ thu theo tháng và sinh bảng kê.
- Xem trước và in thông báo thu phí, xuất CSV từ dữ liệu đang hiển thị.
- Ghi nhận thanh toán, xử lý nộp dư và theo dõi công nợ.
- Xem tổng quan và lịch sử giao dịch.

**Bổ sung Sprint 2** gồm đăng ký và ngừng đăng ký phương tiện (US-028), phí gửi xe (US-029), lập khoản phải thu từ hóa đơn tiện ích (US-030) và báo chuyển khoản tiện ích để kế toán đối chiếu (US-031).

Yêu cầu cư dân, đóng góp tự nguyện và biến động cư trú nằm ngoài đợt kiểm thử này.

## Cách làm

Kiểm tra theo bốn lớp, từ thấp lên cao:

1. **Đơn vị:** công thức tính tiền và quy tắc dữ liệu, chạy tự động bằng JUnit, không cần database.
2. **Tích hợp:** chạy luồng nghiệp vụ trên database demo MySQL của project, có tạo và xóa bản ghi tạm của case.
3. **Giao diện:** mở ứng dụng thật, thao tác bằng chuột và bàn phím, chụp ảnh màn hình.
4. **Đầu cuối:** chạy một kịch bản liền mạch từ tạo căn hộ đến xem công nợ, không bỏ bước.

Mỗi lớp có tài liệu riêng: [kịch bản kiểm thử](QA_TEST_SCENARIO.md), [test case chức năng](QA_TEST_CASE_FUNCTIONAL.md), [test case giao diện](QA_TEST_CASE_UI.md), [test case tích hợp](QA_TEST_CASE_INTEGRATION.md) và [dữ liệu kiểm thử](QA_TEST_DATA.md).

## Môi trường

| Thành phần | Yêu cầu |
|---|---|
| Máy chạy giao diện | Windows 10 hoặc 11, màn hình 1920x1080, có máy in PDF |
| Java | JDK 25, kiểm tra bằng `.\mvnw.cmd -version` |
| Maven | Maven Wrapper 3.9.16 kèm trong dự án |
| Cơ sở dữ liệu | MySQL 8.4 chạy bằng Docker Compose, database `bluemoon`, cổng 3307 |
| Dữ liệu mẫu | `src/main/resources/db/schema.sql` nạp trước, sau đó `database/demo-data.sql` nạp dữ liệu demo |
| Tài khoản thử | Ba tài khoản mẫu trong [dữ liệu kiểm thử](QA_TEST_DATA.md) |

Database QA duy nhất là `bluemoon` do Docker Compose của project quản lý ở cổng `3307`. Mọi test MySQL trong kế hoạch chạy trên database này; không dựng thêm database, schema hay container riêng. Ghi lại phiên bản từ `.\mvnw.cmd -version`, `docker version` và commit từ `git rev-parse HEAD` để người khác chạy lại được.

Dữ liệu đầu vào không đúng điều kiện của case thì dừng lại và ghi Bị chặn.

## Lịch

| Tuần | Nội dung | Kết quả cần có |
|---|---|---|
| Tuần 1 | Chốt phạm vi, viết kịch bản và test case | PM duyệt bộ tài liệu QA |
| Tuần 2 | Chạy test tự động, sửa lỗi chặn | Báo cáo test tự động không còn lỗi chặn |
| Tuần 3 | Kiểm tra giao diện và in ấn | Ảnh màn hình cho từng màn hình chính |
| Tuần 4 | Chạy kịch bản đầu cuối, tổng hợp | Biên bản kiểm thử và danh sách lỗi còn mở |

## Phân công

| Vai trò | Người phụ trách | Việc chính |
|---|---|---|
| Kiểm thử | thunganle272 | Viết test case, chạy kiểm tra, ghi biên bản |
| Phát triển | minhduong06-td, Danh Quan, HaTienDat2004 | Sửa lỗi ghi trong biên bản |
| Duyệt | PhamVanAn268 | Duyệt phạm vi, quyết định lỗi nào phải sửa trước nghiệm thu |

## Tiêu chí dừng

Chuyển sang nghiệm thu khi thỏa cả bốn điều:

1. Không còn lỗi mức cao chưa xử lý.
2. Mọi test case ưu tiên 1 đã chạy và đạt.
3. Kịch bản đầu cuối chạy hết một lượt, không lỗi chặn.
4. Biên bản có đủ ảnh, log và số liệu đối chiếu.

Còn lỗi mức trung bình thì PM quyết định chấp nhận và ghi lý do vào biên bản.

## Kiểm thử Sprint 2

Dùng tài khoản quản trị trên database demo được khởi tạo từ bản `database/demo-data.sql` mới. Nạp chồng bản seed mới lên dữ liệu cũ có thể giữ lại cả biển số cũ và biển số đã chuẩn hóa, làm sai số lượng xe. Nếu dữ liệu demo chưa đáp ứng điều kiện, ghi Bị chặn. Đặt các biến `BLUEMOON_IT_DB_*` và `BLUEMOON_IT_EXISTING_DB` theo [hướng dẫn kiểm thử](QA.md#chuẩn-bị-môi-trường), rồi chạy `.\mvnw.cmd '-Dtest=MySqlSprint2BillingTest' test` khi không có người khác dùng database demo. Các căn `Q3001`, `Q3002` và các kỳ thử 04, 05, 07, 08/2099 và 12/2026 phải còn trống, số dư nộp trước phải bằng 0. Test dọn các căn, phương tiện, hóa đơn và kỳ do nó tạo. Ghi kết quả từng case cùng log hoặc ảnh đối chiếu. Test bỏ qua vì thiếu cấu hình MySQL được ghi là Chưa chạy.

| Mã | Thao tác | Kết quả mong đợi |
|---|---|---|
| US-028 | Đăng ký xe cho một căn, nhập lại biển tương đương với định dạng khác ở căn khác, ngừng đăng ký xe cũ rồi đăng ký lại. Thử cả biển `51H-22233` đã có trong dữ liệu demo nhưng nhập dạng `51h 222.33`. | Biển được chuẩn hóa và chỉ có một đăng ký hoạt động. Biển sai định dạng hoặc trùng biển đang hoạt động bị từ chối. Sau khi ngừng, bản ghi cũ vẫn tra cứu được và biển có thể đăng ký lại. |
| US-029 | Phát hành kỳ thử cho căn 48 m² có hai xe máy hoạt động, một xe máy đã ngừng và một ô tô hoạt động. Ngừng thêm một xe máy và ô tô rồi phát hành kỳ tiếp theo. | Kỳ đầu có phí xe máy 140.000 đồng và phí ô tô 1.200.000 đồng. Tổng phải thu của căn là 2.156.000 đồng. Kỳ sau còn 70.000 đồng phí xe máy, phí ô tô 0 đồng có trạng thái Không phát sinh. Số liệu kỳ đầu giữ nguyên. |
| US-030 | Đăng nhập kế toán, mở **Tài chính → Điện, nước, internet**, nhập điện, nước, internet cho một căn và nhập thêm tiền điện cho kỳ khác. Nhập lần hai cùng căn, loại và kỳ với số tiền khác. Cập nhật hóa đơn hợp lệ trước khi phát hành, rồi thử sửa/xóa sau khi phát hành. | Mỗi căn, loại và kỳ chỉ có một hóa đơn. Lần nhập sau cập nhật hóa đơn đó theo [quy tắc nghiệp vụ](../guides/NGHIEP_VU.md). Chỉ hóa đơn thuộc kỳ phát hành sinh khoản `EXTERNAL_BILL`. Điện 375.000 đồng, nước 125.000 đồng và internet 200.000 đồng xuất hiện trong bảng kê. Tổng công nợ của căn 48 m² là 1.516.000 đồng. Hóa đơn của kỳ đã phát hành bị khóa sửa/xóa. |
| US-031 | Cư dân mở một khoản tiện ích còn nợ và chọn **Báo chuyển khoản**. Gửi báo cáo với mã giao dịch thử, thử gửi trùng, kiểm tra trạng thái ở **Chuyển khoản của căn hộ**. Kế toán từ chối có lý do, cư dân gửi lại, rồi hai lượt xác nhận đồng thời trong `MySqlTransferSubmissionTest`. | Cư dân chỉ thao tác trong căn hộ của mình. Công nợ giữ nguyên khi chờ hoặc bị từ chối. Lý do hiện cho cư dân, và chỉ một phiếu thu được ghi sau khi xác nhận. |

Đối chiếu thêm trên giao diện với dữ liệu demo chưa chỉnh sửa. Kỳ 11/2026 có 18 khoản, tổng phải thu 10.905.500 đồng, đã thu 4.512.000 đồng, còn 6.393.500 đồng. Sau khi phát hành kỳ 12/2026, bảng kê có 44 khoản, tổng phải thu 16.042.500 đồng. Căn A101 có phí gửi xe máy 70.000 đồng, tiền điện 356.000 đồng và tiền nước 182.000 đồng, tổng phải thu và còn nợ đều là 1.424.000 đồng. Xe máy đã ngừng của C1002 tạo phí 0 đồng.

## Thông báo, nhắc nợ và biên lai

| Mã | Cách kiểm tra | Kết quả mong đợi |
|---|---|---|
| US-013 | Trong MySQL thử gửi cùng một thông báo kỳ thu hai lần. Mở **Thông báo thu phí** dưới tài khoản cư dân và một cư dân căn khác. | Chỉ lần đầu tạo bản ghi và mỗi tài khoản thấy đúng thông báo của căn mình. |
| US-019-020 | Dùng `MySqlResidentNoticeTest` với ngày đến hạn, ngày sau hạn, một căn còn nợ và một căn đã thanh toán. Sau khi gửi tay, chạy lịch hai lần trong ngày và chạy lại sau đủ chu kỳ. | Chỉ căn còn nợ nhận nhắc nợ sau hạn. Gửi tay và lịch không tạo bản trùng trong ngày. Lịch chỉ gửi lại khi đủ số ngày. |
| US-014 | Dùng `ReceiptExporterTest` để mở lại PDF xuất ra. Trong **Lịch sử thu**, chọn một phiếu để xuất và hai phiếu để in qua máy in PDF. | PDF khớp mã phiếu, khoản thu, ngày, số tiền, mã giao dịch và tiền dư. Mỗi phiếu chiếm một trang, theo thứ tự đã chọn. |
| US-014 | Dùng `MySqlResidentNoticeTest` để ghi một khoản thu, thử ghi trùng mã giao dịch và tìm theo mã `PT-…`. | Cư dân đúng căn nhận một xác nhận kèm số tiền và tìm được biên lai. Cư dân căn khác không thấy xác nhận hoặc biên lai. |
| US-014 | Chạy `MySqlPaymentCorrectionTest` với `BLUEMOON_IT_CORRECTIONS_DB_URL` trỏ vào một schema MySQL trống dành riêng cho kiểm thử. Trong **Lịch sử thu**, chọn một phiếu và mở **Xử lý phiếu thu**. Kiểm tra hoàn tiền, hủy phiếu, điều chỉnh cấn trừ, lịch sử và CSV. | Phiếu gốc cùng mã sao kê vẫn tra cứu được. Công nợ và báo cáo phản ánh số điều chỉnh. Hai lần gửi cùng yêu cầu chỉ ghi một bút toán. Kế toán được ghi, cư dân chỉ đọc lịch sử của căn mình. |

## Phản hồi khi MySQL chậm

| Mã | Cách kiểm tra | Kết quả mong đợi |
|---|---|---|
| R-06 | Trên MySQL kiểm thử riêng, giữ khóa ghi bảng `payments` trong 4 giây từ một kết nối khác. Mở **Lịch sử thu**, thử bấm **Tìm kiếm**, sau đó chuyển sang **Thu nợ** trước khi nhả khóa. | Lịch sử hiện trạng thái đang tải và vô hiệu hóa tìm kiếm. Thanh điều hướng vẫn hoạt động. Sau khi nhả khóa, Thu nợ hiển thị khoản còn nợ và bật lại tìm kiếm. |
| R-06 | Mở **Tổng quan** và **Công nợ**. Dùng tài khoản cư dân tìm lần lượt mã phiếu hợp lệ và một mã không tồn tại trong **Lịch sử thu**. | Số liệu xuất hiện sau khi tải xong. Mã hợp lệ tìm đúng phiếu. Kết quả rỗng có thông báo và nút xuất bị vô hiệu hóa. |

| R-06 | Mở BlueMoon khi cổng kết nối MySQL thử nghiệm chưa phục vụ, sau đó khôi phục kết nối và bấm **Thử kết nối lại** hai lần liên tiếp. | Màn hình báo lỗi kết nối. Nút thử lại bị khóa ngay khi bấm và màn hình đăng nhập xuất hiện sau khi kết nối thành công. |
| R-06 | Giữ khóa ghi `app_users` trong 3 giây trên MySQL thử nghiệm. Thử đăng nhập với tài khoản thử không tồn tại, đổi giao diện trong lúc chờ rồi thử lại với tài khoản mẫu hợp lệ. | Nút hiện **Đang đăng nhập…** và các trường tạm khóa. Nút đổi giao diện vẫn hoạt động. Khi nhận kết quả, ứng dụng báo thông tin đăng nhập chưa đúng và cho thử lại. Tài khoản hợp lệ vào được trang Tổng quan. |
| R-06 | Giữ khóa ghi `payments` rồi mở **Báo cáo thu-chi**. Chạy một lần với khóa 3 giây và một lần với khóa 6 giây cùng `socketTimeout=4000`. Sau khi báo lỗi, nhả khóa và bấm **Thử lại**. Bấm **Xuất PDF năm** rồi chuyển sang **Tổng quan** khi báo cáo năm đang tải. | Giao diện phản hồi trong khi các nút xuất theo tháng tạm khóa. Báo cáo hiện sau khi tải hoặc sau lần thử lại thành công. Người dùng vẫn chuyển trang được trong lúc tải số liệu năm. |
| R-06 | Giữ khóa ghi `billing_periods` trong 3 giây, mở **Kỳ thu**, rồi chuyển sang **Tổng quan** trước khi nhả khóa. Quay lại **Kỳ thu**. | Hiện trạng thái đang tải. Người dùng vẫn chuyển trang được và nút **Làm mới** hoạt động lại khi có dữ liệu. |
| R-06 | Giữ khóa `bluemoon-payment-reference` trong 3 giây. Ở **Thu nợ**, lưu phiếu với mã giao dịch đã tồn tại và thử đóng hộp thoại trong lúc chờ. | Hộp thoại hiện **Đang lưu phiếu thu…**, tạm khóa các trường và giữ hộp thoại mở. Sau khi nhận lỗi mã trùng, có thể chỉnh lại hoặc đóng hộp thoại. |

Các tình huống trên đã chạy trên JavaFX Windows với MySQL thử nghiệm ngày 04/12/2026.

| Mã | Cách kiểm tra bổ sung | Kết quả mong đợi |
|---|---|---|
| R-06 | Giữ khóa ghi trên bảng của màn hình đang kiểm tra. Kiểm tra **Căn hộ**, **Cư dân**, **Phương tiện**, **Loại phí**, **Điện, nước, internet**, **Tài khoản**, **Biến động cư trú** và **Yêu cầu cư dân**. | Giữ được thanh điều hướng trong khi tải, các thao tác phụ thuộc dữ liệu tạm khóa và có thể tải lại sau lỗi. |
| R-06 | Trì hoãn kết nối khi lưu trong **Sổ chi phí**, **Đóng góp** và **Đối chiếu chuyển khoản**. Thử lưu lần hai và đóng hộp thoại khi đang chờ. | Mỗi lần bấm chỉ gửi một yêu cầu. Sau khi thành công, danh sách được cập nhật. Nếu thất bại, hộp thoại hiển thị lỗi và giữ dữ liệu để sửa. |
| R-06 | Trong **Bảng kê phải thu**, chọn kỳ có nhiều căn và bấm **In cả kỳ**. Chọn máy in PDF, thử chuyển trang trong lúc in, rồi mở tệp đã lưu. | Giao diện tiếp tục phản hồi. Mỗi căn có một trang, giữ thứ tự bảng kê. Tiêu đề, cột số tiền và chữ ký nằm trong vùng in. |

## Giao diện sáng và tối

- Chuyển chế độ trên màn hình đăng nhập và thanh trên sau khi đăng nhập. Đổi qua lại khi đang mở **Tổng quan** để kiểm tra trang đang xem không bị tải lại.
- Ở chế độ tối, kiểm tra bảng **Lịch sử thu**, biểu đồ **Báo cáo thu-chi**, danh sách chọn tháng và hộp thoại xác nhận nộp dư. Kiểm tra chữ, mục được chọn và nút mặc định.
- Đăng xuất rồi mở lại ứng dụng. Chế độ vừa chọn vẫn được áp dụng. Chuyển về chế độ sáng và xác nhận lựa chọn mới được lưu.

## Rủi ro

Cần hồi quy trước nghiệm thu: đăng nhập và phân quyền; hồ sơ và chủ hộ; phát hành kỳ và chống trùng; đơn giá giữa tháng (FUN-29); thanh toán, cấn trừ và gửi trùng/đồng thời (FUN-24, FUN-30); in chứng từ và thông tin lịch sử. Ghi kết quả từng case vào biên bản; case chưa chạy không tính là đạt.

| Rủi ro | Ảnh hưởng | Cách giảm |
|---|---|---|
| Máy kiểm tra thiếu JDK 25 | Không biên dịch được, không chạy được test | Kiểm tra `mvnw -version` trước mỗi lượt |
| Trỏ nhầm database khi chạy test có ghi dữ liệu | Mất dữ liệu demo, kết quả sai | Kiểm tra URL trước mỗi lượt, chỉ trỏ tới database kiểm thử riêng |
| Không có máy in thật | Không kiểm tra được bản in giấy | Dùng máy in PDF, lưu tệp làm bằng chứng |
| Dữ liệu thử lẫn với dữ liệu thật | Số liệu đối chiếu không khớp | Dùng bộ dữ liệu riêng trong [dữ liệu kiểm thử](QA_TEST_DATA.md) |
| Cuối kỳ gấp thời gian | Bỏ sót case giao diện | Ưu tiên case mức 1 và kịch bản đầu cuối trước |

## Tài liệu tham chiếu

- [Kịch bản kiểm thử](QA_TEST_SCENARIO.md)
- [Test case chức năng](QA_TEST_CASE_FUNCTIONAL.md)
- [Test case giao diện](QA_TEST_CASE_UI.md)
- [Test case tích hợp](QA_TEST_CASE_INTEGRATION.md)
- [Dữ liệu kiểm thử](QA_TEST_DATA.md)
- [Biên bản kiểm thử](QA_TEST_REPORT.md)
- [Quy tắc nghiệp vụ](../guides/NGHIEP_VU.md)
