# Family Album

家庭相册电视播放系统。后端管理服务 + Android TV 自动轮播客户端。

## 项目结构

```
family-album/
├── server/          # Go 后端 (API + Web 管理界面)
├── android/         # Android TV 客户端 (Java, API 19+)
└── .sisyphus/       # 设计文档
```

## 后端 (server/)

Go + SQLite，单二进制部署，内嵌 Web 管理界面。

### 运行

```bash
cd server
go build -o family-album-server .
./family-album-server -port 8080 -uploads ./uploads -data ./data
```

访问 `http://localhost:8080` 打开管理界面。

### API

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | /api/photos/upload | 上传图片(multipart, field: photos) |
| GET | /api/photos | 获取已启用的图片列表 |
| GET | /api/photos/all | 获取全部图片 |
| DELETE | /api/photos/:id | 删除图片 |
| PUT | /api/photos/:id | 更新图片属性 |
| PUT | /api/photos/reorder | 批量排序 |
| GET | /api/settings | 获取播放设置 |
| PUT | /api/settings | 更新播放设置 |

## Android TV 客户端 (android/)

Java, minSdk 19, 零第三方依赖。

### 编译

需要 JDK 8 或 JDK 11 + Android SDK (API 28)。

```bash
cd android
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

### 使用

1. 安装 APK 到 Android TV 盒子
2. 首次启动输入后端服务器地址 (如 `http://192.168.1.100:8080`)
3. 自动进入全屏轮播

## 配置项

| 配置 | 默认值 | 说明 |
|------|--------|------|
| display_duration | 5000ms | 每张图片停留时间 |
| transition_duration | 1000ms | 切换动画时长 |
| play_order | sequential | 播放顺序 (sequential/random) |
| auto_sync_interval | 30000ms | TV 端同步间隔 |
| fit_mode | contain | 图片适配 (contain/cover/fit_width) |
