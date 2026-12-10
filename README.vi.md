[English](README.md) | **Tiếng Việt**

<img src="docs/icon.png" width="96" alt="Biểu tượng Daybound">

# Daybound — đếm ngược ngày quan trọng cho Android

Daybound giúp bạn theo dõi những ngày đáng nhớ: sinh nhật, ngày lương, chuyến đi, lễ Tết, hạn thanh toán. Mỗi sự kiện có màu, biểu tượng và họa tiết riêng, hiện ngay trên màn hình chính bằng widget đủ mọi cỡ.

Chạy trên mọi điện thoại và máy tính bảng **Android 8.0 trở lên**. Không cần tài khoản, không quảng cáo, không cần mạng, dữ liệu nằm trên máy của bạn. File cài chỉ khoảng 0,5 MB, máy RAM 2 GB vẫn chạy mượt.

| Widget ngoài màn hình chính | Danh sách sự kiện | Chỉnh sửa sự kiện | Cài đặt |
| :---: | :---: | :---: | :---: |
| ![Widget danh sách trên màn hình chính](docs/screenshots/1-widget.jpg) | ![Danh sách sự kiện](docs/screenshots/2-danh-sach.jpg) | ![Chỉnh sửa sự kiện, xem trước widget](docs/screenshots/3-chinh-sua.jpg) | ![Cài đặt giao diện](docs/screenshots/4-cai-dat.jpg) |

## Tải và cài đặt

1. Mở trang [bản mới nhất](../../releases/latest) trên điện thoại.
2. Ở mục **Assets**, bấm tệp `.apk` để tải về. Hai mục "Source code" là mã nguồn, không dùng để cài.
3. Mở tệp vừa tải. Nếu Android hỏi, cho phép cài ứng dụng từ nguồn này.
4. Bản mới cài đè lên bản cũ, giữ nguyên sự kiện và widget.

## Thêm widget ra màn hình chính

1. Nhấn giữ vào chỗ trống trên màn hình chính → **Tiện ích / Widget** → **Daybound**.
2. Chọn cỡ widget (từ 2×1 đến 4×4) rồi kéo ra màn hình.
3. Chọn sự kiện và bố cục: một thẻ, nổi bật, chia đôi, lưới, danh sách, vòng tiến độ hoặc tối giản. Chế độ **Tự động** tự chọn theo kích thước.
4. Kéo giãn widget để hiện nhiều hoặc ít sự kiện hơn. Chạm vào từng ô để mở đúng sự kiện.

## Tính năng

| Tính năng | Ở đâu trong app |
| --- | --- |
| Đếm theo ngày, tuần, tháng, năm hoặc giờ, phút, giây | Chỉnh sửa → Định dạng |
| Lặp lại theo giờ, ngày, tuần, tháng, năm, mỗi N lần | Chỉnh sửa → Lặp lại |
| Nhiều mốc ngày trong một sự kiện | Chỉnh sửa → Nhiều mốc ngày |
| 13 bảng màu, 9 kiểu gradient (chéo, dọc, ngang, toả tròn, màu đơn, ba màu, lưới màu, cực quang, xoay vòng), phối màu tự động, màu chữ, mã RGB/HEX | Chỉnh sửa → Màu |
| Biểu tượng có sẵn hoặc **ảnh của bạn**, ảnh nền, 18 kiểu họa tiết (có Tết, Giáng sinh, sinh nhật, Trung thu) | Chỉnh sửa → Biểu tượng, Khung ảnh, Họa tiết |
| Giao diện app Đen OLED, Xám hoặc Kính mờ, 6 màu nhấn, chỉnh độ mờ kính, xem trước trước khi chọn | Cài đặt → Giao diện |
| 14 biểu tượng ứng dụng, chọn trong lưới xem trước, có Tem và Nhật thực | Cài đặt → Biểu tượng ứng dụng |
| Tiếng Việt, English hoặc theo ngôn ngữ máy | Cài đặt → Ngôn ngữ |
| Nền widget theo màu sự kiện, đen, xám, sáng, theo hệ thống, kính mờ (3 kiểu kính) hoặc màu tự chọn; chỉnh độ đậm, viền, 5 phông số cho từng widget | Cài đặt widget |
| Nhắc khi đến hạn và nhắc trước nhiều mốc | Chỉnh sửa → Bật thông báo, Nhắc trước |
| Bỏ qua thứ trong tuần hoặc ngày nghỉ khỏi số ngày đếm | Chỉnh sửa → Điều chỉnh bộ đếm |
| Sau khi đến hạn: đếm tiếp, giữ 0, ẩn hoặc lưu trữ | Chỉnh sửa → Sau khi đến hạn |
| Nhập sự kiện từ lịch Android, file hoặc ảnh QR | Nút ＋ → Nhập sự kiện |
| Sao lưu và khôi phục toàn bộ (kèm ảnh), chia sẻ một sự kiện | Cài đặt → Nhập và sao lưu |
| Tìm kiếm, sắp xếp, nhân bản, lưu trữ sự kiện | Màn hình chính và menu ••• |

