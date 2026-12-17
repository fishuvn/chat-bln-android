# Chat BLN — Ứng dụng Android Native (Kotlin + Jetpack Compose)

[![Build Android APKs](https://github.com/fishuvn/chat-bln-android/actions/workflows/build-apk.yml/badge.svg)](https://github.com/fishuvn/chat-bln-android/actions/workflows/build-apk.yml)

Ứng dụng di động Android chính thức của hệ thống nhắn tin thời gian thực **Chat BLN**, được xây dựng bằng **Kotlin 2.0**, **Jetpack Compose (Material 3)**, **Retrofit 2 + OkHttp 4**, **DataStore Preferences**, **Coil** và giao thức **STOMP 1.2 over Raw WebSocket (`/ws-native`)** kết nối trực tiếp tới backend Spring Boot (cổng `8088`).

---

## CI/CD Tự động Build 3 File APK (GitHub Actions)

[Workflow Android](.github/workflows/build-apk.yml) chạy test rồi build ba APK chưa ký khi có pull request hoặc chạy tay mặc định. Push lên `main` tự phát hành sau khi xác minh chữ ký. Để phát hành thủ công, chọn `main` và bật `publish`.

Gradle lấy phiên bản local từ `VERSION`. Chạy `python3 .github/scripts/test_compute_release.py` để kiểm tra quy tắc tăng phiên bản. `explicit_version` phải cao hơn tag mới nhất và ít nhất bằng `VERSION`. Kiểm tra gói tải về bằng `sha256sum -c SHA256SUMS.txt`. Nếu tạo Release thất bại sau khi push tag, dùng đúng artifact cùng lần chạy và tag hiện có để hoàn tất.

Trước khi phát hành, lưu keystore cố định và bản sao dự phòng. Trong GitHub Actions đặt bốn secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` và biến `ANDROID_SIGNER_SHA256` là 64 chữ số hex SHA-256 của chứng chỉ đã chọn, không dấu hai chấm. Lấy dấu vân tay bằng `apksigner verify --print-certs` trên APK chuẩn.

Nếu thiếu cấu hình hoặc chữ ký khác, workflow dừng trước khi xuất bản. Bản 4.0.4 và 4.0.5 dùng hai chứng chỉ khác nhau. Chỉ các máy có chữ ký tương thích mới cập nhật trực tiếp được. Kiểm tra nâng cấp trên thiết bị thử trước khi phát hành.

1. `ChatBLN-arm32-v7a.apk` — Dành cho thiết bị Android **ARM 32-bit (`armeabi-v7a`)**.
2. `ChatBLN-arm64-v8a.apk` — Dành cho thiết bị Android **ARM 64-bit (`arm64-v8a`)**.
3. `ChatBLN-arm-universal.apk` — Bản **ARM Universal** chạy trên mọi thiết bị ARM 32-bit và 64-bit.

---

## 1. Yêu cầu môi trường

- **Android Studio**: Ladybug (`2024.2.1`) trở lên.
- **JDK**: Java 17 hoặc Java 21 (Android Studio đã tích hợp sẵn JetBrains Runtime 21).
- **Android SDK**: `compileSdk = 35`, hỗ trợ thiết bị từ **Android 8.0+ (`minSdk = 26`)** đến **Android 15 (`targetSdk = 35`)**.
- **Backend Chat BLN**: Đang chạy Spring Boot ở cổng `8088` (cùng MySQL cơ sở dữ liệu của dự án).

---

## 2. Hướng dẫn mở và chạy dự án trong Android Studio

1. Khởi động **Android Studio** -> chọn **Open**.
2. Mở thư mục **`chat-bln-android`** chứa `settings.gradle.kts`.
3. Đợi Android Studio đồng bộ **Gradle (`8.10.2`)** và tải dependencies tự động.
4. Chọn thiết bị ảo (**Android Emulator**) hoặc thiết bị thật đã bật **USB Debugging** / **Wireless Debugging**, sau đó nhấn **Run (`Shift + F10`)**.

Từ thư mục dự án, đặt `JAVA_HOME` trỏ tới JDK 17 hoặc 21 và `ANDROID_HOME` trỏ tới Android SDK. Gradle 8.10.2 không chạy với JDK 25.

```bash
./gradlew testDebugUnitTest assembleDebug
```

---

Trên Windows dùng `.\gradlew.bat testDebugUnitTest assembleDebug`. Bản debug không kiểm tra cập nhật từ GitHub vì dùng khóa ký riêng.

## 3. Cấu hình địa chỉ máy chủ: Máy ảo (Emulator) vs Thiết bị thật (LAN)

Ứng dụng tích hợp sẵn hộp thoại **Cấu hình máy chủ (Server URL)** ngay trên màn hình **Đăng nhập**, **Đăng ký** và trong mục **Hồ sơ -> Địa chỉ máy chủ**, lưu bền vững bằng Jetpack DataStore mà không cần biên dịch lại mã nguồn:

| Môi trường chạy | Địa chỉ Server URL cần nhập | Giải thích |
| :--- | :--- | :--- |
| **Production (mặc định)** | `https://chat-bln.fishu.io.vn` | Chọn máy chủ cục bộ khi thử nghiệm. |
| **Android Emulator** | `http://10.0.2.2:8088` | `10.0.2.2` trỏ về `localhost` của máy tính chạy Android Emulator. |
| **Điện thoại thật qua Wi-Fi (LAN)** | `http://<IP-LAN-máy-tính>:8088` *(ví dụ: `http://192.168.1.10:8088`)* | Điện thoại và máy tính kết nối cùng mạng Wi-Fi. Mở cổng `8088` trên tường lửa máy tính nếu bị chặn. |
| **USB Debugging + `adb reverse`** | `http://127.0.0.1:8088` | Chạy `adb reverse tcp:8088 tcp:8088` trên máy tính khi cắm cáp USB. |
| **MuMuPlayer** | `http://127.0.0.1:8088` | Dùng `adb devices` để lấy mã máy ảo, rồi chạy `adb -s <serial> reverse tcp:8088 tcp:8088`. Thay 8088 bằng cổng backend đang chạy. Khi xong, chạy `adb -s <serial> reverse --remove tcp:8088`. |

Khi bạn lưu địa chỉ máy chủ khác, ứng dụng đóng phiên hiện tại. Đăng nhập lại để kết nối API và WebSocket với máy chủ mới. Bản nháp vẫn thuộc về tài khoản và máy chủ ban đầu. Chọn **Đăng xuất** sẽ xóa nháp của tài khoản đang dùng trên thiết bị.

---

## 4. Kiến trúc mã nguồn (`nhom3.chatbln.android`)

Dự án tuân thủ mô hình **MVVM + Unidirectional Data Flow (StateFlow)** rõ ràng:

```text
app/src/main/java/nhom3/chatbln/android/
├── ChatBlnApp.kt                     # Khởi tạo AppContainer & cấu hình Coil ImageLoader
├── MainActivity.kt                   # Edge-to-Edge Activity & NavHost điều hướng chính
├── data/
│   ├── local/
│   │   └── SessionPreferences.kt     # DataStore lưu JWT, thông tin user, Dark Mode, Server URL
│   ├── model/
│   │   └── ApiModels.kt              # Toàn bộ DTO REST & STOMP đồng bộ với Spring Boot
│   ├── remote/
│   │   ├── AuthInterceptor.kt        # Tự động đính kèm Authorization: Bearer <token>
│   │   ├── DynamicBaseUrlInterceptor.kt # Đổi host/port động không cần tạo lại Retrofit
│   │   ├── ChatBlnApiService.kt      # Khai báo các endpoint REST (/auth, /users, /conversations, /friends, /uploads)
│   │   └── StompRealtimeClient.kt    # Bộ mã hóa/giải mã khung STOMP 1.2 trên OkHttp WebSocket (/ws-native)
│   └── repository/
│       └── ChatRepository.kt         # Xử lý nghiệp vụ API, đọc Uri từ ContentResolver & tải tệp đa phương tiện
└── ui/
    ├── components/
    │   ├── AvatarView.kt             # Hiển thị ảnh đại diện Coil + fallback chữ cái đầu + chấm trạng thái online
    │   └── ServerUrlDialog.kt        # Hộp thoại cấu hình nhanh URL máy chủ (Emulator / LAN)
    ├── screens/
    │   ├── LoginScreen.kt            # Đăng nhập & cấu hình Server URL
    │   ├── RegisterScreen.kt         # Đăng ký tài khoản đầy đủ trường thông tin
    │   ├── MainScaffoldScreen.kt     # Thanh điều hướng đáy Material 3 (Đoạn chat, Danh bạ, Lời mời, Hồ sơ)
    │   ├── ConversationsScreen.kt    # Danh sách hội thoại realtime, tìm kiếm, xem trước tin nhắn cuối
    │   ├── NewChatBottomSheet.kt     # Tạo chat 1-1 hoặc lập nhóm mới từ danh sách bạn bè
    │   ├── ChatRoomScreen.kt         # Phòng chat: phân trang lịch sử, Markdown link, ảnh/video/tệp, menu đính kèm tách riêng
    │   ├── EmojiPickerSheet.kt       # Bảng chọn biểu tượng cảm xúc phân nhóm theo chủ đề
    │   ├── ConversationInfoSheet.kt  # Thông tin đối phương / nhóm & kho ảnh, video, tệp đã chia sẻ
    │   ├── ContactsScreen.kt         # Danh bạ bạn bè kèm trạng thái hoạt động trực tuyến
    │   ├── AddFriendBottomSheet.kt   # Tìm kiếm người dùng theo từ khóa (ẩn danh sách cho tới khi nhập từ khóa)
    │   ├── FriendRequestsScreen.kt   # Quản lý lời mời kết bạn Đã nhận (Chấp nhận / Từ chối) & Đã gửi
    │   └── ProfileScreen.kt          # Cập nhật ảnh đại diện, thông tin cá nhân, giao diện Sáng/Tối, đăng xuất
    ├── theme/
    │   ├── Color.kt                  # Bảng màu Material 3 (#0B57D0 Light / #A8C7FA Dark, tương phản >= 4.5:1)
    │   ├── Type.kt                   # Hệ thống phân cấp chữ rõ ràng cho tiếng Việt
    │   └── Theme.kt                  # Thiết lập MaterialTheme & đồng bộ thanh trạng thái hệ thống
    ├── util/
    │   └── MarkdownLinkText.kt       # Phân tích cú pháp [Nhãn](https://...) & URL trần thành liên kết nhấn được
    └── viewmodel/
        ├── AuthViewModel.kt          # Quản lý phiên đăng nhập, đăng ký, giao diện và máy chủ
        └── MainChatViewModel.kt      # Quản lý trạng thái hội thoại, tin nhắn STOMP, bạn bè và hồ sơ
```

---

## 5. Các tính năng nổi bật đồng bộ với phiên bản Web

- **Nhắn tin & hiện diện thời gian thực**: Kết nối STOMP 1.2 tới `/ws-native`, gửi `heart-beat:10000,10000`, tự động kết nối lại khi rớt mạng và lắng nghe `/topic/presence`, `/topic/users/{username}`, `/topic/users/{username}/deletions` và `/topic/friendships/{username}`.
- **Định dạng liên kết thông minh**: Hỗ trợ cả cú pháp Markdown `[Tên hiển thị](https://example.com)` lẫn đường dẫn trần `https://...` ngay trong bong bóng chat bằng `LinkAnnotation.Url`.
- **Đính kèm đa phương tiện tách biệt**: Menu đính kèm tách rõ **Chọn gửi ảnh** (`PickVisualMedia(ImageOnly)`), **Chọn gửi video** (`PickVisualMedia(VideoOnly)`) và **Đính kèm tệp** (`OpenDocument`).
- **Quyền riêng tư khi tìm bạn**: Không liệt kê sẵn toàn bộ người dùng hệ thống; chỉ truy vấn `GET /api/users/search?keyword=...` khi người dùng chủ động nhập từ khóa.
