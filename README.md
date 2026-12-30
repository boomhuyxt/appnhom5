# appnhom5 · CineVault Desktop Client

Ứng dụng khách **Java Swing (JDK 17 · NetBeans Ant)** của Nhóm 5 dùng để đăng nhập vào hệ thống CineVault Transfer, chat hai chiều với Server, xem danh sách phim `.vault`, yêu cầu mã xem phim 6 chữ số trong Hộp thư, nhận luồng phim qua **HTTP** hoặc **TCP trực tiếp**, xác thực bản quyền qua **RMI**, kiểm tra toàn vẹn **CRC32** và phát trực tiếp tệp MP4/MKV bằng trình phát mặc định trên máy.

| Form đăng nhập (`frmDangNhap`) | Kho phim & Hộp thư (HTTP `:3060`) | Kết nối TCP trực tiếp (`:9999`) |
| :---: | :---: | :---: |
| ![Đăng nhập](docs/dang-nhap.png) | ![Hộp thư HTTP](docs/hop-thu.png) | ![Hộp thư TCP](docs/tcp.png) |

*(Mã 6 chữ số trong ảnh chỉ mang tính minh họa cho một phiên kiểm thử và đã hết hiệu lực.)*

---

## 1. Cách build và chạy ứng dụng

Yêu cầu: **JDK 17 trở lên** và bộ dịch vụ `webnhoms5` đang chạy trên Docker (`http://localhost:3060/` và `127.0.0.1:9999`).

### Chạy trong Apache NetBeans
1. Mở project `appnhom5` trong NetBeans, chọn nền tảng **JDK 17+**.
2. Nhấn **F6** (*Run Project*). Lớp khởi chạy mặc định là `nhóm5.app.Nhóm5App`, mở giao diện `frmDangNhap` (có kèm tệp thiết kế NetBeans `frmDangNhap.form`).

### Build và chạy bằng dòng lệnh (PowerShell)
```powershell
Set-Location -LiteralPath 'C:\DulieuoD\DALTM\appnhom5'
& 'C:\netbeans\extide\ant\bin\ant.bat' clean jar
java -jar 'dist\nh_m5_app.jar'
```

---

## 2. Hướng dẫn sử dụng

1. **Đăng nhập (`frmDangNhap`):**
   - Nhập tên đăng nhập (`root` hoặc tài khoản Client được quản trị viên tạo từ Excel ở mục **Nhân sự & tài khoản** trên web `http://localhost:3060/#cau2`) và mật khẩu tương ứng.
   - Ô **Máy chủ** mặc định là `http://localhost:3060/` (chế độ HTTP qua `/movie-tcp`). Có thể đổi sang `127.0.0.1:9999` để kết nối **Socket TCP trực tiếp** tới `TcpKeyLogServer`.
   - Bấm **Đăng nhập** (hoặc nhấn Enter). Sai mật khẩu sẽ báo lỗi ngay trên form mà không đóng cửa sổ.
2. **Xem phim (`MovieFrame`):**
   - Chọn phim trong **Kho phim** (ví dụ `sample_cinevault`) và bấm **Gửi yêu cầu xem phim**.
   - Chọn thư mới nhận trong **Hộp thư**, bấm **Sao chép** mã 6 chữ số rồi dán vào ô **Nhập mã** và bấm **Xem phim**.
   - Server kiểm tra mã theo đúng phim và thư, gọi RMI `CopyrightService.sayHello()`, truyền gói phim kèm thông tin giải mã; `MovieClient` đọc khối 100 byte, tính và đối chiếu **CRC32**, gửi phản hồi `ACK` (hoặc `NACK` nếu hỏng gói) rồi mở tệp tạm trong `phim_tam/` bằng trình phát mặc định.