## Cách đếm ngày

- Sự kiện cả ngày tính theo ngày lịch ở múi giờ của máy. Từ 07/12 đến 10/12 là 3 ngày.
- Lặp tháng giữ ngày gốc: 31/01 → 28/02 → 31/03. Sự kiện 29/02 về ngày cuối tháng ở năm không nhuận.
- Widget tự cập nhật theo lịch của hệ thống, không cần mở app.

## Quyền ứng dụng

- **Thông báo:** chỉ hỏi khi bạn bật nhắc nhở cho một sự kiện.
- **Báo thức chính xác:** tùy chọn, giúp nhắc đúng giờ hơn. Chế độ tiết kiệm pin của máy vẫn có thể làm nhắc trễ một chút.
- **Lịch:** chỉ hỏi khi bạn nhập sự kiện từ lịch. App chỉ đọc, không sửa lịch của bạn.
- Ảnh và file sao lưu được chọn qua trình chọn tệp của Android. App không cần quyền Internet.

## Có gì mới

| Bản | Thay đổi |
| --- | --- |
| 0.1.3 | Làm lại Bộ Bình minh: vòng sáng với số đếm ở giữa trên nền đen ánh xanh, nằm trọn trong mọi widget, thẻ và ảnh chia sẻ. Trang chủ Bình minh gọn hơn: thẻ đầu thấp hơn, mục Sắp tới thành các dòng. Widget danh sách có vòng nhỏ mỗi dòng và đường chân trời phát sáng. |
| 0.1.2 | Thêm Bộ Bình minh (tuỳ chọn, Cài đặt → Giao diện → Bộ Bình minh): một chạm đổi app, widget, số đếm, khung ảnh và ảnh chia sẻ sang tông xanh, đỏ cam, kem. Thêm biểu tượng Tem và Nhật thực. Widget danh sách không còn cắt chữ đơn vị. |
| 0.1.1 | Icon mới: vòng các ngày phát sáng xanh, đỏ, kem trên nền đen. |
| 0.1.0 | Bản công khai đầu tiên: widget đếm ngược 8 cỡ, 7 bố cục, 13 bảng màu, gradient và hoa văn, sự kiện lặp lại, nhắc nhở, chia sẻ bằng mã QR, sao lưu và khôi phục, tiếng Anh và tiếng Việt. |

## Dành cho nhà phát triển

Ứng dụng viết bằng Kotlin với Android View gốc, chỉ dùng thêm ZXing để đọc mã QR. Yêu cầu JDK 21, Android SDK 36; min SDK 26.

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

## Giấy phép

Bản quyền © 2026 dohoang2004. Bảo lưu mọi quyền. Xem [LICENSE](LICENSE) về điều khoản sử dụng và [NOTICE](NOTICE) về phần mềm bên thứ ba.
