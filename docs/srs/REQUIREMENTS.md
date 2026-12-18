# Đặc tả yêu cầu BlueMoon

## Mục đích

BlueMoon có giao diện JavaFX và web để ban quản trị, kế toán và cư dân quản lý hồ sơ, khoản thu và dịch vụ chung cư theo quyền. Tài liệu tóm tắt phạm vi hiện có để nhóm, người dùng và QA cùng nắm.

Quy tắc tính phí chi tiết nằm trong [hướng dẫn nghiệp vụ](../guides/NGHIEP_VU.md). Các điểm còn mở theo dõi trong [đối chiếu Sprint 1](../qa/SPRINT1_COVERAGE_REVIEW.md).

## Người dùng

| Vai trò | Việc chính |
|---|---|
| Ban quản trị (`ADMIN`) | Quản lý hồ sơ, danh mục khoản thu, phương tiện, yêu cầu cư dân và tài khoản. |
| Kế toán (`ACCOUNTANT`) | Quản lý danh mục khoản thu và hóa đơn tiện ích, phát hành kỳ thu, tra cứu bảng kê và công nợ, ghi nhận thanh toán và đóng góp, xem lịch sử thu. |
| Cư dân (`RESIDENT`) | Xem căn hộ, hồ sơ theo phạm vi tài khoản, công nợ và phiếu thu được phép xem. Thành viên gắn nhân khẩu chỉ xem hồ sơ cá nhân của mình. Yêu cầu hỗ trợ và báo chuyển khoản thuộc người gửi. |

Quyền được kiểm tra ở tầng xử lý nghiệp vụ. Ẩn một mục trên giao diện không thay được việc kiểm tra quyền.

## Chức năng

### Tài khoản

- Đăng nhập bằng tên đăng nhập, email hoặc số điện thoại đã đăng ký. Tạo tài khoản quản trị đầu tiên khi hệ thống chưa có tài khoản.
- Phân quyền theo ba vai trò trên, cho người dùng tự đổi mật khẩu và khóa đăng nhập tạm thời sau nhiều lần nhập sai.
- Quản trị viên có thể khóa, mở khóa và đổi vai trò tài khoản khác sau khi nhập lại mật khẩu. Vai trò cư dân cần liên kết với căn hộ đang hoạt động.
- Quản trị viên xác minh danh tính người yêu cầu và xác nhận lại mật khẩu quản trị trước khi cấp lại mật khẩu cho tài khoản khác đang hoạt động. Cư dân đã xác minh có thể đặt lại mật khẩu bằng CCCD/CMND, số điện thoại và mã OTP khi bật khôi phục. Bản demo mô phỏng OTP và email.
- Khóa thủ công, đổi vai trò và cấp lại mật khẩu thu hồi phiên cũ. Quản trị viên xem được thời điểm và người thực hiện mỗi lần cấp lại mật khẩu thành công.
- Tài khoản cư dân truy cập dữ liệu theo căn hộ. Ngừng sử dụng căn hộ hoặc ghi nhận người cuối cùng chuyển đi sẽ khóa tài khoản, thu hồi phiên và thông tin xác minh khôi phục. Ban quản trị kiểm tra lại trước khi mở khóa.

### Hồ sơ chung cư

- Ban quản trị thêm và cập nhật căn hộ, cư dân, chủ hộ, phương tiện và biến động cư trú. Kế toán được tra cứu căn hộ, nhân khẩu và biến động cư trú. Sơ đồ theo tầng chỉ hiển thị các căn hộ thuộc phạm vi được xem và khớp bộ lọc.
- Hệ thống kiểm tra mã căn, hộ khẩu, giấy tờ và biển số theo quy tắc trong hướng dẫn nghiệp vụ.
- Biến động cư trú được lưu để tra cứu; hiện chưa làm thay đổi số nhân khẩu dùng để tính phí.

### Khoản thu và kỳ thu

