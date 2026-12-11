# Báo cáo lỗi

Danh sách lỗi đã phát hiện, bản sửa tương ứng và các điểm thiết kế còn mở của Sprint 1, để tra cứu nhanh. Kết quả từng lượt chạy, môi trường và bằng chứng vẫn nằm trong [biên bản kiểm thử](QA_TEST_REPORT.md).

## Nguồn dữ liệu

- Lỗi lấy từ các đợt kiểm thử trong [QA_TEST_REPORT.md](QA_TEST_REPORT.md), đối chiếu yêu cầu trong [SPRINT1_COVERAGE_REVIEW.md](SPRINT1_COVERAGE_REVIEW.md).
- Bước tái hiện nằm trong [test case chức năng](QA_TEST_CASE_FUNCTIONAL.md), [test case giao diện](QA_TEST_CASE_UI.md) và [test case tích hợp](QA_TEST_CASE_INTEGRATION.md).
- `DEF-nn` là lỗi ghi nhận trong một đợt kiểm thử. `R-nn` là điểm thiết kế hoặc yêu cầu còn mở, không phải lỗi tái hiện đơn lẻ.
- Danh sách cần chạy lại sau mỗi bản sửa nằm trong [checklist hồi quy](QA_REGRESSION_CHECKLIST.md).

## Lỗi đã phát hiện và xử lý

| Mã | Mức | Hiện tượng | Phát hiện | Bản sửa | Xác nhận |
|---|---|---|---|---|---|
| DEF-01 | Trung bình | Ứng dụng kết nối nhầm cơ sở dữ liệu ngoài localhost | Đợt 1 | `0e14f83` giữ cấu hình database trên localhost | Đợt 4 chạy lại không tái hiện |
| DEF-02 | Trung bình | Phụ đề lặp lại tiêu đề trang, chiếm chỗ trên cửa sổ nhỏ | Đợt 2 | `0fb7171` rút gọn phần tiêu đề và bố cục | Đợt 2 kiểm tra lại đạt, đợt 4 đạt |
| DEF-03 | Thấp | Bảng rỗng hiện thông báo mặc định bằng tiếng Anh | Đợt 2 | Sửa nhãn trạng thái rỗng trong giao diện | Đợt 2 kiểm tra lại đạt |
| DEF-04 | Cao | Nâng cấp cơ sở dữ liệu đã có dữ liệu bị lỗi, ứng dụng không khởi động | Đợt 3 | `af0f8d4` sửa migration thanh toán và bổ sung test | INT-07 đạt ở đợt 3 và đợt 4 |
| DEF-05 | Cao | Tiền nộp dư ở kỳ sau bị cấn ngược vào kỳ đã phát hành trước đó | Đợt 3 | `3cd1c40` chỉ cấn số dư vào kỳ sau kỳ phát sinh | INT-03 và INT-04 đạt ở đợt 3 và đợt 4 |

## Điểm còn mở

| Mã | Mức | Nội dung | Trạng thái | Việc cần làm |
|---|---|---|---|---|
| R-02 | Cao | Trùng mã giao dịch | `73cfc9f` khóa theo mã và kiểm tra cả phiếu thu lẫn đóng góp trong giao dịch. MySQL ràng buộc duy nhất trong từng bảng. | Ghi trực tiếp qua SQL có thể dùng lại cùng một mã ở hai bảng. Hai mã khác nhau cho cùng một lần nộp vẫn cần đối soát. Hồi quy theo FUN-24 và FUN-30. |
| R-03 | Cao | Đơn giá phải chọn theo ngày đầu kỳ thu, không theo ngày phát hành | Đã sửa và có test | `BillingRules.rateDate()` và `7c829fa` dùng ngày đầu tháng; test `2f2539b` và ca FUN-29 kiểm tra đổi giá giữa tháng. Hồi quy lại khi sửa công thức tính phí. |
| R-04 | Trung bình | Chứng từ in lại lấy mã căn và tên hộ theo hồ sơ hiện tại | Còn mở | Chốt thông tin nhận diện nào phải giữ nguyên tại thời điểm phát hành, bổ sung snapshot và xác nhận bằng FUN-28. |
| R-05 | Trung bình | Tên người liên hệ của căn hộ và tên chủ hộ có thể lệch nhau | Còn mở | Chốt một nguồn tên chủ hộ hoặc tách hai trường, sửa nhãn trên màn hình, công nợ và chứng từ. |
| R-06 | Trung bình | Nhiều thao tác đọc ghi cơ sở dữ liệu chạy trên luồng giao diện | Chưa đủ kết quả để kết luận | Đo thời gian phản hồi khi database chậm, thử thao tác lặp và in cả kỳ; ghi lại cách tái hiện. |

