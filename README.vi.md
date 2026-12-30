[English](README.md) | **Tiếng Việt**

<img src="docs/icon.png" width="96" alt="Biểu tượng Daybound">

# Daybound: đếm ngược ngày quan trọng cho Android

Daybound đếm tới những ngày đáng nhớ (sinh nhật, Tết, chuyến đi, kỳ thi) và nhắc những việc phải xong trước đó. Mỗi ngày mở ra bằng một khung cảnh riêng, còn widget Dòng thời gian cho thấy các ngày sắp tới đứng ở đâu trên cùng một trục mảnh.

Chạy trên **Android 8.0 trở lên**. Không quảng cáo, không thuê bao, không cần đăng ký tài khoản. Dữ liệu nằm trên máy của bạn; bản sao lưu tự động (tắt được) vào thẳng tài khoản Google của bạn. File cài khoảng 2,0 MB.

| Nền Đêm | Nền Ngày | Trang của một ngày | Việc cần làm |
| :---: | :---: | :---: | :---: |
| ![Trang chủ nền Đêm](docs/screenshots/trang-chu-dem.jpg) | ![Trang chủ nền Ngày](docs/screenshots/trang-chu-ngay.jpg) | ![Trang của một ngày](docs/screenshots/sua-su-kien.jpg) | ![Trang Việc](docs/screenshots/viec.jpg) |

![Widget Dòng thời gian Đêm, Ngày, Mưa, Kính lỏng, Legacy và Việc cần làm](docs/screenshots/widget.jpg)

Hình chụp trên máy ảo với dữ liệu mẫu.

## Tải và cài đặt

1. Mở trang [bản mới nhất](../../releases/latest) trên điện thoại.
2. Ở mục **Assets**, bấm tệp `.apk` để tải về. Hai mục "Source code" là mã nguồn, không dùng để cài.
3. Mở tệp vừa tải. Nếu Android hỏi, cho phép cài ứng dụng từ nguồn này.
4. Bản mới cài đè lên bản cũ, giữ nguyên sự kiện và widget. Đừng gỡ bản cũ trước: gỡ là mất dữ liệu.

## Hướng dẫn dùng

Bốn thẻ ở đáy màn hình: **Sự kiện**, **Việc**, **Widget**, **Cài đặt**. Nút **+** bên cạnh thêm đúng thứ của trang đang mở.

### 1. Thêm sự kiện

| Nút + | Gõ nhanh một câu | Trang của một ngày |
| :---: | :---: | :---: |
| ![Menu của nút cộng](docs/screenshots/nut-them.jpg) | ![Gõ nhanh một câu](docs/screenshots/go-mot-cau.jpg) | ![Trang của một ngày](docs/screenshots/sua-su-kien.jpg) |

- **Gõ nhanh một câu:** "họp mai 9h", "sinh nhật Lan 20/5", "giỗ ông 12/3 âm". App tự tách tên, ngày, giờ.
- **Từ ghi chú:** dán danh sách từ Google Keep, Docs, Samsung Notes. Mỗi dòng thành một việc có hạn.
- **Nhập từ lịch**, **Từ tệp hoặc ảnh QR:** lấy sự kiện có sẵn.
- **Thêm sự kiện:** lịch tháng nằm ngay trên trang cùng cảnh tự chọn theo dịp; chạm **Thêm chi tiết** cho lặp lại, âm lịch, nhắc trước.

Ở trang chủ, chạm một ngày để mở trang riêng của ngày đó; giữ để chia sẻ, ghi việc hoặc lưu trữ; vuốt sang trái ra nút nhanh.

### 2. Việc cần làm

| Trang Việc | Gõ một việc |
| :---: | :---: |
| ![Trang Việc xếp theo hạn](docs/screenshots/viec.jpg) | ![Gõ việc, app hiểu ngày và giờ](docs/screenshots/viec-go.jpg) |

Vào thẻ **Việc**, chạm **+** rồi gõ. Việc này là **việc riêng**, không cần gắn với sự kiện nào.

| Gõ | App hiểu |
| --- | --- |
| gọi khách 19:00 | hôm nay lúc 19:00 (đã qua giờ thì là ngày mai) |
| gửi báo cáo mai 8h30 | ngày mai, 08:30 |
| họp nhóm thứ 6 3h | thứ Sáu, 15:00 |
| ra sân bay 26/12 3h sáng | 26/12, 03:00 |
| dọn bàn | hôm nay, không có giờ |

