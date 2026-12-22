# Hướng dẫn nghiệp vụ BlueMoon

Tài liệu mô tả luồng quản lý thu phí và các quy tắc đang áp dụng. Yêu cầu chưa được code đáp ứng ghi riêng để làm căn cứ sửa và kiểm thử lại.

## Vai trò và quyền hạn

| Thao tác | Ban quản trị (`ADMIN`) | Kế toán (`ACCOUNTANT`) |
|---|---|---|
| Xem tổng quan, hồ sơ căn hộ và nhân khẩu | Có | Có |
| Thêm/sửa căn hộ, nhân khẩu | Có | Không |
| Xem danh mục khoản thu và quản lý loại phí, đơn giá, trạng thái áp dụng | Có | Có |
| Phát hành kỳ thu | Không | Có |
| Xem bảng kê, công nợ, in thông báo và lịch sử thu | Có | Có |
| Ghi nhận thanh toán cho khoản phải thu | Không | Có |
| Xem sổ đóng góp và tổng quỹ | Có | Có |
| Tạo đợt đóng góp tự nguyện và ghi nhận tiền đóng góp | Không | Có |
| Quản lý phương tiện và yêu cầu cư dân | Có | Không |
| Nhập, sửa, xóa hóa đơn tiện ích trước khi phát hành kỳ | Không | Có |
| Ghi nhận biến động cư trú | Có | Không |
| Tra cứu biến động cư trú | Có | Có |
| Cấu hình lãi chậm nộp | Có | Không |
| Duyệt ghi lãi hoặc miễn lãi có lý do | Không | Có |
| Ghi chi, sửa và xem lịch sử chỉnh sửa | Không | Có |
| Chốt tháng hoặc cả năm đủ 12 kỳ | Không | Có |
| Mở lại kỳ có lý do | Có | Không |
| Xem danh sách và tạo tài khoản | Có | Không |
| Tự đổi mật khẩu | Có | Có |

Tầng nghiệp vụ kiểm tra quyền và hiệu lực của phiên đăng nhập. Quản trị viên có thể khóa, mở khóa hoặc đổi vai trò của tài khoản khác sau khi nhập lại mật khẩu. Chuyển sang vai trò cư dân cần chọn căn hộ đang hoạt động. Đổi vai trò thu hồi xác minh số nhận OTP trước đó. Khóa thủ công có hiệu lực đến khi quản trị viên mở lại. Tài khoản bị khóa tạm thời sau 5 lần nhập sai tự mở lại sau 5 phút, hoặc có thể được quản trị viên mở khóa sớm.

## Thông tin quản lý

