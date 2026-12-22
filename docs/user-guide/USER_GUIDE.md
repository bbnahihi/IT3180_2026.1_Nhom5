# Hướng dẫn sử dụng BlueMoon

## Bắt đầu

Chọn phần hướng dẫn dành cho [Ban quản trị](#ban-quản-trị), [Kế toán](#kế-toán) hoặc [Cư dân](#cư-dân). Kế toán có thể mở thẳng [quy trình đối soát sao kê](#nhập-và-đối-chiếu-sao-kê).

1. Với hệ thống trống, người phụ trách tạo tài khoản Ban quản trị đầu tiên theo hướng dẫn trên màn hình. Trên web độc lập, hoàn tất bước này tại `/setup` trước khi chia sẻ đường dẫn.
2. Đăng nhập bằng tên đăng nhập, email hoặc số điện thoại đã đăng ký. Nếu dùng [bản demo trên desktop hoặc web cục bộ](../../README.md#chạy-ứng-dụng-desktop), chọn tài khoản mẫu theo vai trò.
3. Thanh bên nhóm các chức năng theo vai trò. Thanh trên hiển thị nhóm và trang đang mở. Xong việc thì chọn **Đăng xuất**. Muốn đổi mật khẩu thì chọn **Đổi mật khẩu**.
4. Dùng công tắc ở góc trên bên phải để đổi giao diện. Biểu tượng mặt trời là chế độ sáng, biểu tượng mặt trăng là chế độ tối. BlueMoon ghi nhớ lựa chọn cho lần mở sau trên cùng tài khoản hệ điều hành.

## Ban quản trị

### Chuẩn bị hồ sơ

1. Mở **Căn hộ**, thêm căn hộ và thông tin liên hệ.
2. Mở **Nhân khẩu**, thêm cư dân vào đúng căn hộ rồi chọn chủ hộ.
3. Mở **Phương tiện**, chọn căn hộ, loại xe và **Ngày bắt đầu**. Khi xe ngừng gửi, chọn **Ngừng đăng ký** và nhập ngày đầu tiên xe không còn gửi. Cả hai ngày đều tính theo giờ Việt Nam và không được sau hôm nay. BlueMoon tự tính phí từng loại xe theo ngày đăng ký. Ví dụ, xe máy đăng ký ngày 31/01 và ngừng từ 01/02 chỉ tính 1 ngày trong tháng 1. Với đơn giá 70.000 đồng/tháng, số tiền là 70.000 ÷ 31 ≈ 2.258 đồng. Tháng 2 không phát sinh phí cho xe này. Các kỳ đã phát hành giữ nguyên.

Dữ liệu bị từ chối thì sửa theo nội dung báo lỗi rồi lưu lại.

### Thiết lập khoản thu

Ban quản trị và kế toán đều có thể mở **Thu phí → Khoản thu** để tạo khoản thu, chọn cách tính, thêm đơn giá kèm ngày hiệu lực và bật hoặc ngừng áp dụng khoản thu.

Nhập đơn giá với tối đa hai chữ số thập phân, không dùng dấu phân cách hàng nghìn. Cả `10000,25` và `10000.25` đều tương ứng với 10.000,25 đồng. Hệ thống giữ nguyên đơn giá khi tính phí và làm tròn thành tiền đến đồng sau khi tính số ngày áp dụng. Ví dụ, căn 80 m² tính đủ tháng với đơn giá này phải nộp 800.020 đồng.

### Các việc khác

- **Yêu cầu - phản ánh** để xem yêu cầu mới, phân loại, cập nhật trạng thái và ghi chú xử lý.
- **Biến động cư trú** để ghi nhận thường trú, tạm trú hoặc tạm vắng theo ngày và lưu lịch sử. Ngày bắt đầu và ngày kết thúc đều được tính. Khi các khoảng thời gian chồng nhau, dùng bản ghi có ngày bắt đầu gần nhất. Nếu trùng ngày, dùng lần ghi nhận mới nhất.
- Trong **Nhân khẩu**, tìm theo căn hộ hoặc họ tên, chọn trạng thái cư trú rồi bấm **Tìm kiếm**. **Chưa ghi nhận** nghĩa là không có biến động nào có hiệu lực hôm nay. Bấm **Xóa lọc** để xem lại toàn bộ danh sách.
- Trong **Nhân khẩu**, chọn **Chuyển đi** ở dòng cần cập nhật, chọn ngày và xác nhận. Nếu chủ hộ chuyển đi và còn người ở lại, chọn chủ hộ mới. Dùng **Gồm người đã chuyển đi** để xem ngày chuyển đi. Khi một người chuyển sang căn hộ khác, ghi nhận chuyển đi ở căn cũ rồi dùng **Thêm nhân khẩu** ở căn mới. Kiểm tra quyền truy cập căn hộ của tài khoản liên quan trong **Tài khoản & phân quyền**.
- Trong **Căn hộ**, chọn tầng để lọc ngay danh sách. Dùng **Tìm kiếm** để kết hợp tầng với mã căn, vị trí, mã hộ hoặc liên hệ. **Xóa lọc** trả về toàn bộ danh sách. Cột **Vị trí** lưu địa chỉ riêng với mã căn. Tài khoản cư dân cùng hộ xem chung phí và công nợ. Phạm vi hồ sơ cá nhân phụ thuộc liên kết giữa tài khoản và nhân khẩu. Khi ngừng sử dụng căn hoặc nhân khẩu cuối cùng chuyển đi, hệ thống khóa tài khoản cư dân liên quan và thu hồi thông tin khôi phục. Kiểm tra lại chủ thể và thông tin khôi phục trước khi mở khóa. Phản ánh được ghi theo tài khoản đăng nhập.
- **Nhân khẩu** và **Công nợ theo hộ** phân trang. Xuất tệp lấy toàn bộ kết quả theo bộ lọc, không chỉ trang đang xem. Thu hẹp bộ lọc nếu vượt 10.000 dòng. Excel bỏ các căn chưa có nhân khẩu; bảo vệ tệp vì có thông tin định danh.
- Mặc định Excel dùng mẫu nội bộ. Để dùng mẫu do cơ quan tiếp nhận phê duyệt, đặt `BLUEMOON_ROSTER_TEMPLATE` là đường dẫn XLSX, `BLUEMOON_ROSTER_UNIT` là đơn vị và `BLUEMOON_ROSTER_VERSION` là phiên bản trước khi mở app. Dùng một trang tính, không macro, công thức hoặc liên kết ngoài. Tiêu đề có thể chứa `{{unit}}`, `{{version}}`, `{{date}}`. Dành đúng một dòng văn bản làm mẫu; mỗi ô dữ liệu chứa một trường: `{{name}}` (bắt buộc), `{{number}}`, `{{apartment}}`, `{{location}}`, `{{household}}`, `{{birth}}`, `{{gender}}`, `{{id}}`, `{{relationship}}`, `{{arrival}}`, `{{status}}`, `{{departure}}`. Lưu sang tệp mới và đối chiếu với mẫu gốc trước khi nộp.
- **Đóng góp:** chọn quỹ để xem thời gian áp dụng, tổng thực nhận và các phiếu đóng góp; có thể xuất CSV cho quỹ đang chọn.
- Trong **Tài khoản & phân quyền**, mở **Thao tác** ở dòng tài khoản cần quản lý. Chọn **Khóa tài khoản**, **Mở khóa tài khoản** hoặc **Đổi vai trò**, rồi nhập mật khẩu quản trị để xác nhận. Khi đổi sang vai trò cư dân, chọn căn hộ đang hoạt động. Sau khi bị khóa hoặc đổi vai trò, người dùng cần đăng nhập lại để sử dụng tài khoản với trạng thái mới.
- Chọn **Xác minh số nhận OTP** sau khi đối chiếu giấy tờ và xác minh cư dân sở hữu số điện thoại hiển thị. Nếu cần hỗ trợ trực tiếp, chọn **Cấp lại mật khẩu**, nhập mật khẩu quản trị hiện tại rồi đặt mật khẩu mới. Gửi mật khẩu mới qua kênh riêng và nhắc người dùng đổi mật khẩu sau khi đăng nhập. Mục **Lịch sử cấp lại mật khẩu** cho biết thời điểm và người thực hiện các lần cấp lại thành công, kể cả qua SMS.

## Kế toán

### Tra cứu theo tầng

Trong **Căn hộ**, chọn tầng hoặc tìm theo mã căn rồi mở **Sơ đồ theo tầng**. Mỗi ô ghi mã căn và tình trạng sử dụng. Sơ đồ nhóm căn theo tầng dựa trên mã căn. Kế toán có thể tra cứu **Căn hộ**, **Nhân khẩu** và **Biến động cư trú**. Chỉ ban quản trị được sửa hồ sơ. Cư dân chỉ thấy căn của mình.

### Theo dõi đóng góp tự nguyện

Trong **Công nợ & thu tiền → Đóng góp**, bấm **Tạo đợt đóng góp** và nhập mã, tên quỹ, ngày bắt đầu và ngày kết thúc. Chọn quỹ rồi bấm **Ghi nhận đóng góp** để lưu số tiền và ngày thực nhận của từng căn hộ. Với đợt có thời hạn, ngày thực nhận phải nằm trong khoảng đã chọn, kể cả hai ngày đầu và cuối. Không lập phiếu nếu hộ không đóng. Tổng đã nhận và CSV chỉ gồm các phiếu của quỹ đang chọn. Kế toán chọn **Dừng đợt** để ngừng nhận tiền sớm hoặc **Mở lại đợt** để tiếp tục trong thời hạn ban đầu. Các phiếu đã thu được giữ nguyên và không phát sinh công nợ.

### Chuẩn bị và phát hành kỳ thu

1. Kiểm tra danh mục và đơn giá ở **Thu phí → Khoản thu**.
2. Mở **Thu phí → Hóa đơn dịch vụ** để nhập, sửa hoặc xóa hóa đơn của tháng trước khi phát hành.
3. Mở **Thu phí → Kỳ thu → Phát hành kỳ thu**, chọn tháng, ngày phát hành và hạn nộp. Bấm **Xem trước** để kiểm tra số căn, số khoản và tổng phải thu trước bù trừ. Xác nhận phát hành để tạo bảng kê. Mỗi tháng chỉ có một kỳ.
4. Trên desktop, kết quả phát hành hiện ngay trong danh sách kỳ thu. Nếu tháng đã tồn tại, sửa tháng trong hộp thoại hoặc mở kỳ đã có để kiểm tra. Nếu mất kết nối khi xác nhận, tải lại danh sách để kiểm tra kỳ vừa tạo trước khi thử lại.
5. Chọn **Bảng kê** để kiểm tra từng khoản trước khi in hoặc gửi thông báo. Đối chiếu cả số phải thu, số đã cấn trừ và số còn nợ. Hộ có tiền nộp trước từ kỳ cũ có thể còn nợ ít hơn tổng tiền ở bước xem trước.

Nếu có hộ mới sau khi phát hành, Ban quản trị cập nhật **Ngày hộ thực tế chuyển đến**. Kế toán mở menu **…** của kỳ trên desktop hoặc mở sổ kỳ trên web, chọn **Phát hành bổ sung**, kiểm tra danh sách căn và tổng tiền rồi xác nhận. Chỉ căn đang hoạt động, chuyển đến trong tháng và chưa có khoản thu trong kỳ mới xuất hiện. Phí dịch vụ và phí quản lý theo m² tính từ ngày chuyển đến đến hết tháng. Các khoản khác giữ nguyên cách tính và kỳ giữ nguyên hạn nộp. Kỳ đã quá hạn nộp không nhận phát hành bổ sung.

Nếu phát hành nhầm, chọn **Xóa kỳ thu** và xác nhận. Chỉ xóa được kỳ đang mở, chưa có thanh toán, bù trừ, báo chuyển khoản, thông báo, quyết định lãi hoặc lịch sử chốt sổ. Sau khi xóa, kế toán có thể sửa dữ liệu và phát hành lại.

### Chốt sổ và mở lại

Trong **Kỳ thu**, kế toán kiểm tra các khoản nợ, sao kê và giao dịch chờ trước khi mở menu **…** bên cạnh **Bảng kê** trên dòng kỳ. Chọn chốt tháng hoặc cả năm và nhập lý do. Chốt năm cần đủ 12 kỳ đã phát hành. Kỳ đã chốt không cho ghi thêm thanh toán, điều chỉnh, khoản chi, đóng góp hay sao kê thuộc kỳ đó. Khoản nợ cũ vẫn hiện trên báo cáo; muốn thu tiếp phải đề nghị Ban quản trị mở lại đúng tháng và ghi lý do. Cả hai vai trò xem được lịch sử thao tác trong cùng menu.

### Ghi nhận thanh toán

1. Mở **Công nợ & thu tiền → Thu nợ** để tìm các khoản còn nợ theo căn hộ hoặc kỳ thu. Nút **Ghi nhận thanh toán** trên bảng điều khiển mở cùng trang với kỳ đang xem.
2. Ở dòng cần thu, mở **Thao tác → Ghi nhận thanh toán**, rồi nhập người nộp, ngày thu, số tiền, hình thức thanh toán và mã đối chiếu. Với phiếu thu, đóng góp và hóa đơn tiện ích, nhập số tiền nguyên bằng chữ số liền nhau. Ví dụ, nhập `10000` cho số tiền 10.000 đồng.
3. Kiểm tra lại rồi lưu. Nếu số tiền lớn hơn dư nợ, kiểm tra phần chênh trước khi xác nhận. Trên desktop, chọn **Lưu và ghi số dư**. Màn hình thu nợ hiển thị số tiền nộp trước và mã căn. Ví dụ, khoản còn nợ 525.000 đồng và hộ nộp 600.000 đồng thì khoản đó được thanh toán đủ, 75.000 đồng còn lại được giữ cho kỳ sau của hộ.
4. Mở **Lịch sử thu** để đối chiếu phiếu đã ghi và xuất CSV. Chọn một phiếu rồi bấm **Xuất PDF biên lai**. Để in nhiều phiếu trong cùng một lệnh, giữ Ctrl hoặc Shift khi chọn rồi bấm **In biên lai đã chọn**.

Khi ghi nhận chuyển khoản trực tiếp, nhập mã giao dịch ngân hàng để tránh ghi trùng. Với giao dịch do cư dân gửi, mở **Đối chiếu chuyển khoản** và so mã, ngày, người chuyển và số tiền với sao kê. Chọn **Đã đối chiếu và xác nhận** để ghi phiếu thu, hoặc **Từ chối** và nhập lý do để cư dân có thể sửa và gửi lại.

### Hoàn tiền, hủy và điều chỉnh phiếu thu

Trong **Lịch sử thu**, chọn một phiếu, bấm **Xử lý phiếu thu → Ghi xử lý**, rồi nhập lý do trước khi xác nhận.

- **Hoàn tiền** ghi số tiền thực tế đã trả và ngày trả. Số tiền hoàn được trừ vào phần nộp trước còn sử dụng được, sau đó giảm phần cấn trừ trên khoản thu gốc. Báo cáo giảm tiền thu trong tháng hoàn.
- **Hủy phiếu** đảo phiếu ghi sai về ngày thu ban đầu khi phiếu đủ điều kiện hủy. Giao dịch đã hoàn tiền hoặc có phần nộp trước đã dùng cho kỳ sau cần được kiểm tra riêng.
- **Điều chỉnh cấn trừ** dùng số dương để chuyển tiền nộp trước của phiếu vào khoản thu gốc, dùng số âm để chuyển phần đã cấn trừ về tiền nộp trước. Thao tác này chỉ thay đổi công nợ và số dư của căn hộ.

BlueMoon giữ phiếu gốc và lưu ngày, lý do, tài khoản ghi sổ cùng số tiền thay đổi của từng lần xử lý. Chọn một dòng để xem lý do hoặc bấm **Xuất CSV** để tải lịch sử xử lý của phiếu.

### Nhập và đối chiếu sao kê

**Nếu đã xác nhận chuyển khoản của cư dân**, mở **Lịch sử thu** và ghi lại số phiếu trước khi nhập sao kê. Sau khi ghép, kiểm tra dòng sao kê trỏ đến đúng phiếu đó và công nợ chỉ giảm một lần.

#### Chuẩn bị CSV

Chỉ nhập các khoản tiền vào đã được ngân hàng xác nhận. Mỗi lần nhập tối đa 2.000 giao dịch. Giữ dòng tiêu đề, dùng ngày hạch toán theo `YYYY-MM-DD` và số tiền nguyên đồng. `reference` là mã giao dịch ngân hàng. `BM123` trong ví dụ là mã khoản thu trên bảng kê. Thay các giá trị minh họa bằng thông tin của giao dịch cần đối chiếu.

```csv
reference,date,amount,payer,description
DEMO-TRANSFER-01,2026-11-30,125000,Lê Hoài An,"BM123, phí điện"
```

| Giao diện | Cách nhập |
|---|---|
| Desktop | Mở **Công nợ & thu tiền → Sao kê ngân hàng → Nhập sao kê CSV**. Chọn tệp UTF-8 tối đa 5 MiB và xác nhận. |
| Web | Mở **Sao kê ngân hàng** (`/bank`), chọn tệp CSV UTF-8 hoặc dán vào **Nội dung CSV**. Kiểm tra nội dung, bấm **Nhập và đối chiếu** rồi xác nhận. Mỗi lần nhập tối đa 5 MiB và 2.000 giao dịch. Khi chia nhỏ, giữ dòng tiêu đề ở mỗi phần. |

#### Xử lý kết quả

| Tình huống | Kết quả và thao tác của kế toán |
|---|---|
| Đã có phiếu chuyển khoản, khớp mã giao dịch, ngày và số tiền | BlueMoon tự ghép với phiếu hợp lệ chưa ghép trong kỳ mở. Nội dung có thể thiếu mã `BM`. Nếu có, mã phải đúng khoản đã thu. |
| Cư dân đã được xác nhận, mã ngân hàng khác mã cư dân báo | Khi mã `BM` và số tiền khớp duy nhất, ngày hạch toán có thể lệch tối đa 3 ngày so với cả ngày cư dân báo và ngày trên phiếu. Kiểm tra hai mã và số phiếu rồi chọn **Ghép với phiếu đã thu**. |
| Cư dân đã báo, kế toán chưa xác nhận | Cần đúng ngày và số tiền. Hệ thống ưu tiên mã giao dịch, sau đó xét mã `BM`. Nếu có một kết quả duy nhất, kiểm tra gợi ý rồi chọn **Xác nhận đã nhận tiền** để tạo một phiếu chung cho báo chuyển khoản và dòng sao kê. |
| Chưa có phiếu hoặc báo chuyển khoản liên quan | Một mã `BM` hợp lệ và số tiền không vượt dư nợ có thể dẫn đến ghi thu tự động. Nếu còn chờ, chọn **Ghép khoản thu** trên desktop hoặc **Ghép khoản thu hoặc đóng góp** trên web. Tìm đúng căn, kỳ và khoản thu rồi kiểm tra số tiền trước khi xác nhận. |
| Đóng góp chuyển khoản | Nếu đã ghi đóng góp, sao kê nhập sau tự ghép khi trùng mã, ngày và số tiền. Nếu nhập sao kê trước, ghi nhận đóng góp rồi chọn **Ghép đóng góp**. |
| Nhập lại CSV | Dòng giống hệt được bỏ qua hoặc ghép với phiếu phù hợp nếu còn chờ. Nếu cùng mã nhưng ngày, số tiền, người chuyển hoặc nội dung khác lần nhập trước, kiểm tra lại bản gốc của ngân hàng. |

**Khi dòng vẫn hiện “Chờ xử lý”**, so lại mã giao dịch, mã `BM`, ngày hạch toán, số tiền, trạng thái kỳ và phiếu đã ghi. Đặc biệt, cùng mã giao dịch nhưng khác ngày có thể vẫn chờ. Quy tắc lệch 3 ngày ở trên chỉ dùng cho gợi ý ghép với phiếu đã xác nhận có mã khác. Nếu có nhiều kết quả hoặc thông tin mâu thuẫn, giữ nguyên dòng để xác minh. Không đổi mã hay tạo thêm phiếu để làm mất trạng thái chờ.

#### Kiểm tra trước khi chốt sổ

Bỏ bộ lọc giao dịch chờ để xem số phiếu hoặc số đóng góp đã ghép. Mở **Kiểm tra chênh lệch**, chọn tháng rồi kiểm tra cả danh sách ngoại lệ. Ví dụ, một dòng sao kê 125.000 đồng và một phiếu 125.000 đồng chưa ghép có thể cho chênh lệch bằng 0 dù vẫn cần đối chiếu.

### Sổ chi phí và báo cáo

Mở **Sổ chi phí** để ghi ngày chi, loại chi phí, nội dung và số tiền. Chọn **Từ ngày** và **Đến ngày** để xem các khoản chi và tổng tiền trong khoảng đó, tính cả hai ngày. Có thể bỏ trống một hoặc cả hai mốc. Nếu có người đã sửa khoản chi kể từ khi mở biểu mẫu, hãy mở lại khoản chi và đối chiếu **Lịch sử sửa** trước khi lưu.

**Báo cáo thu-chi** hiển thị số tiền thực nhận và số đã chi trong tháng, cùng công nợ và tỷ lệ thu hồi của kỳ tương ứng. Quản trị viên cũng có quyền xem báo cáo.

### Thông báo thu phí và nhắc nợ

Kế toán mở **Thu phí → Thông báo thu phí**. Ban quản trị mở **Thu phí → Thông báo & cảnh báo**. Thông báo kỳ thu ghi số còn phải nộp tại thời điểm gửi sau khi trừ tiền đã thanh toán và số dư kỳ trước đã cấn trừ. Ví dụ, căn có tổng phí 1.424.000 đồng và đã cấn 20.000 đồng nhận thông báo 1.404.000 đồng. Hộ đã thanh toán đủ không nằm trong danh sách gửi. Lịch sử giữ nguyên nội dung đã gửi. Mô phỏng email không gửi thư ra ngoài.

Chỉ Ban quản trị có thể vào **Cảnh báo khẩn cấp** để gửi đến tất cả tài khoản cư dân đang hoạt động. Cư dân đang mở app sẽ thấy cảnh báo và có thể xác nhận đã đọc. Đây là cảnh báo trong ứng dụng, không phải SMS hay thông báo đẩy khi tắt app.

1. Trong **Gửi thông báo**, chọn kỳ và loại thông báo. Trên web, đổi kỳ hoặc loại thông báo sẽ tự tải lại danh sách. Bấm **Tải danh sách**, chọn các căn cần nhận rồi xác nhận gửi. Gửi khi chưa chọn căn nào sẽ được nhắc; trước khi gửi BlueMoon hỏi lại loại thông báo, kỳ và số căn. Với **Thông báo kỳ thu**, chọn **Mô phỏng email** để ghi thêm kết quả mô phỏng theo địa chỉ email của tài khoản cư dân đang hoạt động. Kết quả hiển thị số căn thiếu địa chỉ nhận.
2. Mở **Lịch sử gửi** để kiểm tra căn hộ, kỳ, số tiền và thời điểm gửi trong ứng dụng. Mỗi căn nhận một thông báo phát hành cho mỗi kỳ và tối đa một nhắc nợ mỗi ngày cho kỳ đó.
3. Mở **Lịch sử email** và bấm **Làm mới** để xem địa chỉ nhận, thời điểm và kết quả. Trạng thái **Gửi giả lập** cho biết ứng dụng đã ghi lịch sử mà không gửi thư.
4. Trong **Lịch nhắc nợ**, bật nhắc định kỳ, chọn khoảng cách từ 1 đến 30 ngày rồi bấm **Lưu lịch nhắc**. BlueMoon kiểm tra lịch khi ứng dụng JavaFX hoặc máy chủ web đang chạy. Nếu cả hai đều tắt, hệ thống không gửi nhắc nợ trong thời gian đó.

## Cư dân

- Khi quên mật khẩu, chọn **Lấy lại mật khẩu** ở màn hình đăng nhập. Nhập CCCD/CMND và số điện thoại đã được Ban quản trị xác minh, sau đó nhập mã OTP và xác nhận mật khẩu mới. Nếu đang dùng [chế độ demo](../../README.md#khôi-phục-mật-khẩu-bằng-otp), nhập mã hiển thị trên biểu mẫu.
- **Thông tin hộ** có hai tab **Căn hộ** và **Nhân khẩu**. Tài khoản thành viên gắn với nhân khẩu chỉ thấy hồ sơ cá nhân của mình.
- Mở **Đóng góp** để xem lịch sử, tổng số tiền hộ đã đóng và xuất CSV. Các khoản đóng góp trước lần bàn giao gần nhất được giữ riêng cho hộ cũ.
- Trong **Phí & công nợ**, mở tab **Bảng kê phải thu** hoặc **Công nợ** để xem khoản cần nộp. Trong **Lịch sử nộp tiền**, chọn một phiếu để xem **Lịch sử xử lý**, xuất PDF hoặc in biên lai của căn mình.
- Trong **Lịch sử nộp tiền → Sao kê phí cả năm**, chọn năm rồi bấm **Lưu PDF chưa ký** để lưu bản đối chiếu. Để tải bản ký số, bấm **Mở trang tải PDF ký số** hoặc mở địa chỉ HTTPS do Ban quản trị cung cấp. Đăng nhập bằng tài khoản cư dân, nhập **Năm sao kê** và bấm **Tải PDF ký số**. Sao kê cộng tiền theo ngày thực nhận, ghi riêng các khoản hoàn hoặc hủy theo ngày hiệu lực và in tổng thực thu. Mở tệp bằng trình đọc PDF để xem chữ ký và chứng thư của đơn vị.
- Trên web BlueMoon, mở **Sao kê phí hằng năm**, nhập **Năm sao kê** và bấm **Xem sao kê**. Nếu có giao dịch, chọn **Tải sao kê PDF**. Máy chủ ký tệp khi đã cấu hình chứng thư. Nếu chưa có chứng thư, tên tệp có đuôi `-chua-ky.pdf`.
- Sau khi hệ thống ghi nhận phiếu thu, hộp thoại **Đã nhận tiền** hiển thị số tiền, khoản thu, kỳ và mã phiếu. Chọn **Tải biên lai PDF** để lưu tệp hoặc **Đã xem** để đóng. Desktop và trang web đang hiển thị kiểm tra thông báo mỗi 5 giây. Khi mở lại ứng dụng, mỗi tài khoản nhận các thông báo còn chờ của mình.
- Bấm biểu tượng chuông để mở **Thông báo thu phí** và xem lại thông báo kỳ thu, nhắc nợ và xác nhận thanh toán. Dùng mã `PT-…` để tìm và xuất lại biên lai trong **Lịch sử nộp tiền**.
- Mở **Phí & công nợ → Thanh toán**. Ở dòng còn nợ, mở **Thao tác → Chuyển khoản**. Bấm **Xem mã QR demo** để xem số tiền và mã đối chiếu. Khi thấy **DEMO: Không chuyển tiền thật**, chỉ dùng dữ liệu giả để thử gửi đối chiếu. Với tài khoản nhận đã cấu hình, nút **Xem mã QR** mở mã của khoản đang xem. Kiểm tra người nhận, số tài khoản và số tiền trước khi chuyển.
- Sau khi chuyển tiền, nhập tên người chuyển, ngày, số tiền và mã giao dịch do ngân hàng cấp rồi bấm **Gửi đối chiếu**. Mở **Phí & công nợ → Chuyển khoản** để theo dõi kết quả. Công nợ giảm sau khi kế toán xác nhận. Nếu giao dịch bị từ chối, xem lý do trước khi gửi lại.
- Mở **Yêu cầu của tôi** để gửi nội dung cần hỗ trợ và theo dõi trạng thái. Từ **Tổng quan**, bấm **Gửi yêu cầu mới** để mở biểu mẫu ngay.

## Tài khoản hộ và cộng đồng

- **Tài khoản hộ**: chủ hộ đã xác minh số nhận OTP chọn thành viên đang ở trong căn, nhập số riêng của thành viên và mật khẩu hiện tại của chủ hộ. Sau khi đối chiếu hồ sơ và xác minh số, quản trị viên có thể **Cấp lại mật khẩu** và giao riêng cho thành viên. Thành viên đăng nhập bằng số điện thoại rồi đổi mật khẩu. Khi có OTP, thành viên cũng có thể tự đặt mật khẩu qua chức năng khôi phục. Các tài khoản cùng xem phí của căn hộ, nhưng không xem yêu cầu hỗ trợ hoặc đăng ký khách của nhau.
- **Bàn giao**: quản trị viên chọn người nhận đã xác minh và xác nhận thu hồi quyền. Các phiên cũ hết hiệu lực; công nợ và số dư vẫn thuộc căn hộ. Phiếu thu trước bàn giao không chuyển cho chủ mới. Ghi nhận chuyển đi riêng tại **Nhân khẩu**.
- **Cộng đồng**: quản trị viên mở/đóng cuộc bỏ phiếu và duyệt khách. Mỗi căn một phiếu tham khảo. Đăng ký khách qua đêm chỉ là sổ nội bộ, không thay thế khai báo lưu trú. Người gửi yêu cầu bảo trì có thể đánh giá một lần sau khi yêu cầu được giải quyết.

## Thẻ, nhà thầu và lãi chậm nộp

- **Thẻ & nhà thầu**: quản trị viên ghi nhận việc cấp, tạm khóa, mở lại, báo mất hoặc trả thẻ. Đây là sổ theo dõi, không điều khiển cửa hoặc khóa thẻ khi có nợ. Kế toán liên kết khoản chi với nhà thầu khi kỳ còn mở. Hai vai trò đều xem được tổng theo tháng.
- **Lãi chậm nộp** mặc định tắt. Khi có văn bản phê duyệt, quản trị viên chọn phí dịch vụ, thời gian ân hạn, lãi suất năm và ngày hiệu lực. Kế toán kiểm tra dự tính rồi xác nhận ghi lãi vào kỳ hiện tại còn mở hoặc miễn kèm lý do. Nếu văn bản cho phép, quản trị viên đánh dấu **Tự ghi lãi khi phát hành kỳ hiện tại**. Khi đó kế toán cần miễn các khoản ngoại lệ trước khi phát hành. Hệ thống chỉ tự ghi trong tháng hiện tại, từ ngày phát hành đến hạn nộp, nếu mã căn và tên hộ vẫn khớp. Lãi đơn bằng dư gốc nhân lãi suất năm theo phần trăm nhân số ngày tính lãi rồi chia 36.500, làm tròn đến đồng. Mỗi khoản gốc chỉ có một quyết định, không tính lãi trên lãi.
- **Kỳ thu**: chốt sổ để ngăn sửa số liệu của kỳ; nếu cần điều chỉnh, dùng thao tác mở lại theo quyền và kiểm tra lịch sử. **Sao kê ngân hàng** cho phép đối chiếu khoản đóng góp chuyển khoản riêng với thu phí.

## In, xuất và xem số liệu

- Trong **Bảng kê phải thu**, mở nút **••• → In thông báo** ở dòng cần in để lấy bảng kê của một căn hộ. Để in toàn bộ, chọn kỳ, bấm **In thông báo cả kỳ** rồi dùng Ctrl+P để lưu PDF. Nút **Xuất CSV** tải tất cả các dòng khớp với bộ lọc theo thứ tự đang chọn.
- Trong **Lịch sử thu**, đánh dấu từ 1 đến 128 phiếu rồi chọn **Tải biên lai đã chọn (PDF)**.
- Trên web, cư dân mở **Phí & công nợ → Chuyển khoản**, chọn khoản còn nợ rồi bấm **Xem hướng dẫn chuyển khoản**. Mỗi khoản có một mã `BM` riêng. Mã mẫu có cảnh báo **DEMO: Không chuyển tiền thật**. Giao dịch gộp nhiều mã cần kế toán đối chiếu thủ công.
- Kế toán mở **Sổ chi phí → Lịch sử sửa** để xem nội dung trước và sau mỗi lần sửa, người sửa và thời điểm. Lịch sử bắt đầu từ khi nâng cấp.
- Để tra cứu tháng cũ trong JavaFX, nhập tháng theo dạng `2026-10` rồi chọn **Xem báo cáo**. Trang **Công nợ theo căn** trong Excel tháng ghi số phải thu, đã thu hồi và còn nợ của kỳ theo mã căn.
- Trong **Báo cáo thu-chi**, chọn tháng rồi bấm **Xuất Excel tháng** để lưu `.xlsx` hoặc **Xuất PDF tháng** để lưu `.pdf`. Mục **Xuất PDF năm** lấy cả 12 tháng của năm đang chọn. Nếu máy đã cấu hình chứng thư ký báo cáo, mở mục chữ ký trong trình đọc PDF để kiểm tra chứng thư và tính toàn vẹn. Khi chưa cấu hình, PDF ghi rõ trạng thái chưa ký.
- Trên web, đăng nhập bằng tài khoản quản trị hoặc kế toán, mở **Báo cáo thu–chi**, chọn **Tháng báo cáo** rồi bấm **Xem báo cáo**. Xem tiền thu, chi phí và chênh lệch ở **Dòng tiền trong tháng**, tỷ lệ thu ở **Công nợ của kỳ thu** và từng khoản ở **Chi tiết**. Chọn **Tải PDF**, **Tải Excel (XLSX)** hoặc **Tải báo cáo PDF cả năm** để lưu tệp.
- Xuất xong thì kiểm tra lại tổng tiền và nội dung.
- Đóng góp tự nguyện không làm giảm công nợ bắt buộc. Số dư nộp trước chỉ được xét khi phát hành kỳ sau.

Thao tác báo lỗi thì đọc nội dung trên màn hình, rồi kiểm tra quyền tài khoản, dữ liệu bắt buộc và trạng thái kỳ thu. Quy tắc tính tiền chi tiết nằm trong [hướng dẫn nghiệp vụ](../guides/NGHIEP_VU.md).