- Hai nút ngay trên ô gõ cho thấy app hiểu ngày và giờ nào. Chạm vào để chọn bằng tay.
- Dòng **Ghi chú** dưới tên việc có thể bỏ trống: bấm Enter là tạo việc luôn, gõ tiếp việc sau.
- Tới giờ máy nhắc. Trên thông báo có nút **Đã xong**.
- Chạm để gạch xong. **Vuốt sang trái** ra ba nút Xóa, Đặt giờ, Tuỳ chọn. Giữ một việc thì mở đủ các lựa chọn: sửa, ghi chú, đổi hạn, đổi giờ, xóa.
- Việc chuẩn bị cho một ngày cụ thể: chạm **Việc cho một sự kiện**.
- Để nhắc đúng từng phút, chạm dòng "Máy có thể báo trễ vài phút" và cho phép báo thức chính xác. Trong 90 phút trước giờ hẹn, thanh trạng thái có hình đồng hồ của máy.

### 3. Widget

<img src="docs/screenshots/trang-widget.jpg" alt="Trang Widget" width="280">

1. Thẻ **Widget** → **Thêm vào màn hình chính**, hoặc giữ chỗ trống ngoài màn hình chính → **Tiện ích** → **Daybound**.
2. Đủ cỡ từ 2×1 đến 5×5 (widget Dòng thời gian Đêm, Ngày, Mưa), widget Legacy, cộng widget **Việc cần làm** tích xong ngay ngoài màn hình chính.
3. Chạm một widget trong thẻ **Widget** để đổi nền, bố cục, chọn sự kiện; ngày còn xa tự đổi sang tuần, tháng hoặc năm.
4. **Kính lỏng:** bật/tắt đồng bộ cả app và widget trong **Cài đặt** (hoặc chỉnh mức riêng cho từng widget). Chữ và số vẫn nét.

### 4. Cài đặt và các tính năng khác

| Cài đặt | Khám phá | Ảnh động để chia sẻ |
| :---: | :---: | :---: |
| ![Cài đặt](docs/screenshots/cai-dat.jpg) | ![Trang Khám phá](docs/screenshots/kham-pha.jpg) | <img src="docs/screenshots/tem.gif" alt="Tem đếm ngược dạng ảnh động" width="260"> |

**Cài đặt → Khám phá** liệt kê những việc app làm được, chạm dòng nào mở đúng chỗ đó. Đáng thử:

- **Thời tiết:** trời của đúng ngày sự kiện, lấy từ Open-Meteo hai lần mỗi ngày (tắt sẵn).
- **Tóm tắt buổi sáng:** sự kiện, việc và thời tiết trong ngày gộp thành một thông báo im lặng.
- **Chỉ tính ngày làm việc:** bỏ thứ Bảy, Chủ nhật và ngày lễ.
- **Mốc tròn:** báo khi đủ 100 ngày, 1 năm.
- **Kế hoạch ôn:** chia bài theo ngày tới hôm thi, báo khi chậm.
- **Ngày phép:** còn mấy ngày, nhắc trước khi hết hạn.
- **Chia sẻ:** ảnh tem, ảnh động GIF, Story, mã QR.
- **Đồng bộ lịch:** hai chiều với app Lịch của máy.
- **Dữ liệu:** một tệp chứa mọi sự kiện, việc và ảnh. Nên lưu trước khi đổi máy.

## Cách đếm ngày

- Sự kiện cả ngày tính theo ngày lịch ở múi giờ của máy. Từ 07/12 đến 10/12 là 3 ngày.
- Lặp tháng giữ ngày gốc: 31/01 → 28/02 → 31/03. Sự kiện 29/02 về ngày cuối tháng ở năm không nhuận.
- Widget tự cập nhật, không cần mở app.

## Quyền ứng dụng

App chỉ hỏi khi bạn dùng tới, từ chối thì phần còn lại vẫn chạy.

| Quyền | Để làm gì |
| --- | --- |
| Thông báo | Nhắc sự kiện và việc có giờ |
| Báo thức chính xác | Nhắc đúng từng phút. Không cho phép thì có thể trễ vài phút |
| Lịch | Nhập sự kiện từ lịch và đồng bộ hai chiều |
| Vị trí gần đúng | Thời tiết. Có thể chọn thành phố thay thế |
| Mạng | Thời tiết (khi bạn bật): gửi vị trí làm tròn khoảng 11 km. Báo có bản mới (tắt được): mỗi tuần hỏi GitHub một lần, không gửi gì về bạn |

Bản sao lưu tự động do Android gửi vào tài khoản Google của máy, không qua máy chủ nào của Daybound. Tắt ở **Cài đặt → Dữ liệu**; lần sao lưu kế tiếp sẽ thay bản cũ bằng một tệp rỗng.

## Có gì mới ở 0.3.0

