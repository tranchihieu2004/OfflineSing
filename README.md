# OfflineSing

Ứng dụng nghe nhạc offline cho Android, phát các file nhạc lưu trên máy. Mục tiêu dài hạn là cho phép giảm giọng hát ngay trong lúc phát, xử lý hoàn toàn trên thiết bị.

## Trạng thái

Dự án đang được phát triển. Phần thư viện nhạc đã hoạt động; ứng dụng chưa phát được nhạc.

Đã có:

- Quét file nhạc trên máy bằng MediaStore, tự cập nhật khi file thay đổi
- Duyệt theo bài hát, album, nghệ sĩ, thể loại và thư mục, kèm ảnh bìa
- Ẩn file ngắn và ẩn thư mục không muốn hiển thị
- Giao diện tiếng Việt và tiếng Anh

## Lộ trình

**Phiên bản 1.0: trình phát nhạc**

- [x] Quét thư viện nhạc trên máy: bài hát, album, nghệ sĩ, thể loại, thư mục
- [ ] Phát nền, điều khiển trên thông báo, màn hình khoá và tai nghe
- [ ] Hàng đợi, trộn bài, lặp lại, phát liền mạch (gapless)
- [ ] Playlist, yêu thích, lịch sử nghe
- [ ] Tìm kiếm không phân biệt dấu tiếng Việt
- [ ] Equalizer, hẹn giờ tắt, lời bài hát đồng bộ, sửa tag
- [ ] Giao diện cho điện thoại và máy tính bảng

**Phiên bản 2.0: giảm giọng hát**

- [ ] Tách giọng hát trên thiết bị, không cần kết nối mạng
- [ ] Thanh trượt điều chỉnh mức giọng hát từ 0 đến 100%

## Công nghệ

- Kotlin, Coroutines, Jetpack Compose, Material 3, Navigation Compose
- Room, DataStore, Hilt, Coil
- Gradle 9.9.4, Android Gradle Plugin 9.5.3, Kotlin 2.4.21

## Yêu cầu

| Thành phần | Phiên bản |
|---|---|
| Thiết bị | Android 10 (API 29) trở lên |
| JDK | 21 |
| Android SDK | Platform 37.1 |

Ứng dụng đã được chạy thử trên Android 13 và Android 17.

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
app/                điểm khởi chạy và theme
core/data/          quét MediaStore, cơ sở dữ liệu, cài đặt
feature/library/    màn hình thư viện và cài đặt
gradle/             version catalog và Gradle wrapper
scripts/            thiết lập biến môi trường cho dòng lệnh
```

## Tác giả

[tranchihieu2004](https://github.com/tranchihieu2004)
