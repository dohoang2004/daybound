package vn.ngayden.countdown

import android.content.Context
import java.util.Locale

/** Vietnamese is the source language: the code keeps its Vietnamese text and tr() looks up the English here when English is chosen. */
object Lang {
    @Volatile var english=false; private set
    /** "auto" follows the device: Vietnamese phones stay Vietnamese, any other language gets English. */
    fun load(context:Context) { english=EventStore(context).language().let { it=="en" || (it=="auto" && context.resources.configuration.locales[0].language!="vi") } }
    val locale:Locale get()=if(english) Locale.ENGLISH else Locale.forLanguageTag("vi")

    /** An English value may hold "singular|plural"; the first argument picks one. */
    fun tr(vi:String,vararg args:Any?):String {
        var text=if(english) EN[vi] ?: vi else vi
        if(english && '|' in text) text=text.split('|').let { if((args.firstOrNull() as? Number)?.toLong()==1L) it[0] else it[1] }
        return if(args.isEmpty()) text else String.format(locale,text,*args)
    }
    /** "3 ngày" / "3 days", "1 day". */
    fun unit(unit:CountUnit,n:Number):String = if(!english) unit.vi else UNITS.getValue(unit)+if(n.toLong()==1L) "" else "s"
    /** Compact unit fallback for ultra-narrow widget rows so a unit label is never truncated with an ellipsis. */
    fun shortUnit(unit:CountUnit):String = if(!english) SHORT_VI.getValue(unit) else SHORT_EN.getValue(unit)
    private val UNITS=mapOf(CountUnit.YEARS to "year",CountUnit.MONTHS to "month",CountUnit.WEEKS to "week",CountUnit.DAYS to "day",
        CountUnit.HOURS to "hour",CountUnit.MINUTES to "minute",CountUnit.SECONDS to "second")
    private val SHORT_VI=mapOf(CountUnit.YEARS to "năm",CountUnit.MONTHS to "th",CountUnit.WEEKS to "tu",CountUnit.DAYS to "ng",
        CountUnit.HOURS to "g",CountUnit.MINUTES to "ph",CountUnit.SECONDS to "s")
    private val SHORT_EN=mapOf(CountUnit.YEARS to "yr",CountUnit.MONTHS to "mo",CountUnit.WEEKS to "wk",CountUnit.DAYS to "d",
        CountUnit.HOURS to "h",CountUnit.MINUTES to "m",CountUnit.SECONDS to "s")