| Nhóm | Trường và quy tắc chính |
|---|---|
| Căn hộ/hộ | Mã căn gồm một chữ cái và 3-4 chữ số, như A101 hoặc P1002; tầng lấy từ phần số trước hai chữ số cuối, trong khoảng 1-30. Mã căn và mã hộ khẩu duy nhất, mã hộ có dạng `HK-...`. Diện tích dương, tối đa hai chữ số thập phân; ngày nhận nhà không ở tương lai. Có tình trạng đang ở/trống/cho thuê và cờ tính phí cho các kỳ mới. |
| Nhân khẩu | Họ tên 2-50 ký tự chữ và khoảng trắng; ngày sinh trước hôm nay; ngày chuyển đến không trước ngày sinh và không ở tương lai. Người từ 14 tuổi cần CCCD/CMND 9 hoặc 12 chữ số. Số giấy tờ duy nhất trong danh sách nhân khẩu hiện hành. Nhân khẩu đầu tiên là chủ hộ. Khi đổi chủ hộ cùng căn hộ, chủ hộ cũ chuyển sang quan hệ Khác sau khi xác nhận. Khi chủ hộ chuyển đi, chọn người thay nếu còn nhân khẩu. Ngày chuyển đi từ ngày chuyển đến đến hôm nay và hồ sơ cũ giữ nguyên quan hệ cùng lịch sử cư trú. |
| Phương tiện | Lưu căn hộ, loại xe, biển số, ngày bắt đầu và ngày ngừng. Một biển số chỉ được đăng ký lại từ ngày ngừng của lần trước. Giữ lịch sử để phát hành đúng kỳ kể cả khi lập kỳ muộn. |
| Hóa đơn tiện ích | Một hóa đơn cho mỗi căn/kỳ/loại điện, nước hoặc internet. Số tiền nguyên VND dương, tối đa 13 chữ số; có nhà cung cấp và mã đối chiếu tùy chọn. Trước khi phát hành thì sửa/xóa được; phát hành rồi thì bị chặn. |
| Yêu cầu cư dân | Căn hộ, người báo, phân loại, tiêu đề, mô tả, trạng thái và ghi chú xử lý. Yêu cầu mới ở trạng thái Tiếp nhận; bản ghi lưu thời điểm tạo và lần cập nhật gần nhất. Chưa có bảng lưu riêng từng lần chuyển trạng thái. |
| Khoản thu | Mã duy nhất, tên, bắt buộc/tự nguyện, cách tính và trạng thái áp dụng. Khoản bắt buộc có lịch sử đơn giá không âm kèm ngày hiệu lực, không trùng ngày bắt đầu trong cùng loại phí. Đơn giá 0 được phép và tạo khoản 0 đồng ở kỳ phát hành sau. Khoản tự nguyện không có đơn giá bắt buộc. |
| Kỳ thu | Tháng/năm duy nhất; ngày phát hành thuộc tháng của kỳ; hạn nộp cùng ngày hoặc sau ngày phát hành. |
| Bảng kê | Lưu mã căn, tên hộ, cách tính, số lượng tính phí, đơn giá và số tiền tại thời điểm phát hành. Số đã thanh toán thay đổi khi thu tiền hoặc cấn trừ. |
| Công nợ | Tổng hợp khoản phải thu, đã cấn trừ và còn nợ theo hộ trong kỳ; lọc được theo trạng thái và khoảng tầng. Diện tích, nhân khẩu và số dư nộp trước hiện ở đây là dữ liệu hiện tại, không phải snapshot lịch sử. |
| Giao dịch | Người nộp 1-50 ký tự, ngày thu không ở tương lai, số tiền nguyên VND dương, hình thức tiền mặt/chuyển khoản, mã giao dịch bắt buộc tối đa 120 ký tự, ghi chú tối đa 500 ký tự và người ghi nhận. |
| Đóng góp | Mỗi đợt có mã, tên, ngày bắt đầu và kết thúc (tính cả hai ngày). Phiếu thu chỉ ghi số tiền nguyên VND dương, cho căn hộ đang hoạt động, với ngày thực nhận trong đợt và không ở tương lai. Hộ không đóng thì không có phiếu; không tạo khoản phải thu. |
| CSV | Xuất các dòng đang hiện trên bảng. Tệp UTF-8 có BOM và dòng `sep=,` để Excel mở đúng; số tiền để dạng số, không kèm ký hiệu tiền. Ghi đè thì có xác nhận trước. |
| Tài khoản | Tên tài khoản nội bộ 3-64 ký tự, tên hiển thị 2-120 ký tự. Tài khoản mới cần email hoặc số điện thoại duy nhất để đăng nhập. Email chuẩn hóa chữ thường, số điện thoại Việt Nam chuẩn hóa về dạng 10 số. Mật khẩu ít nhất 8 ký tự, tối đa 72 byte UTF-8 và được băm bằng BCrypt. Đổi mật khẩu yêu cầu mật khẩu hiện tại và mật khẩu mới khác mật khẩu cũ. Cấp lại mật khẩu yêu cầu quản trị viên xác minh danh tính người dùng, nhập lại mật khẩu quản trị và xác nhận mật khẩu mới cho tài khoản khác đang hoạt động. |

Người liên hệ được quản lý trong hồ sơ căn hộ (`apartments.household_name`). Chủ hộ là nhân khẩu có quan hệ `HEAD`. Đổi chủ hộ trong hồ sơ cư dân giữ nguyên tên và số điện thoại liên hệ. Bảng kê, công nợ và lịch sử thu dùng mã căn và tên người liên hệ đã lưu khi phát hành, hoặc dùng hồ sơ hiện tại với chứng từ cũ chưa có thông tin này.

## Tính phí

### Công thức