- Ban quản trị và kế toán tạo khoản thu, bật/tắt khoản thu và đặt đơn giá theo ngày hiệu lực.
- Hệ thống tính được theo diện tích, nhân khẩu, phương tiện, mức cố định hoặc hóa đơn tiện ích.
- Khi kế toán phát hành kỳ tháng, hệ thống chỉ tạo khoản thu, kể cả phí tiện ích, cho căn hộ đang hoạt động và đủ điều kiện. Mỗi tháng chỉ có một kỳ.
- Kế toán chốt sổ theo tháng hoặc cả năm khi đủ 12 kỳ. Ban quản trị mở lại từng kỳ. Mỗi lần thay đổi phải lưu người thực hiện, thời điểm và lý do. Kỳ đã chốt từ chối ghi sổ hoặc điều chỉnh làm thay đổi số liệu kỳ đó.
- Bảng kê lưu cách tính, số lượng, đơn giá và số tiền tại lúc phát hành. Sửa hồ sơ sau đó không tính lại kỳ đã phát hành.

### Thanh toán và đối soát

- Kế toán ghi nhận tiền mặt hoặc chuyển khoản cho từng khoản phải thu.
- Tiền nhận cấn vào khoản đang chọn; phần dư giữ lại cho căn hộ và có thể cấn vào kỳ phát hành sau.
- Khi kế toán nhập lại các dòng sao kê giống hệt, số phiếu và tổng tiền thu giữ nguyên. Nếu một mã đã nhập có dữ liệu khác, hệ thống từ chối lần nhập đó.
- Khi kế toán đã xác nhận chuyển khoản, dòng sao kê khớp mã, ngày và số tiền được gắn với phiếu hợp lệ chưa ghép trong kỳ mở. Thiếu mã `BM` trong nội dung vẫn cho phép ghép. Mã `BM` mâu thuẫn với phiếu ngăn tự động ghép.
- Nếu mã sao kê khác mã đã xác nhận, kế toán có thể ghép với phiếu cũ khi mã `BM` và số tiền xác định duy nhất giao dịch, ngày hạch toán cách ngày báo và ngày thu tối đa 3 ngày. Báo chuyển khoản đang chờ cần khớp đúng ngày. [Quy tắc đối soát](../guides/NGHIEP_VU.md#đối-soát-sao-kê-ngân-hàng) mô tả từng trường hợp.
- Kế toán có thể ghép dòng sao kê với đóng góp chuyển khoản đã ghi nhận khi khớp mã, ngày và số tiền. Ghép với phiếu hoặc đóng góp đã có phải giữ nguyên số tiền đã thu, số dư và công nợ.
- Mỗi thông báo thu phí mới lưu các dòng chi tiết tại thời điểm gửi để hiển thị trong hộp thư và email. Thông báo cũ thiếu chi tiết chỉ hiển thị nội dung đã lưu.
- Người dùng tra cứu bảng kê, công nợ, lịch sử thu, in thông báo và xuất CSV. Quản trị viên và kế toán in thông báo cả kỳ. Tải PDF nhiều biên lai chỉ thành công nếu người dùng được xem tất cả phiếu đã chọn.
- Mã `BM` của từng khoản dùng chung cho thông báo, VietQR và đối soát. VietQR chỉ dùng cho khoản còn nợ. Bản demo luôn dùng người nhận mô phỏng và hiển thị cảnh báo. Bản production cần cấu hình đầy đủ người nhận. Giao dịch có nhiều mã cần đối soát thủ công.
- Kế toán lọc sổ chi theo khoảng ngày, xem tổng chi, ghi và sửa khoản chi trong kỳ mở. Mỗi lần sửa lưu dữ liệu trước và sau, người sửa và thời điểm. Hệ thống từ chối biểu mẫu cũ kể cả khi số liệu đã được sửa trở về giá trị ban đầu.
- Quản trị viên và kế toán xem lại báo cáo các tháng cũ. Excel tháng có bảng công nợ từng căn, gồm số phải thu, đã thu hồi và còn nợ.

### Tiện ích, đóng góp và yêu cầu cư dân

- Kế toán nhập hóa đơn điện, nước hoặc internet trước khi phát hành kỳ.
- Đóng góp tự nguyện ghi nhận riêng, không cộng vào công nợ bắt buộc. Kế toán có thể dừng và mở lại đợt trong khung ngày đã đặt. Phiếu đã thu được giữ nguyên. Cư dân được xem tổng và xuất lịch sử đóng góp theo phạm vi của hộ sau bàn giao.
- Cư dân gửi yêu cầu; ban quản trị phân loại, cập nhật trạng thái và ghi chú xử lý.

## Quy tắc quan trọng

- Đơn giá của kỳ chọn theo ngày đầu tháng: lấy mức giá gần nhất có hiệu lực vào ngày đó.
- Tiền làm tròn đến đồng theo quy tắc `HALF_UP`.
- Phát hành kỳ và ghi nhận thanh toán phải xong cả hoặc không ghi gì.
- Bảng kê và lịch sử thu dùng mã căn và tên hộ tại thời điểm phát hành khoản thu. Chứng từ đã phát hành trước khi lưu hai trường này dùng dữ liệu hồ sơ hiện tại.

## Yêu cầu chất lượng

- JavaFX và web dùng chung nghiệp vụ và MySQL, giao diện tiếng Việt.
- Số tiền tính và hiển thị phải nhất quán; thao tác tài chính cần có lịch sử để đối chiếu.
- Mật khẩu băm bằng BCrypt, không lưu mật khẩu thuần.
- Lỗi kết nối hoặc dữ liệu không hợp lệ phải báo cho người dùng; thao tác ghi không để lại dữ liệu dở dang.

## Điều kiện nghiệm thu chính

- Mỗi vai trò chỉ làm được thao tác được phép; tầng xử lý cũng phải từ chối khi sai quyền.
- Phát hành kỳ tạo đúng khoản và số tiền theo hồ sơ, đơn giá và ngày đầu kỳ; lỗi giữa chừng không để lại dữ liệu một phần.
- Thanh toán cập nhật đúng số đã cấn, số còn nợ, số dư và lịch sử; mã giao dịch trùng bị từ chối.
- Bảng kê, công nợ, lịch sử thu, thông báo in và CSV khớp dữ liệu đã lưu.
- Kiểm tra theo [kế hoạch QA](../qa/QA_TEST_PLAN.md) và [test case chức năng](../qa/QA_TEST_CASE_FUNCTIONAL.md).

## Đối chiếu với Raw Log và Traceability Matrix

US-001 và US-002 lần lượt thuộc PB-001 và PB-002, cùng liên quan NFR-001. Traceability Matrix chưa gán RAW cho hai yêu cầu này. RAW-009 mô tả phương tiện và phí gửi xe, tương ứng US-028 và US-029.

Các đề xuất dưới đây chưa có User Story trong ma trận. Bảng ghi lại phạm vi thực tế để tránh tính nhầm vào kết quả nghiệm thu 31 User Story.

| Yêu cầu | Phạm vi JavaFX và web |
|---|---|
| RAW-014 | Ban quản trị gửi cảnh báo khẩn trong ứng dụng. Cư dân xác nhận đã đọc. |
| RAW-015 | Người gửi đánh giá một lần theo yêu cầu bảo trì đã xử lý. |
| RAW-018 | Mặc định tắt. Quản trị viên nhập văn bản, lãi suất, ngày hiệu lực và ân hạn cho phí SERVICE theo m². Kế toán duyệt từng khoản hoặc hệ thống tự ghi khi phát hành kỳ hiện tại nếu quản trị viên bật riêng tùy chọn này. Lưu quyết định ghi hoặc miễn theo từng khoản gốc. |
| RAW-019 | Cư dân đăng ký khách qua đêm và quản trị viên duyệt trong sổ nội bộ. |
| RAW-021, RAW-026 | Chủ hộ đã xác minh tạo tài khoản cho thành viên cùng hộ. Quản trị viên bàn giao quyền cho người đủ điều kiện, thu hồi phiên cũ, giữ công nợ và số dư của căn. Phiếu thu cũ không chuyển cho chủ mới. |
| RAW-022 | Quản trị viên ghi nhận cấp, tạm khóa, mở lại, mất và trả thẻ. Không kết nối phần cứng hoặc tự khóa do nợ phí. |
| RAW-024 | Quản lý nhà thầu và liên kết với khoản chi để tổng hợp theo tháng. |
| RAW-029 | Bỏ phiếu tham khảo nội bộ, mỗi căn một phiếu cho mỗi cuộc. |

## Những việc bản hiện tại chưa làm

- Biến động cư trú chưa dùng trong phép tính số nhân khẩu.
- Cấu hình demo chỉ dùng dữ liệu giả. Chưa nghiệm thu mẫu nhân khẩu của cơ quan tiếp nhận, chứng thư tổ chức, máy in vật lý hoặc dịch vụ gửi tin thật.