## Trạng thái kiểm thử gần nhất

- Ngày 13/12/2026, bản có bộ lọc tầng và kiểm thử bàn phím sau `73cfc9f` trên Windows, JDK 25 và MySQL 8.4 tạm. Chạy `test-isolated.ps1` theo [QA.md](QA.md) được 132 ca đạt, 0 lỗi, 0 bỏ qua. Bốn ca MySQL từng bị bỏ qua đã chạy trong môi trường này.
- Nâng cấp thử trên MySQL 8.4 tạm với `schema.sql` và `demo-data.sql` của `b034a51`. Chạy `DatabaseBootstrap.initialize()` hai lần và kiểm tra lại mỗi lần. Số dòng giữ nguyên ở 8 bảng gồm 10 căn hộ, 3 tài khoản, 25 nhân khẩu, 1 kỳ thu, 18 khoản phải thu, 9 phiếu thu, 3 đóng góp và 0 dòng sao kê. Đã kiểm tra truy vấn các cột mới. Phép thử này không so sánh từng trường dữ liệu.
- Lượt chạy bổ sung UI-27 trên `69f23da` cùng thay đổi kiểm thử ngày 13/12/2026 cũng đạt 132/132, không bỏ qua. JavaFX từ chối mã sai, cho đặt lại mật khẩu bằng mã demo, từ chối mật khẩu cũ và mở đúng màn hình cư dân bằng mật khẩu mới. Hai lượt kiểm tra cùng 35 mục điều hướng theo vai trò. Lượt sau tạo 88 ảnh, gồm biểu mẫu khôi phục trống.
- `MySqlPagingTest` đo p95 cục bộ trên 12.000 dòng với 20 lượt đọc cho từng danh sách. Hai lượt ghi nhận lần lượt 80,2 và 120,4 ms cho nhân khẩu, 98,5 và 189,2 ms cho công nợ, 39,5 và 71,7 ms cho sao kê, 99,1 và 152,7 ms cho tìm khoản để ghép. Chưa đo tải đồng thời hoặc mạng chậm.
- `DesktopAcceptanceTest` mở các mục điều hướng của ba vai trò ở hai giao diện sáng và tối. Kích thước đo trên vùng nội dung JavaFX là 1080×700, 1280×820 và 1366×768. Ảnh được tạo lại trong `target/ui-review` khi chạy bộ kiểm thử. Chưa xác nhận toàn bộ ca thủ công, máy in thật hoặc trình đọc màn hình.
- Email và OTP dùng mô phỏng. Chưa nghiệm thu chứng thư của đơn vị hoặc mẫu danh sách nhân khẩu do nơi tiếp nhận phê duyệt.

## Quy ước trạng thái

| Trạng thái | Ý nghĩa |
|---|---|
| Mới | Đã ghi nhận, chưa có bản sửa. |
| Đang sửa | Có người nhận và đang xử lý. |
| Đã sửa, chờ kiểm tra | Có commit sửa, chưa chạy lại case liên quan. |
| Đã đóng | Có commit sửa, case hồi quy đạt và bằng chứng trong biên bản. |
| Chấp nhận có giới hạn | PM quyết định chấp nhận, ghi rõ điều kiện và rủi ro còn lại. |

Đóng một lỗi cần đủ ba phần: commit hoặc bản dựng chứa bản sửa, case hồi quy tương ứng đạt, và bằng chứng lưu trong [biên bản kiểm thử](QA_TEST_REPORT.md). Lỗi chưa có case hồi quy thì coi như chưa đóng.