| Cách tính | Số tiền |
|---|---|
| Theo diện tích (`PER_M2`) | Diện tích × đơn giá |
| Theo nhân khẩu (`PER_RESIDENT`) | Số nhân khẩu chưa chuyển đi tại lần phát hành × đơn giá |
| Theo xe máy/ô tô (`PER_MOTORCYCLE`, `PER_CAR`) | Tổng số ngày gửi của từng xe cùng loại trong căn × đơn giá tháng cho một xe ÷ số ngày lịch của tháng thu. Tính ngày bắt đầu, loại trừ ngày ngừng. |
| Theo căn (`FIXED`) | Đơn giá cố định |
| Theo hóa đơn (`EXTERNAL_BILL`) | Số tiền nhập trên hóa đơn nhà cung cấp của căn/kỳ |
| Tự nguyện (`VOLUNTARY`) | Ghi số thực nhận, không phát hành công nợ |

Phí định kỳ làm tròn đến đồng bằng `HALF_UP`. Phí theo số người hoặc số xe bằng 0 khi số lượng bằng 0. Bảng kê giữ dòng 0 đồng với trạng thái Không phát sinh để đối chiếu cách tính. Các dòng này không được tính vào số khoản đã thu hoặc còn nợ. Biến động thường trú, tạm trú và tạm vắng hiện chỉ lưu lịch sử.

Lúc phát hành, code lấy các căn có `active=TRUE` và các khoản thu có `active=TRUE`, `required=TRUE`. Cờ này độc lập với tình trạng căn hộ trống/đang ở/cho thuê. Hóa đơn tiện ích đã nhập cho tháng đó vẫn vào kỳ, kể cả khi các khoản phí định kỳ khác bị tắt.

### Phí xe theo ngày đăng ký (PB-029)

Với mỗi lần đăng ký, chỉ tính các ngày thuộc tháng thu. Nếu chưa có ngày ngừng, tính đến hết tháng. Một xe ngừng rồi đăng ký lại chỉ tính các ngày có đăng ký. Xe chuyển căn trong tháng tính riêng cho từng căn. Cộng số ngày của các xe cùng loại trong một căn trước khi nhân đơn giá tháng, chia số ngày lịch của tháng và làm tròn một lần đến đồng.

Ví dụ tháng 4 có một xe máy gửi đủ tháng và một xe bắt đầu ngày 30/04. Tổng cộng 31 ngày gửi, tiền phí là `31 × 70.000 ÷ 30 = 72.333 đồng`. Một ô tô ngừng từ ngày 09/04 rồi đăng ký lại ngày 20/04 có 8 + 11 = 19 ngày gửi, tiền phí là `19 × 1.200.000 ÷ 30 = 760.000 đồng`.

Phát hành bổ sung dùng cùng công thức. Đổi ngày đăng ký làm thay đổi số ngày tính phí thì kế toán phải xem trước lại. Bảng kê cũ giữ nguyên số tiền và cách tính tại lúc phát hành.

### Ngày chốt đơn giá (R-03)

Yêu cầu nghiệp vụ: **lấy đơn giá có hiệu lực tại ngày 01 của tháng kỳ thu**, chọn bản ghi có ngày hiệu lực gần nhất nhưng không sau ngày đầu kỳ.

Bản xem trước, phát hành lần đầu và phát hành bổ sung dùng chung mốc chọn giá trong `AppRepository.draft()`. Ví dụ phí dịch vụ 10.000 đồng/m² từ 01/01/2026, tăng lên 12.000 đồng/m² từ 15/10/2026, phát hành kỳ 10 vào 20/10:

| Trường hợp A101, 48 m² | Phí dịch vụ |
|---|---:|
| Theo yêu cầu ngày đầu kỳ | 480.000 đồng |
| Nếu lấy theo ngày phát hành | 576.000 đồng |

Truy vấn hiện dùng ngày đầu kỳ. Case MySQL ngày 25/11 đã kiểm tra ngày phát hành sau ngày đổi giá; bộ dữ liệu không có thay đổi giá giữa tháng thì không phát hiện được chỗ lệch này.

### Phí dịch vụ và quản lý khi hộ chuyển đến giữa tháng (RAW-011 / PB-009 / NFR-004)

Khi đã xác nhận ngày bắt đầu ở, nhập **Ngày hộ thực tế chuyển đến** trong hồ sơ căn hộ. Với phí dịch vụ (`SERVICE`) và phí quản lý (`MANAGEMENT`) tính theo m², tiền của tháng chuyển đến bằng `diện tích × đơn giá đầu kỳ × số ngày ở / số ngày trong tháng`. Tính cả ngày chuyển đến và làm tròn từng khoản một lần đến đồng (`HALF_UP`). Các khoản khác giữ nguyên cách tính.

