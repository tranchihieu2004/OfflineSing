# OfflineSing

Ứng dụng nghe nhạc offline cho Android, phát các file nhạc lưu trên máy. Mục tiêu dài hạn là cho phép giảm giọng hát ngay trong lúc phát, xử lý hoàn toàn trên thiết bị.

## Trạng thái

Dự án đang được phát triển. Thư viện nhạc và phần phát nhạc cơ bản đã hoạt động.

Đã có:

- Quét file nhạc trên máy bằng MediaStore, tự cập nhật khi file thay đổi
- Duyệt theo bài hát, album, nghệ sĩ, thể loại và thư mục, kèm ảnh bìa
- Ẩn file ngắn và ẩn thư mục không muốn hiển thị
- Phát nhạc nền, điều khiển qua thông báo và phím media
- Mini player và màn hình đang phát với đĩa than: kim đi dần từ ngoài vào trong theo bài hát và nhấc lên khi tạm dừng
- Màn hình đang phát bung ra từ bài vừa chạm hoặc từ thanh phát; vuốt xuống ở ngoài cụm điều khiển thì đĩa, tên bài và các nút bay về đúng chỗ trên thanh phát
- Thanh phát gọn một hàng: tên bài dài thì tự chạy, vòng quanh nút phát cho biết tiến độ
- Nhấn giữ thanh phát rồi vuốt ngang để tua ngay trong thư viện
- Hàng đợi: phát tiếp theo, thêm vào cuối, nhấn giữ để sắp xếp, xoá, trộn bài; lặp một bài hoặc cả hàng đợi
- Nhớ hàng đợi và vị trí đang nghe khi mở lại
- Tìm kiếm không phân biệt dấu tiếng Việt, sắp xếp theo tên, nghệ sĩ, album hoặc ngày thêm
- Yêu thích, các mục Nghe gần đây và Nghe nhiều (lưu trong cơ sở dữ liệu)
- Danh sách phát: tạo, thêm bài từ mọi tab, phát cả danh sách, xoá bài và xoá danh sách
- Hẹn giờ tắt: sau 10 đến 90 phút, hoặc khi hết bài đang phát
- Chọn giao diện: theo hệ thống, sáng, tối, xám hoặc liquid glass (khúc xạ nền cần Android 13 trở lên)
- Giao diện liquid glass có nền màu lấy từ ảnh bìa trôi chậm khi phát nhạc, và thanh phát co giãn nhẹ theo ngón tay
- Giao diện tiếng Việt và tiếng Anh
- Giảm giọng hát ngay khi đang phát: thanh trượt mức giọng nằm cạnh tên bài, micro nổi lên khi bấm
- Bốn cách tách giọng: Spleeter 2 stems, MDX-Net 9482, MDX-Net Voc FT và Mel-Band RoFormer. Chọn trong Cài đặt
- Lưu bản đã tách để lần sau phát ngay, có thể tách lại bằng model khác
- Không xin quyền INTERNET: mọi xử lý đều chạy trên máy

## Lộ trình

**Phiên bản 1.0: trình phát nhạc**

- [x] Quét thư viện nhạc trên máy: bài hát, album, nghệ sĩ, thể loại, thư mục
- [x] Hàng đợi, trộn bài, lặp lại
- [x] Hẹn giờ tắt
- [x] Giao diện sáng, tối, xám và liquid glass
- [ ] Phát nền, điều khiển trên thông báo, màn hình khoá và tai nghe
- [ ] Phát liền mạch (gapless)
- [x] Playlist, yêu thích, lịch sử nghe
- [x] Tìm kiếm không phân biệt dấu tiếng Việt
- [ ] Đổi tên và xuất playlist (.m3u)
- [ ] Equalizer, lời bài hát đồng bộ, sửa tag
- [ ] Giao diện cho điện thoại và máy tính bảng

**Phiên bản 2.0: giảm giọng hát**

- [x] Tách giọng hát trên thiết bị, không cần kết nối mạng (đang hoàn thiện: chờ giọng cho model nặng, chuyển CPU và GPU theo màn hình)
- [x] Thanh trượt điều chỉnh mức giọng hát khi đang phát
- [ ] Chạy model tách giọng trên NPU (MediaTek NeuroPilot) khi máy có NPU

## Công nghệ

- Kotlin, Coroutines, Jetpack Compose, Material 3, Navigation Compose
- Media3 1.12.0-rc02 (ExoPlayer, MediaSession)
- Room, DataStore, Hilt, Coil
- Haze 2.3.0 (hiệu ứng kính)
- Gradle 9.9.4, Android Gradle Plugin 9.5.3, Kotlin 2.4.21

## Yêu cầu

| Thành phần | Phiên bản |
|---|---|
| Thiết bị | Android 10 (API 29) trở lên |
| JDK | 21 |
| Android SDK | Platform 37.1 |

Ứng dụng đã được chạy thử trên điện thoại Android 17 và máy tính bảng Android 13. Đã phát thử các định dạng MP3, M4A (AAC và ALAC), FLAC, WAV, OGG và Opus.

## Build và cài đặt

Đặt `JAVA_HOME` và `ANDROID_HOME` trỏ tới JDK và Android SDK. Nếu không đặt, `scripts/env.sh` dùng `~/.local/opt/jdk-21` và `~/Android/Sdk`.

```bash
git clone https://github.com/tranchihieu2004/OfflineSing.git
cd OfflineSing
source scripts/env.sh
./gradlew :app:assembleDebug
```

File APK nằm ở `app/build/outputs/apk/debug/app-debug.apk`.

Để cài lên thiết bị đang kết nối (cần bật gỡ lỗi USB):

```bash
./gradlew :app:installDebug
```

## Kiểm thử

```bash
./gradlew testDebugUnitTest lintDebug
```

## Cấu trúc thư mục

```
app/                điểm khởi chạy, theme và điều hướng
core/data/          quét MediaStore, cơ sở dữ liệu, cài đặt
core/playback/      dịch vụ phát nhạc, hàng đợi, lưu phiên phát
core/ui/            thành phần giao diện dùng chung
feature/library/    màn hình thư viện và cài đặt
feature/player/     mini player, màn hình đang phát, hàng đợi
gradle/             version catalog và Gradle wrapper
scripts/            thiết lập biến môi trường cho dòng lệnh
```

## Tác giả

[tranchihieu2004](https://github.com/tranchihieu2004)