- **Mỗi ngày một cảnh:** trang chủ và trang của từng ngày nay mở ra bằng bức tranh đúng với dịp bạn đang chờ — Tết, sinh nhật, kỳ thi, chuyến đi, ngày cưới — hoặc ảnh riêng bạn chọn. Chạm bất kỳ ngày nào (từ app, widget hay thông báo) sẽ vào thẳng trang riêng của ngày đó với đủ việc cần làm, ghi chú, địa điểm và nút chia sẻ.
- **Widget Dòng thời gian:** vẽ lại toàn bộ widget kiểu mới (Đêm đen trung tính, Ngày trắng sạch, Mưa xanh đêm) từ 2×1 tới 5×5. Một trục mảnh cho thấy các ngày sắp tới đứng ở đâu trên dòng thời gian, số đậm rõ, ngày còn xa tự đổi sang tuần/tháng/năm. Widget Việc cần làm và widget Legacy giữ nguyên.
- **Gọn hơn và mượt hơn:** trang Việc xếp theo từng ngày, màn Thêm một ngày có lịch ngay trên trang, Cài đặt rút gọn còn đúng những mục hay dùng với một hàng Ánh sáng (Tự động / Đêm / Ngày) và một công tắc Kính lỏng cho cả app lẫn widget. Các thao tác chạm — giữ để xóa, mở ô tìm, tích xong việc, mở trang ngày — đều có chuyển động gọn và tự nhiên.
- **Nhìn lại cùng ngôn ngữ cảnh:** con tem các ngày đã tới nay nằm trên cùng nền trời với toàn bộ app.
- **Sửa & tối ưu:** đổi Ánh sáng Đêm/Ngày mượt tại chỗ, xoay máy khi đang gõ việc không mất chữ, widget một hàng hiển thị đúng cỡ và bỏ qua vẽ lại thừa khi số liệu chưa đổi.

## Có gì mới ở 0.2.7

![Trang Nhìn lại: mỗi ngày đã tới là một con tem](docs/screenshots/nhin-lai.jpg)

- **Nhìn lại**: mỗi ngày bạn chờ và đã tới thành một con tem, có bức tranh riêng cho ngày cưới, kỳ thi, chuyến đi, sinh nhật. Chạm một con là mở to và chia sẻ. Tranh vẽ bằng Google Gemini.
- **Sự kiện nhiều ngày**: đi Đà Lạt 1/1 tới 5/1 thì sang ngày thứ hai vẫn đếm "3 ngày" tới ngày cuối, trên trang chủ và widget. Gõ nhanh được: "Đà Lạt 1/1 - 5/1". Đồng bộ lịch và tệp `.ics` giữ ngày kết thúc.
- Sửa: đổi tên một buổi họp hay chuyến đi trong Daybound không còn làm giờ kết thúc bên app Lịch bị cắt ngắn. Chuyến đi đã đồng bộ từ bản cũ tự nhận lại đủ ngày ở lần đồng bộ đầu.
- Sửa: khôi phục bản sao lưu trên máy mới thì app hỏi quyền thông báo, trước đây lời nhắc im luôn.

## Có gì mới ở 0.2.6

![Cảnh Tết trên widget: hoa đào nền Đêm và Mưa, hoa mai nền Ngày](docs/screenshots/tet.jpg)

- **Cảnh Tết trên widget**: từ 23 tháng Chạp tới mùng 7, nền Đêm và Mưa có cành đào, nền Ngày có cành mai, càng gần Tết càng nở. Widget đếm tới Tết ra nụ trước đó một tháng.
- **Việc lặp lại** mỗi ngày, tuần, tháng, năm. Gõ như nói: "uống thuốc mỗi ngày 8h", "nộp báo cáo mỗi thứ 6". Đánh dấu xong thì lần kế tiếp tự hiện. Sự kiện cũng gõ được kiểu này: "họp mỗi thứ 6 9h".
- **Nhắc nhở theo ý bạn**: chọn giờ báo cho sự kiện cả ngày, tự đặt mốc (trước 10 ngày, 45 phút), nút "10 phút nữa" và "1 giờ nữa" ngay trên thông báo.
- **Tuổi và số năm**: "tròn 60 tuổi", "8 năm", khi bạn ghi năm bắt đầu.
- **Ghim** một sự kiện lên đầu trang chủ.
- Trang chủ còn ít sự kiện thì gợi ý **ba ngày sắp tới trong năm**, chạm + là thêm.
- **Ô tìm kiếm** thấy cả việc và ghi chú của việc.

## Có gì mới ở 0.2.5

- Chỉnh widget và sửa sự kiện mượt hẳn: hình xem trước tan dần, không nháy; các dòng co giãn êm, trang không nhảy.
- Chọn được **màu họa tiết** cho từng sự kiện, ở nền Legacy, nền cổ điển và ảnh chia sẻ.