Ví dụ, hộ A110 diện tích 50 m² chuyển đến ngày 10/12, ở 22/31 ngày. Phí dịch vụ với đơn giá 10.000 đồng/m² là 354.839 đồng. Phí quản lý với đơn giá 7.000 đồng/m² là 248.387 đồng.

Nếu để trống ngày chuyển đến hoặc hộ đã ở từ đầu tháng, hệ thống tính đủ tháng. Hộ có ngày chuyển đến sau tháng thu được loại khỏi kỳ đó. Hệ thống không suy ra ngày chuyển đến từ ngày nhận nhà, đăng ký nhân khẩu hay tạm trú.

Khi phát hành bổ sung, BlueMoon chỉ chọn căn đang hoạt động có ngày chuyển đến trong tháng và chưa có khoản nào trong kỳ. Các khoản đã phát hành cho căn khác giữ nguyên. Kế toán xem số khoản và tổng trước bù trừ rồi xác nhận. Hệ thống yêu cầu xem lại nếu dữ liệu tính phí thay đổi. Kỳ đã quá hạn nộp không nhận phát hành bổ sung; ngày tính theo giờ Việt Nam.

### Dữ liệu giữ lại sau phát hành

Cách tính, số lượng, đơn giá, số tiền, mã căn và tên hộ của từng khoản giữ nguyên sau khi phát hành. `quantity_snapshot` lưu số lượng đã dùng để tính khoản đó (diện tích đầy đủ nếu tính theo m²). Với phí dịch vụ và phí quản lý tính theo ngày, bảng kê lưu thêm ngày hộ chuyển đến đã dùng lúc phát hành để hiển thị tỷ lệ ngày trên bảng kê và giấy báo; sửa hồ sơ căn hộ không đổi kỳ đã phát hành. Với kỳ phát hành trước khi hệ thống lưu mã căn và tên hộ, chứng từ in lại dùng hồ sơ hiện tại vì dữ liệu tại lúc phát hành không còn sẵn.

## Thu tiền, công nợ và nộp dư

1. Đăng nhập bằng tài khoản kế toán, chọn một khoản còn nợ trong Bảng kê phải thu.
2. Nhập người nộp, ngày thu, số tiền nhận, hình thức và thông tin đối chiếu.
3. Số cấn vào khoản thu bằng `min(số tiền nhận, số còn nợ)`. Khi nhập số tiền vượt dư nợ, kế toán xác nhận số tiền cấn và số dư nộp trước trước khi lưu. Nếu dư nợ đã thay đổi, mở lại phiếu để kiểm tra số mới.
4. Một khoản thu nhiều lần được. Khoản đã đủ tiền không nhận thêm phiếu; chưa có màn hình nộp trước độc lập.
5. Số đã thanh toán của khoản gồm phần cấn từ phiếu thu và phần cấn từ số dư. Khoản có số tiền dương có trạng thái Chưa thu, Thu một phần hoặc Đã thanh toán. Khoản 0 đồng hiển thị Không phát sinh.
6. Số dư tự động được dùng khi phát hành kỳ có tháng/năm sau kỳ nguồn của phiếu thu. Thứ tự xử lý theo danh sách khoản và bản ghi số dư; số dư phát sinh sau không phân bổ ngược vào kỳ đã phát hành.
7. Trên màn hình công nợ, số dư nộp trước là số còn lại của hộ tại thời điểm xem, kể cả khi đang chọn kỳ cũ. Cột Đã thanh toán là số cấn vào kỳ đang chọn, không phải toàn bộ tiền mặt/chuyển khoản đã nhận.
8. Phiếu thu lưu ngày thu do người dùng chọn; `paid_at` ghi ở đầu ngày. Đừng lấy giờ 00:00 đó làm bằng chứng về giờ nhận tiền thực tế.

Ví dụ A102 có phí dịch vụ 525.000 đồng, kế toán nhận 600.000 đồng: cấn 525.000 đồng, lưu dư 75.000 đồng. Phần dư không tự thanh toán khoản phí quản lý cùng kỳ; nó được dùng khi phát hành kỳ sau theo điều kiện trên.