    internal val EN=mapOf(
        // App icons, backup, calendar
        "Mặc định" to "Default","Đại dương" to "Ocean","Nửa đêm" to "Midnight","Hồng san hô" to "Coral",
        "Cầu vồng" to "Rainbow","Nắng" to "Sunshine","Vàng kim" to "Gold","Giấy trắng" to "White paper","Ca rô tím" to "Purple check","Nhật thực" to "Eclipse",
        "Biểu tượng ứng dụng" to "App icon","Đã đổi biểu tượng. Launcher có thể cần một lúc để cập nhật." to "Icon changed. The launcher may take a moment to update.",
        "Ảnh quá lớn để sao lưu" to "Photo too large to back up","Quá nhiều ảnh để sao lưu một lần" to "Too many photos to back up at once",
        "File không tương thích" to "Incompatible file","Ảnh sao lưu không hợp lệ" to "Invalid backup photo",
        "Lịch" to "Calendar","Sự kiện lịch" to "Calendar event",
        "Chọn tháng và năm" to "Choose month and year","Tháng trước" to "Previous month","Tháng sau" to "Next month",
        "T2" to "Mo","T3" to "Tu","T4" to "We","T5" to "Th","T6" to "Fr","T7" to "Sa","CN" to "Su",
        "Tháng %s, %s" to "%s/%s",", đã chọn" to ", selected","Đã chọn %s ngày" to "%s day selected|%s days selected","Tháng %s" to "Month %s",
        "Về tháng hiện tại" to "Go to this month","Bỏ chọn tất cả" to "Deselect all","Áp dụng" to "Apply",
        // Colour picker
        "Màu đang chọn" to "Selected colour","Ô màu" to "Swatches","Quang phổ" to "Spectrum","Thanh trượt" to "Sliders",
        "Đỏ" to "Red","Lục" to "Green","Lam" to "Blue","Độ mờ" to "Opacity","%s từ 0 đến 255" to "%s from 0 to 255","Nhập 6 hoặc 8 ký tự HEX" to "Enter 6 or 8 HEX characters",
        // Counter
        "Hôm nay" to "Today","ngày nữa" to "day to go|days to go","ngày đã qua" to "day ago|days ago","Ngày bạn mong đợi" to "The day you've been waiting for",
        "Đã đến hạn" to "Due","đã qua" to "ago","đã qua %s%%" to "%s%% elapsed","còn lại" to "left","còn %s" to "%s left","%s đã qua" to "%s ago","%d ngày %02d:%02d" to "%dd %02d:%02d",
        "đã qua · ngày : giờ : phút" to "ago · days : hours : minutes","ngày : giờ : phút" to "days : hours : minutes"," : giây" to " : seconds"," · đã qua" to " · ago",
        "Không lặp" to "Never","Mỗi %s %s" to "Every %s %s",
        "mỗi giờ" to "hourly","mỗi ngày" to "daily","mỗi tuần" to "weekly","mỗi tháng" to "monthly","mỗi năm" to "yearly","mỗi %s %s" to "every %s %s",
        // Enum labels
        "Giờ" to "Hours","Ngày" to "Days","Tuần" to "Weeks","Tháng" to "Months","Năm" to "Years",
        "Tự động" to "Automatic","Tuần + ngày" to "Weeks + days","Tháng + ngày" to "Months + days","Năm + tháng + ngày" to "Years + months + days",
        "Ngày / giờ / phút / giây" to "Days / hours / minutes / seconds","Đơn vị tùy chọn" to "Custom units",
        "năm" to "years","tháng" to "months","tuần" to "weeks","ngày" to "days","giờ" to "hours","phút" to "minutes","giây" to "seconds",
        "Ngắn" to "Short","Tên tháng" to "Month name","Đầy đủ" to "Full",
        "Đếm số ngày đã qua" to "Count days since","Giữ ở 0" to "Stay at 0","Ẩn khỏi widget" to "Hide from widgets","Chuyển vào lưu trữ" to "Move to archive","Xóa sau hạn" to "Delete when due",
        "Một thẻ" to "Single card","Danh sách" to "List","Lưới" to "Grid","Nổi bật" to "Featured","Chia đôi" to "Split",
        "Vòng tiến độ" to "Progress ring","Tối giản" to "Minimal",
        "Đen OLED" to "OLED black","Xám" to "Gray","Kính mờ" to "Frosted glass","Kính sáng" to "Light glass","Bình minh" to "Dawn","Sáng" to "Light",
        "Đều" to "Even","Vignette" to "Vignette","Đáy" to "Bottom","Hạt" to "Grain",
        "Dịu" to "Soft","Viền sáng" to "Rim glow","Viền mảnh" to "Thin","Thanh" to "Bar","Chòm sao" to "Constellation",
        "Bo góc" to "Rounded","Thẻ vuông" to "Square card","Tem" to "Stamp",
        "Theo màu sự kiện" to "Event colour","Nền sáng" to "Light","Theo hệ thống" to "Match system","Màu tự chọn" to "Custom colour",
        "Mảnh" to "Light","Gọn" to "Condensed","Có chân" to "Serif","Đơn cách" to "Monospace",
        "Ngọc lam" to "Teal","Hoàng hôn" to "Sunset","Tử đinh hương" to "Lilac","Hổ phách" to "Amber","Đêm" to "Night",
        "Đào" to "Peach","Bạc hà" to "Mint","Bầu trời" to "Sky","Hồng phấn" to "Blush","Rừng" to "Forest","Than chì" to "Graphite",
        "Kem nâu" to "Cream","Cực quang" to "Aurora","Neon" to "Neon","Oải hương" to "Lavender","Đất nung" to "Terracotta","Rêu" to "Moss","Mận" to "Plum","Băng" to "Ice","Biển sâu" to "Deep sea","Chanh" to "Lime",
        "Chéo" to "Diagonal","Dọc" to "Vertical","Ngang" to "Horizontal","Toả tròn" to "Radial","Màu đơn" to "Solid",
        "Ba màu" to "Three-colour","Lưới màu" to "Mesh","Xoay vòng" to "Sweep",
        // Event editor
        "Sửa sự kiện" to "Edit event","Lưu" to "Save","Trong app" to "In app","Widget 2×2" to "Widget 2×2","Widget 4×2" to "Widget 4×2",
        "Khi nào" to "When","Trông thế nào" to "Appearance","Nhắc nhở" to "Reminders","Tuỳ chọn thêm" to "More options",
        "Thu gọn ⌃" to "Collapse ⌃","Mở ⌄" to "Expand ⌄","Ảnh, khung, hoạ tiết" to "Photo, frame, pattern",
        "Lời nhắn ngày đến hạn" to "Due-day message","Bỏ qua ngày khi đếm" to "Skip days when counting","Bắt đầu đếm từ" to "Count from","Nhân bản" to "Duplicate",
        "Bạn hãy đặt tên sự kiện" to "Please name the event","Sự kiện mới" to "New event","Chi tiết sự kiện" to "Event details","Tên sự kiện" to "Event name",
        "Xóa tên" to "Clear name","Xóa tên sự kiện" to "Clear event name","Ghi chú" to "Notes","Ngày đích" to "Date","Ngày sự kiện" to "Event date",
        "Giờ cụ thể" to "Specific time","Thời gian" to "Time","Giờ sự kiện" to "Event time","Múi giờ" to "Time zone","Theo thiết bị" to "Device time zone",
        "Lặp lại" to "Repeat","Thông điệp đến hạn" to "Message on the day","Bật thông báo" to "Notifications","Nhắc trước" to "Remind me","Không" to "None",
        "%s mốc" to "%s item|%s items","Điều chỉnh bộ đếm" to "Counter adjustments","Đã tùy chỉnh" to "Customized","Định dạng" to "Format","Tùy chỉnh" to "Custom",
        "Sau khi đến hạn" to "After the date","Tự xóa sau hạn?" to "Delete when due?",
        "Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác." to "The event will be deleted once all its dates have passed. This can't be undone.",
        "Dùng tự xóa" to "Delete when due","Nhập sự kiện" to "Import events","Nhiều mốc ngày" to "Extra dates","%s ngày bổ sung" to "%s extra date|%s extra dates",
        "Các mốc ngày bổ sung" to "Extra dates","Ngày bắt đầu" to "Start date","Chia sẻ sự kiện" to "Share event","Nhân bản sự kiện" to "Duplicate event",
        " (bản sao)" to " (copy)","Khôi phục sự kiện" to "Restore event","Lưu trữ sự kiện" to "Archive event","Xóa sự kiện" to "Delete event","Xóa sự kiện?" to "Delete event?",
        "Sự kiện này sẽ bị xóa khỏi danh sách và các widget." to "This event will be removed from the list and all widgets.",
        "Chuyển kiểu xem trước" to "Switch preview","Xem trước ngang, trang 2 trên 2" to "Wide preview, page 2 of 2","Xem trước vuông, trang 1 trên 2" to "Square preview, page 1 of 2",
        "Màu" to "Colour","Tùy chỉnh màu sắc" to "Custom colours","Màu đầu" to "Start colour","Màu đầu gradient" to "Gradient start colour",
        "Màu cuối" to "End colour","Màu cuối gradient" to "Gradient end colour","Màu sắc" to "Colours","Màu đầu · RGB / HEX" to "Start colour · RGB / HEX",
        "Màu cuối · RGB / HEX" to "End colour · RGB / HEX","Màu chữ" to "Text colour","Một màu đồng nhất" to "Solid colour",
        "Kiểu gradient" to "Gradient style","Màu giữa" to "Middle colour","Phối màu" to "Colour harmony","Tương đồng" to "Analogous","Bổ sung" to "Complementary","Đơn sắc" to "Monochrome","Bộ ba" to "Triadic","Tách bổ sung" to "Split complementary","Ngẫu nhiên hài hoà" to "Random harmony",
        "Biểu tượng" to "Icon","Không có" to "None","Tải ảnh lên…" to "Upload image…","Không có biểu tượng" to "No icon","Chọn biểu tượng %s" to "Choose icon %s",
        "Biểu tượng ảnh đã tải lên" to "Uploaded image icon","Tải ảnh lên làm biểu tượng" to "Upload an image as the icon","Khung ảnh" to "Photo frame","Kiểu khung" to "Frame style","Ảnh" to "Photo",
        "Chọn ảnh" to "Choose photo","Đổi ảnh" to "Change photo","Ảnh Bình minh" to "Dawn artwork","Dùng ảnh làm nền" to "Use photo as background","Bỏ ảnh đã chọn" to "Remove photo","Họa tiết" to "Pattern",
        "Mỗi giờ" to "Hourly","Hàng ngày" to "Daily","Hàng tuần" to "Weekly","Hàng tháng" to "Monthly","Hàng năm" to "Yearly",
        "Lặp tùy chỉnh" to "Custom repeat","Mỗi" to "Every","Khoảng lặp" to "Interval","Đơn vị lặp" to "Unit","Mỗi\n%s %s" to "Every\n%s %s",
        "Ngày cuối tháng được giữ làm mốc: nếu tháng thiếu ngày 31, sự kiện dùng ngày cuối tháng rồi trở lại ngày 31 ở tháng sau." to "Month-end dates are kept: if a month has no 31st, the event uses its last day and returns to the 31st the month after.",
        "Xem trước cho “%s”:\n%s → %s" to "Preview for “%s”:\n%s → %s","Đơn vị tùy chỉnh" to "Custom units",
        "Chọn các đơn vị được dùng riêng cho sự kiện này. Ngày được dùng khi không chọn đơn vị lớn hơn." to "Choose the units for this event only. Days are used when no larger unit is chosen.",
        "Đồng hồ trực tiếp" to "Live clock",
        "Giờ, phút và giây dùng thời gian thực. Widget được cập nhật theo lịch Android; bản xem trước chạy trực tiếp khi màn hình này mở." to "Hours, minutes and seconds use real time. Widgets update on Android's schedule; the preview runs live while this screen is open.",
        "Hiện ngày sự kiện" to "Show event date","Định dạng ngày" to "Date format","Định dạng ngày\n%s" to "Date format\n%s",
        "Đúng lúc đến hạn" to "At the time","30 phút trước" to "30 minutes before","1 giờ trước" to "1 hour before","2 giờ trước" to "2 hours before",
        "1 ngày trước" to "1 day before","2 ngày trước" to "2 days before","1 tuần trước" to "1 week before","2 tuần trước" to "2 weeks before",
        "4 tuần trước" to "4 weeks before","3 tháng trước" to "3 months before",
        "Loại các thứ trong tuần" to "Skip weekdays","Không loại trừ" to "Skip nothing","Bỏ cuối tuần (Thứ sáu – CN)" to "Skip weekends (Fri – Sun)",
        "Bỏ cuối tuần (Thứ bảy – CN)" to "Skip weekends (Sat – Sun)","Bỏ Chủ nhật" to "Skip Sundays","Chọn từng thứ" to "Choose weekdays","Loại các thứ" to "Skip weekdays",
        "Thứ hai" to "Monday","Thứ ba" to "Tuesday","Thứ tư" to "Wednesday","Thứ năm" to "Thursday","Thứ sáu" to "Friday","Thứ bảy" to "Saturday","Chủ nhật" to "Sunday",
        "Các ngày được chọn sẽ không tính vào số ngày và tuần của bộ đếm." to "The chosen days don't count towards the counter's days and weeks.",
        "Loại các ngày cụ thể" to "Skip specific dates","Chọn ngày" to "Choose dates","%s ngày" to "%s day|%s days","Ngày không tính" to "Skipped dates",
        "Chọn ngày\n%s ngày" to "Choose dates\n%s day|Choose dates\n%s days",
        "Chỉ áp dụng cho sự kiện này. Tháng/năm dùng lịch thực; đồng hồ trực tiếp dùng thời gian thực." to "Applies to this event only. Months and years follow the calendar; the live clock uses real time.",
        "Tìm thành phố hoặc múi giờ" to "Search city or time zone","Từ file sự kiện / ảnh QR" to "From event file / QR image","Từ lịch Android" to "From Android calendar",
        "Thông báo chưa được cho phép" to "Notifications aren't allowed","Bạn có thể bật quyền thông báo trong Cài đặt để nhận nhắc nhở." to "You can allow notifications in Settings to get reminders.",
        "Chưa thực hiện được" to "Couldn't finish","Vui lòng thử lại" to "Please try again","Vui lòng thử lại." to "Please try again.",
        // Sharing and import
        "Sự kiện quá dài cho mã QR. Hãy dùng tệp sao lưu." to "This event is too long for a QR code. Use a backup file instead.",
        "Đây không phải mã QR sự kiện Daybound" to "This isn't an app event QR code","Mã QR quá dài" to "QR code too long","Chia sẻ dạng ảnh" to "Share as image","Mẫu ảnh chia sẻ" to "Share image style",
        "Mã QR sự kiện" to "Event QR code","Chia sẻ tệp sự kiện" to "Share event file","Mã QR của %s" to "QR code for %s",
        "Mở bằng Daybound để nhập sự kiện. Ảnh nền được chuyển qua tệp sao lưu." to "Open with the app to import the event. Background photos travel in backup files.",
        "Chia sẻ mã QR" to "Share QR code","Chưa chia sẻ được" to "Couldn't share","Nguồn sự kiện không được hỗ trợ" to "Unsupported event source",
        "Ảnh không hợp lệ" to "Invalid image","Không đọc được ảnh" to "Couldn't read the image","Không đọc được tệp" to "Couldn't read the file",
        "Tệp nhiều sự kiện cần nhập ở Sao lưu và khôi phục" to "Files with several events are imported from Backup and restore","Sự kiện cần có tên" to "The event needs a name",
        "Không có sự kiện để nhập" to "Nothing to import","Nguồn chia sẻ không hợp lệ" to "Invalid share source","Thêm sự kiện" to "Add event",
        "Không nhập được" to "Couldn't import","Thông tin" to "About","Phiên bản" to "Version","Bản quyền và giấy phép" to "Copyright and licenses","© 2026 dohoang2004. Bảo lưu mọi quyền. Bạn được tải và dùng app miễn phí. Không được sao chép, sửa đổi hay phát hành lại app hoặc mã nguồn khi chưa được phép." to "© 2026 dohoang2004. All rights reserved. You may download and use the app for free. Copying, modifying or redistributing the app or its source code requires permission.","App dùng thư viện ZXing để tạo và đọc mã QR, © ZXing authors, theo Giấy phép Apache 2.0:" to "The app uses the ZXing library to create and read QR codes, © ZXing authors, under the Apache License 2.0:","Mã hoặc tệp sự kiện bị hỏng" to "The event code or file is damaged","Tệp không hợp lệ" to "Invalid file",
        "Không thể lưu dữ liệu" to "Couldn't save data","Chưa có thông tin" to "No information yet","Không phải bản sao lưu Daybound" to "Not an app backup",
        "File chứa quá nhiều sự kiện" to "The file has too many events","Tên sự kiện không hợp lệ" to "Invalid event name",
        // Home
        "Từ file / ảnh QR" to "From file / QR image",
        "Theo ngày" to "By date","Theo tên" to "By name","Lưu trữ" to "Archive",
        "Daybound" to "Daybound","Cài đặt" to "Settings","Sự kiện của bạn" to "Your events","Sự kiện" to "Events","Tìm kiếm sự kiện" to "Search events","Tìm sự kiện" to "Search events","＋  Thêm sự kiện" to "＋  Add event",
        "Còn lại" to "Remaining","Còn lại · gần nhất" to "Remaining · nearest","Đã qua" to "Passed","Đã qua · gần nhất" to "Passed · nearest","Đã đến hạn · gần nhất" to "Due · nearest",
        "Chưa có sự kiện. Chạm + để thêm." to "No events yet. Tap + to add one.","DAYBOUND · GỬI TỚI NGÀY ẤY" to "DAYBOUND · TO THE DAY AHEAD","GỬI TỚI NGÀY ẤY" to "TO THE DAY AHEAD","GẦN NHẤT" to "NEAREST","SỰ KIỆN" to "EVENT","SẮP TỚI" to "UPCOMING","%s con tem" to "%s stamp|%s stamps","Thiết lập sự kiện" to "Event settings","DAYBOUND · SẮP TỚI" to "DAYBOUND · UPCOMING","Xóa" to "Delete","Chia sẻ" to "Share","Khôi phục" to "Restore",
        "Xóa “%s”?" to "Delete “%s”?","Không thể hoàn tác việc xóa. Bạn có thể lưu trữ sự kiện để giữ lại dữ liệu." to "Deleting can't be undone. You can archive the event to keep its data.",
        "Lưu trữ thay thế" to "Archive instead","Hủy" to "Cancel","Đã lưu trữ" to "Archived","Chưa có sự kiện đã lưu trữ." to "No archived events.",
        "Sự kiện đã lưu trữ được giữ lại và ẩn khỏi widget. Vuốt để khôi phục hoặc xóa." to "Archived events are kept and hidden from widgets. Swipe to restore or delete.",
        // Defaults
        "Mặc định sự kiện" to "Event defaults","Đúng thời điểm" to "At the time","5 phút" to "5 minutes","15 phút" to "15 minutes","1 giờ" to "1 hour",
        "1 ngày" to "1 day","2 ngày" to "2 days","1 tuần" to "1 week","30 ngày" to "30 days","Sau hạn mặc định" to "Default after the date",
        "Các sự kiện mới dùng mặc định này sẽ tự xóa sau khi đến hạn. Không thể hoàn tác." to "New events with this default delete themselves when due. This can't be undone.",
        "Dùng mặc định này" to "Use this default","Thông điệp ngày đến" to "Message on the day","Điều chỉnh đếm" to "Counter adjustments",
        "%s thứ · %s ngày" to "Weekdays %s · dates %s","Đơn vị mặc định" to "Default units","Hiển thị ngày" to "Show date","Thông báo mặc định" to "Notifications by default",
        "Các thay đổi này áp dụng cho sự kiện tạo mới." to "These changes apply to new events.","Đặt lại mặc định" to "Reset defaults","Đặt lại mặc định?" to "Reset defaults?",
        "Sự kiện đang có được giữ nguyên." to "Existing events stay as they are.","Đặt lại" to "Reset","Loại trừ các thứ" to "Skip weekdays","%s thứ" to "%s weekday|%s weekdays",
        "Thứ Hai" to "Monday","Thứ Ba" to "Tuesday","Thứ Tư" to "Wednesday","Thứ Năm" to "Thursday","Thứ Sáu" to "Friday","Thứ Bảy" to "Saturday",
        "Ngày bị loại trừ không được tính trong số ngày đếm." to "Skipped dates don't count towards the days.","Thêm ngày" to "Add date","Loại trừ ngày" to "Skip date",
        // Calendar import
        "Nhập từ lịch" to "Import from calendar","Nhập" to "Import","Nhập (%s)" to "Import (%s)","Đã nhập %s mốc" to "Imported %s date|Imported %s dates",
        "Lịch đã chọn" to "Chosen calendars","Chọn lịch" to "Choose calendars","Ngày kết thúc" to "End date",
        "Các mốc trùng hoặc đã có trong Daybound được bỏ qua. Mỗi lần lặp được nhập thành một sự kiện riêng." to "Duplicates and dates already in the app are skipped. Each repetition is imported as its own event.",
        "Không tìm thấy lịch có thể đọc trên thiết bị." to "No readable calendar found on this device.",
        "Không có mốc mới trong khoảng ngày này. Hãy chọn lịch hoặc thay đổi ngày." to "No new dates in this range. Choose a calendar or change the dates.",
        "Chọn tất cả" to "Select all","Hiển thị tối đa 500 mốc mới. Thu hẹp khoảng ngày để chọn dễ hơn." to "Showing up to 500 new dates. Narrow the range to choose more easily.",
        // Widgets
        "Widget của bạn" to "Your widgets","Thêm widget" to "Add widget","Chọn kích thước" to "Choose a size",
        "Chưa có widget. Thêm widget hoặc chọn Daybound trong bộ chọn Tiện ích trên màn hình chính." to "No widgets yet. Add one, or pick Daybound in the home screen's widget picker.",
        "Widget đang dùng" to "Widgets in use","Tất cả" to "All","%s sự kiện" to "%s event|%s events","Hướng dẫn thêm widget" to "How to add a widget",
        "Làm mới tất cả" to "Refresh all","Đã làm mới widget" to "Widgets refreshed","Widget trên OPPO" to "Widgets on OPPO",
        "Để thêm widget, chụm hai ngón trên màn hình chính, mở Tiện ích rồi chọn Daybound.\n\n" to "To add a widget, pinch the home screen, open Widgets and pick Daybound.\n\n",
        "Để chỉnh widget đã thêm, nhấn giữ widget rồi chọn Sửa tiện ích nếu launcher có mục này. " to "To change a widget, long-press it and choose Edit widget if your launcher offers it. ",
        "Bạn cũng có thể mở Daybound → Menu → Widget hoặc bật Chạm để mở cài đặt widget." to "You can also open Daybound → Menu → Widgets, or turn on Tap to open widget settings.",
        // Settings
        "Trang chủ" to "Home","Tờ lịch" to "Calendar","Tạp chí" to "Magazine","Hạt ngày" to "Dots","Nền app" to "App background","Chung" to "General",
        "Chọn kiểu hiển thị cho trang chủ. Bạn có thể đổi lại bất cứ lúc nào." to "Choose a layout for your home screen. You can switch back at any time.",
        "Nhắc đúng giờ" to "Exact reminders","Thông báo của máy" to "Device notifications",
        "Lấy mốc từ lịch máy" to "Import from device calendar","Xuất sự kiện và ảnh" to "Export events and photos","Giấy phép" to "Licenses",
        "Mặc định cho sự kiện mới" to "Defaults for new events","Nền widget mới" to "New widget background","Nền widget mới\n%s" to "New widget background\n%s",
        "Giao diện" to "Appearance","Bộ Bình minh" to "Dawn set","Giao diện, màu nhấn và nền widget" to "Theme, accent and widget background","Tất cả tuỳ chọn Bình minh" to "All Dawn display options","Đã áp Bộ Bình minh." to "Dawn set applied.","Đổi biểu tượng sang Tem?" to "Switch app icon to Stamp?","Đã áp Bộ Bình minh. Bạn có muốn đổi biểu tượng ứng dụng sang Tem không?" to "Dawn set applied. Would you like to switch the app icon to Stamp?","Đổi biểu tượng sang Nhật thực?" to "Switch app icon to Eclipse?","Đã áp Bộ Bình minh. Bạn có muốn đổi biểu tượng ứng dụng sang Nhật thực không?" to "Dawn set applied. Would you like to switch the app icon to Eclipse?","Đổi biểu tượng" to "Switch icon","Đã áp Bộ Bình minh. Bạn có thể chọn biểu tượng Nhật thực ở mục trên." to "Dawn set applied. You can pick the Eclipse icon above.","Giao diện app" to "App theme","Màu nhấn" to "Accent colour","Ngôn ngữ" to "Language","Độ mờ kính" to "Glass blur",
        "Độ mờ kính áp dụng cho giao diện Kính mờ của app. Mỗi widget nền Kính mờ có mức riêng trong Cài đặt widget." to "Glass blur applies to the app's Frosted glass theme. Each frosted widget has its own level in Widget settings.",
        "Nhập và sao lưu" to "Import and backup",
        "Chọn các mốc trong lịch máy" to "Pick dates from the device calendar","Nhập bản sao lưu Daybound" to "Import app backup","Nhập bản sao lưu" to "Import backup",
        "Các sự kiện nhập được thêm thành bản mới; dữ liệu đang có được giữ lại." to "Imported events are added as new copies; your existing data stays.",
        "Chọn file" to "Choose file","Xuất tất cả sự kiện và ảnh" to "Export all events and photos",
        "Bản sao lưu giữ ghi chú và ảnh. Lịch được nhập thành sự kiện độc lập; lịch gốc không thay đổi." to "Backups keep notes and photos. Calendar dates become separate events; the original calendar isn't changed.",
        "Thông báo" to "Notifications","Ưu tiên nhắc chính xác" to "Prefer exact reminders","Báo thức và lời nhắc" to "Alarms and reminders",
        "Cho phép để app nhắc đúng thời điểm đã chọn. Nếu chưa cho phép, app dùng lịch gần đúng của hệ thống." to "Allow this so reminders arrive at the exact time. Otherwise the app uses the system's approximate schedule.",
        "Mở cài đặt" to "Open settings","Cài đặt thông báo của app" to "App notification settings",
        "Cho phép đọc lịch để chọn sự kiện. Bạn có thể cấp quyền trong cài đặt ứng dụng rồi thử lại." to "Allow calendar access to pick events. You can grant it in the app's settings and try again.",
        "Đã lưu bản sao lưu" to "Backup saved","Đã nhập %s sự kiện" to "Imported %s event|Imported %s events",
        "Không mở được ảnh" to "Couldn't open the image","Kích thước ảnh không hợp lệ" to "Invalid image size","File quá lớn" to "File too large",
        "Xanh dương" to "Blue","Cam" to "Orange","Xanh lá" to "Green","Tím" to "Purple","Hồng" to "Pink","Xanh ngọc" to "Cyan",
        "Quay lại" to "Back","Xong" to "Done","Hướng dẫn" to "Help",
        "Nhắc sự kiện" to "Event reminders","Đã đến ngày hẹn · %s" to "The day is here · %s","Sắp đến ngày hẹn · %s" to "Coming up · %s","Lưu sự kiện" to "Save event","Đã lưu thay đổi" to "Changes saved",
        // Widget settings
        "Cài đặt widget" to "Widget settings","Cài đặt widget này" to "Settings for this widget","Lưu widget" to "Save widget","Xem trước widget %s" to "Widget preview %s","%s×%s ô" to "%s×%s cells","Bố cục" to "Layout","Màu nền" to "Background",
        "Đổi sang danh sách khi kéo cao" to "Switch to a list when stretched tall","Sắp xếp theo ngày" to "Sort by date","%s · %s/%s sự kiện" to "%s · %s/%s events",
        "Bố cục\n%s" to "Layout\n%s","Màu nền\n%s" to "Background\n%s","Kiểu kính" to "Glass style","Kiểu kính\n%s" to "Glass style\n%s","Độ đậm" to "Strength","Ánh phản chiếu" to "Sheen","Ánh phản chiếu\n%s" to "Sheen\n%s","Thứ tự đã chọn" to "Chosen order","Đổi thứ tự" to "Reorder","Đưa lên" to "Move up",
        "Đưa xuống" to "Move down","Bỏ chọn" to "Deselect","Màu nền widget" to "Widget background","Chạm để mở cài đặt widget" to "Tap to open widget settings",
        "Tự lấy tất cả sự kiện" to "Include all events automatically",
        "Tự động ưu tiên sự kiện sắp tới. Với bố cục chọn tay, bạn có thể tắt sắp xếp theo ngày để đổi thứ tự." to "Automatic puts upcoming events first. With a manual layout you can turn off date sorting to reorder.",
        "Bố cục widget" to "Widget layout","%s, %s sự kiện hiển thị" to "%s, %s events shown","Chưa có sự kiện" to "No events yet",
        "Chọn ít nhất một sự kiện hoặc bật tự lấy tất cả." to "Choose at least one event or include all automatically.","Đổi nội dung / bố cục" to "Change content / layout",
        "Chạm để cấu hình widget" to "Tap to set up the widget",". Còn %s sự kiện" to ". %s more event|. %s more events","Cấu hình widget" to "Set up widget",
        "Còn %s sự kiện. Mở danh sách." to "%s more event. Open the list.|%s more events. Open the list.","+%s sự kiện" to "+%s more",
        "Chọn sự kiện" to "Choose events","Chạm để chọn sự kiện" to "Tap to choose events",
        "Giao diện widget" to "Widget appearance","Màu nền tự chọn" to "Custom background","Màu nền tự chọn\n%s" to "Custom background\n%s",
        "Độ đậm nền" to "Background opacity","Viền" to "Border","Viền\n%s" to "Border\n%s","Phông số" to "Number font","Phông số\n%s" to "Number font\n%s","Thanh tiến độ" to "Progress bar","Thanh tiến độ\n%s" to "Progress bar\n%s",
        // Patterns
        "Sọc chéo" to "Stripes","Chấm bi" to "Dots","Vòng tròn" to "Circles","Sóng" to "Waves","Răng cưa" to "Zigzag","Mép tem" to "Stamp edge","Dấu cộng" to "Plus signs",
        "Lấp lánh" to "Sparkles","Tổ ong" to "Honeycomb","Tết" to "Lunar New Year","Giáng sinh" to "Christmas","Sinh nhật" to "Birthday",
        "Trung thu" to "Mid-Autumn","Năm mới" to "New Year","Tuyết" to "Snow","Sao" to "Stars","Hoa" to "Flowers",
    )
}

fun tr(vi:String,vararg args:Any?):String = Lang.tr(vi,*args)