## Có gì mới ở 0.2.4

- Bảng chọn là tấm kính trong, nổi trên trang: thấy ngay kết quả rồi mới chọn. Bảng màu mới có 32 màu và hai thanh trượt.
- App, bốn trang chính và widget cùng một kiểu: cùng bầu trời, cùng nét số mảnh, sáu cỡ chữ.
- Cài đặt gọn hơn: mỗi hàng một nút, mỗi thứ một tên. Ngày phép, Lưu trữ và Ô thêm nhanh chuyển sang **Khám phá tính năng**.
- Vuốt ngang một dòng: ba nút tròn nở ra theo ngón tay, vẫn đọc được đang sửa mục nào.
- Lỡ vuốt ra khỏi cài đặt widget không còn mất thay đổi.

## Có gì mới ở 0.2.3

- Người mới cài thấy app theo ngôn ngữ của máy: tiếng Việt hoặc tiếng Anh. Ai đang dùng thì giữ nguyên. Đổi ở **Cài đặt → Cài đặt chung → Ngôn ngữ**.

## Có gì mới ở 0.2.2

- Tự sao lưu: đổi máy hay cài lại, sự kiện và ảnh tự về.
- Xem theo tháng, có ngày âm: nút **…** ở trang Sự kiện.
- Đếm cả ngày đầu, cho "ngày thứ 100 bên nhau": **Sau ngày đó → Đếm cả ngày đầu**.
- Nút **Kỳ thi** có sẵn ngày thi tốt nghiệp THPT 2027 (dự kiến), vào lớp 10 và kế hoạch ôn.
- Chọn cỡ widget bằng hình: nút **+** ở trang Widget.
- Báo khi có bản mới. Màn chào hỏi cho người mới cài. Nền Mưa để yên không còn tốn pin.

## Có gì mới ở 0.2.1

- Nhẹ RAM hơn hẳn: chạy nền khoảng 31 MB trên Find X5 Pro (0.2.0 là 53 MB).
- Icon trên widget về góc dưới bên phải; vuốt một việc sang trái ra nút nhanh.
- Sửa chữ bị cắt khi đặt cỡ chữ lớn, chữ khó đọc ở nền Ngày, vài công tắc trong Cài đặt bật sai.

### Ở 0.2.0

- Việc riêng, việc có giờ và ghi chú, nhắc đúng giờ; widget Việc cần làm.
- Vẽ lại mọi cỡ widget: mỗi hình dạng một phong cảnh, cảnh đổi dần theo thời gian còn lại.
- Kính lỏng bốn mức; nền Legacy với icon và hoạ tiết riêng.
- Thanh thẻ ở đáy, Cài đặt xoè tại chỗ, trang Khám phá tính năng.
- Gõ nhanh một câu, nhập từ ghi chú, ảnh tem động.
- Mở app và bấm mượt hơn, nhẹ RAM hơn.

| Bản | Thay đổi |
| --- | --- |
| 0.1.3 | Làm lại Bộ Bình minh: vòng sáng với số đếm ở giữa trên nền đen ánh xanh, nằm trọn trong mọi widget, thẻ và ảnh chia sẻ. Trang chủ Bình minh gọn hơn: thẻ đầu thấp hơn, mục Sắp tới thành các dòng. Widget danh sách có vòng nhỏ mỗi dòng và đường chân trời phát sáng. |
| 0.1.2 | Thêm Bộ Bình minh (tuỳ chọn, Cài đặt → Giao diện → Bộ Bình minh): một chạm đổi app, widget, số đếm, khung ảnh và ảnh chia sẻ sang tông xanh, đỏ cam, kem. Thêm biểu tượng Tem và Nhật thực. Widget danh sách không còn cắt chữ đơn vị. |
| 0.1.1 | Icon mới: vòng các ngày phát sáng xanh, đỏ, kem trên nền đen. |
| 0.1.0 | Bản công khai đầu tiên: widget đếm ngược 8 cỡ, 7 bố cục, 13 bảng màu, gradient và hoa văn, sự kiện lặp lại, nhắc nhở, chia sẻ bằng mã QR, sao lưu và khôi phục, tiếng Anh và tiếng Việt. |

## Dựng từ mã nguồn

Kotlin, Android View gốc; phần tính ngày nằm trong module `shared`. Cần JDK 21 và Android SDK 36, chạy từ Android 8.0 (API 26).

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

## Giấy phép

© 2026 dohoang2004. Bảo lưu mọi quyền. Điều khoản dùng ở [LICENSE](LICENSE), phần mềm của bên thứ ba ở [NOTICE](NOTICE).