**Chống ghi trùng (R-02)**. Mỗi phiếu thu phí cần mã giao dịch. Với chuyển khoản, kế toán dùng mã ngân hàng để đối chiếu. Khi thử lại, giữ nguyên mã. MySQL có khóa duy nhất riêng cho phiếu thu, đóng góp chuyển khoản và giao dịch sao kê sau khi chuẩn hóa mã. Ứng dụng còn kiểm tra trùng giữa phiếu thu và đóng góp. Hai mã khác nhau vẫn có thể được ghi thành hai giao dịch.

### Đối soát sao kê ngân hàng

Mã giao dịch ngân hàng nhận diện một lần chuyển tiền. Mã `BM` nhận diện khoản phải thu. Một khoản có thể được thanh toán nhiều lần, nên chỉ trùng `BM` chưa đủ để kết luận hai giao dịch là một.

1. **Dòng đã nhập.** Hệ thống so ngày, số tiền, người chuyển và nội dung với dữ liệu lưu theo mã giao dịch. Nếu có khác biệt, toàn bộ lần nhập bị hủy. Nếu giống nhau, dòng đang chờ có thể được ghép lại với phiếu hiện có.
2. **Đã có phiếu cùng mã.** Tự ghép khi phiếu chuyển khoản chưa hủy, chưa liên kết với dòng khác, khớp số tiền và ngày hạch toán, kỳ còn mở. Nếu có báo chuyển khoản liên quan, ngày báo cũng phải khớp. Mã `BM` có thể vắng mặt nhưng không được mâu thuẫn. Cùng mã nhưng khác ngày không thuộc quy tắc gợi ý lệch ngày ở bước 3.
3. **Đã xác nhận bằng mã khác.** Dùng mã `BM` và số tiền để tìm phiếu. Ngày hạch toán phải nằm trong khoảng ±3 ngày của cả ngày báo và ngày thu. Hệ thống chỉ gợi ý khi một dòng khớp duy nhất một báo chuyển khoản và ngược lại. Kế toán duyệt liên kết, giữ nguyên số phiếu và dư nợ.
4. **Báo chuyển khoản đang chờ.** Ưu tiên mã giao dịch, sau đó xét mã `BM`. Ngày và số tiền phải trùng. Khi kế toán xác nhận gợi ý duy nhất, hệ thống ghi một phiếu và liên kết cả hai bản ghi.
5. **Chưa có chứng từ liên quan.** Dòng có một mã `BM` hợp lệ và số tiền không vượt dư nợ có thể được ghi thu tự động. Đóng góp có sổ riêng và được ghép theo mã, ngày, số tiền.

Chênh lệch tháng bằng tổng tiền vào trên sao kê đã nhập trừ tổng chuyển khoản đã ghi nhận. Kiểm tra thêm từng ngoại lệ vì hai khoản chưa ghép có thể bù nhau về số tiền. Xem [thao tác trên desktop và web](../user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê).

### Lãi chậm nộp phí dịch vụ

Mặc định không tính lãi. Ban quản trị phải nhập văn bản phê duyệt, ngày áp dụng, số ngày ân hạn và lãi suất năm cho phí `SERVICE` tính theo m². Số ngày tính lãi bắt đầu từ ngày sau hạn nộp cộng thời gian ân hạn, sớm nhất là ngày áp dụng. Lãi đơn bằng `dư nợ gốc × lãi suất năm (%) × số ngày / 36.500`, làm tròn đến đồng. Ví dụ dư nợ 750.000 đồng, lãi suất 3,65% và 10 ngày tính lãi cho kết quả 750 đồng.

Kế toán có thể duyệt từng khoản hoặc miễn kèm lý do. Khi quản trị viên bật riêng tùy chọn tự ghi, quá trình phát hành kỳ tháng hiện tại trong hạn sẽ tính trên số dư sau khi giao dịch thu đang xử lý hoàn tất. Khoản lãi chỉ ghi vào kỳ mở của cùng căn và hộ có phí dịch vụ tương ứng. Mỗi khoản gốc chỉ có một quyết định. Nếu phát hành lỗi, hệ thống hủy cả kỳ mới và các khoản lãi vừa tạo.

## Thông báo và nhắc nợ