3. **Chat với Server (`frmChat`)**
   - Bấm **Chat với Server** cạnh nút **Tải lại** để mở cửa sổ chat riêng (`frmChat`). Nhập một dòng tối đa 500 ký tự rồi nhấn **Enter** hoặc bấm **Gửi**. Có thể dùng song song với cửa sổ kho phim; bấm **Về kho phim** hoặc nút đóng để ẩn cửa sổ chat. Nếu Server nhắn khi cửa sổ chat đang ẩn hoặc thu nhỏ, nút chat trên `MovieFrame` sẽ báo số tin mới.
   - Có thể chạy trực tiếp tệp `frmChat.java` trong NetBeans (**Shift+F6**) để mở form chat độc lập và bấm **Đăng nhập để chat**.
   - Trên [web Server](http://localhost:3060/#chat), mở **Chat với Client** bằng mật khẩu root của CineVault. Chọn đúng tên và mã tài khoản để trả lời. Server có thể nhắn trước ngay khi Client đăng nhập.
   - Cuộc trò chuyện gắn với tài khoản đã xác thực. Máy chủ TCP giữ tối đa 100 tin gần nhất mỗi cuộc trò chuyện trong RAM. Lịch sử mất khi khởi động lại máy chủ TCP.
   - Để kết nối trực tiếp tới Server trên máy này, có thể mở app bằng lệnh dưới đây. Ô **Máy chủ** sẽ điền sẵn địa chỉ.

   ~~~powershell
   java -jar dist/nh_m5_app.jar 127.0.0.1:9999
   ~~~

   ![Màn hình Client nhận và gửi tin cho Server](docs/chat-client.png)

4. **Đăng xuất & Làm mới**
   - Bấm **Tải lại** để đồng bộ kho phim mới nhất.
   - Bấm **Đăng xuất** để gửi lệnh `MOVIE|LOGOUT|<token>` hủy phiên trên máy chủ và quay lại form `frmDangNhap`.

---

## 3. Cấu trúc mã nguồn

```text
appnhom5/
├── src/
│   ├── com/cinevault/net/
│   │   └── MovieClient.java       # Giao tiếp HTTP (/movie-tcp) & TCP (:9999), đăng nhập, chat, CRC32, giải mã 100B
│   └── nhóm5/app/
│       ├── Nhóm5App.java          # Điểm khởi chạy ứng dụng Swing
│       ├── frmDangNhap.java/.form # Form đăng nhập (thiết kế NetBeans)
│       ├── MovieFrame.java        # Cửa sổ Kho phim, Hộp thư, nút mở chat và đăng xuất
│       ├── frmChat.java/.form     # Form chat tách riêng (mở từ MovieFrame hoặc chạy độc lập)
│       ├── ChatPanel.java         # Nội dung chat với Server, tự nhận tin và báo tin mới
│       └── View.java              # Giao diện tối và biểu tượng vẽ bằng Java2D
├── integration/
│   └── MovieFlowTest.java         # Kiểm thử tích hợp toàn luồng (HTTP/TCP, sai mật khẩu, sai key, sai CRC32)
├── docs/                          # Ảnh chụp giao diện, gồm cả chat-client.png
├── build.xml                      # Tập lệnh build Apache Ant (NetBeans)
└── dist/nh_m5_app.jar             # Tệp JAR thực thi sau khi build
```

---

## 4. Chạy kiểm thử tích hợp (`MovieFlowTest`)

Đặt `appnhom5` và `webnhoms5` cạnh nhau (sau khi đã chạy `mvn clean verify` ở `webnhoms5` và `ant clean jar` ở `appnhom5`):

```powershell
Set-Location -LiteralPath 'C:\DulieuoD\DALTM\appnhom5'
$env:RMI_HOST = '127.0.0.1'
$env:RMI_PORT = '29657'
$env:RMI_AUTO_START = 'true'
New-Item -ItemType Directory -Force -Path 'build\integration' | Out-Null
$cp = "..\webnhoms5\target\cinevault-transfer-1.0.jar;..\webnhoms5\target\lib\*;dist\nh_m5_app.jar"
javac -encoding UTF-8 --release 17 -d build\integration -cp $cp integration\MovieFlowTest.java
java "-Dfile.encoding=UTF-8" -cp "build\integration;$cp" com.cinevault.cau4.MovieFlowTest
```

Bài kiểm thử khởi chạy `TcpKeyLogServer` và cầu HTTP trên cổng trống cục bộ (không ảnh hưởng dữ liệu chính) để kiểm tra đăng nhập/đăng xuất, từ chối phiên hết hạn, sai mật khẩu, sai key, key chéo thư, đổi/xóa tệp, ngắt kết nối, sai CRC32 (`NACK`), đối chiếu từng byte MP4 nhận về và đảm bảo không ghi mật khẩu vào `server_log.txt`.