- Thông báo kỳ thu dùng số phải thu tại kỳ đã phát hành và được gửi một lần cho mỗi căn trong kỳ.
- Nhắc nợ chỉ áp dụng cho dư nợ dương kể từ ngày sau hạn nộp, theo giờ Việt Nam. Dư nợ đã trừ các khoản thanh toán và cấn trừ số dư. Hệ thống lưu số tiền tại lúc gửi.
- Gửi tay và gửi theo lịch dùng chung quy tắc một lần mỗi ngày cho mỗi căn và kỳ. Lịch từ 1 đến 30 ngày tính từ lần chạy gần nhất. Khi mở BlueMoon sau ngày dự kiến, hệ thống xét gửi cho các khoản còn quá hạn tại thời điểm đó.

## Quy trình sử dụng

1. Mở ứng dụng. Chưa có tài khoản thì tạo quản trị đầu tiên, có rồi thì đăng nhập.
2. Ban quản trị thêm căn hộ, cư dân và phương tiện cần quản lý.
3. Ban quản trị hoặc kế toán tạo khoản thu, chọn cách tính và đặt đơn giá kèm ngày hiệu lực. Không có khoản thu hay mức giá khởi tạo sẵn.
4. Kế toán nhập hóa đơn tiện ích của tháng nếu có, rồi phát hành kỳ với hạn nộp phù hợp.
5. Kế toán kiểm tra bảng kê và công thức trước khi gửi thông báo hoặc thu tiền.
6. Kế toán ghi nhận tiền nộp cho từng khoản.
7. Đối chiếu công nợ, lịch sử thu và số dư. Số dư được xét cấn khi phát hành kỳ sau.

Các bước và số liệu kiểm tra cụ thể nằm trong [hướng dẫn QA](../qa/QA.md).

## Phần mở rộng

- **Phương tiện:** ban quản trị đăng ký hoặc ngừng đăng ký xe. Ban quản trị hoặc kế toán bật loại phí xe và đặt đơn giá trước khi đưa vào kỳ mới; không có mức khởi tạo sẵn.
- **Tiện ích:** kế toán nhập hóa đơn trước khi phát hành. Mỗi căn/kỳ/loại dịch vụ có một hóa đơn; lưu lại cùng bộ khóa sẽ cập nhật số tiền thay vì tạo bản ghi thứ hai.
- **Yêu cầu cư dân:** admin tiếp nhận, phân loại, cập nhật trạng thái và ghi chú; vẫn tra cứu được bản ghi đã hoàn tất.
- **Biến động cư trú:** admin ghi người, trạng thái, khoảng ngày và lý do; chưa tác động tới công thức phí nhân khẩu.
- Kế toán tạo, dừng hoặc mở lại **đợt đóng góp** và ghi nhận tiền trong thời hạn của đợt. Ban quản trị xem và xuất sổ theo quỹ. Cư dân xem tổng và xuất CSV của hộ từ sau lần bàn giao gần nhất. Đóng góp không cộng vào công nợ bắt buộc.
- **CSV:** xuất bảng kê, lịch sử thu, tiện ích hoặc đóng góp, giữ nguyên dữ liệu sau lọc. Mở bằng Excel hay trình đọc CSV thì kiểm tra lại mã hóa và nội dung.

## Điều kiện chấp nhận

| Nhóm | Điều kiện cần kiểm tra |
|---|---|
| Hồ sơ | Mã duy nhất, dữ liệu hợp lệ; mỗi hộ có cư dân thì đúng một chủ hộ; thay chủ hộ có xác nhận. |
| Phát hành | Mỗi tháng một kỳ; đúng khoản và đúng công thức; thiếu giá thì rollback; ngày chọn giá theo đầu kỳ. |
| Chứng từ | Số tiền và thông tin hộ đúng với thời điểm cần đối soát; cần sửa hoặc chốt chính sách R-04, R-05. Kiểm tra bản in thật. |
| Thu tiền | Đúng số nhận/cấn/dư, có lịch sử; mã giao dịch đã tồn tại bị từ chối. |
| Quyền và tài khoản | Service từ chối thao tác sai vai trò; khóa sau 5 lần sai, mở lại sau 5 phút; mật khẩu mới đúng quy tắc. |
| Nâng cấp và giao diện | Bootstrap không phụ thuộc dữ liệu mẫu trên database mới hay cũ; giao diện có phản hồi khi database chậm (R-06). |

Danh sách mã vấn đề, trạng thái và phạm vi kiểm thử theo dõi tại [Đối chiếu Sprint 1](../qa/SPRINT1_COVERAGE_REVIEW.md) và [Biên bản kiểm thử](../qa/QA_TEST_REPORT.md).
