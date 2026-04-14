# Family Album - 家庭相册电视播放系统

## 项目概述

家庭相册系统，由后端管理服务和 Android TV 客户端组成。后端提供图片上传、播放配置管理和 Web 管理界面；TV 端连接后端 API，自动轮播相册图片。

## 硬约束

1. **Android TV 端必须支持 Android 4.4 (API 19)**
2. 后端 Web UI 必须简洁 — 最少 DOM 节点，无渐变色，功能完整
3. 单人使用，无需复杂权限体系

---

## 架构

```
┌─────────────────┐         HTTP/REST          ┌──────────────────┐
│   Android TV    │ ◄─────────────────────────► │   Backend Server │
│   (API 19+)     │   GET /api/photos           │   (Go + SQLite)  │
│   Java + View   │   GET /api/settings         │                  │
│                 │   GET /uploads/{file}        │   Web Admin UI   │
└─────────────────┘                             │   (embedded SPA) │
                                                └──────────────────┘
```

### 后端: Go + SQLite

**选型理由**:
- Go 编译单二进制，部署零依赖
- SQLite 无需外部数据库
- 标准库 `net/http` 足够，无需框架
- 静态文件内嵌(`embed`)，单文件部署

**目录结构**:
```
family-album/
├── server/
│   ├── main.go              # 入口
│   ├── go.mod
│   ├── handler/
│   │   ├── photo.go         # 图片 CRUD + 上传
│   │   ├── settings.go      # 播放设置 API
│   │   └── admin.go         # 管理页面路由
│   ├── model/
│   │   ├── db.go            # SQLite 初始化
│   │   ├── photo.go         # Photo model
│   │   └── settings.go      # Settings model
│   ├── web/                  # 前端静态文件 (embed)
│   │   ├── index.html        # 单页管理界面
│   │   ├── app.js            # 原生 JS，无框架
│   │   └── style.css         # 极简样式
│   └── uploads/              # 图片存储目录
├── android/
│   └── (Android TV 项目)
└── .sisyphus/
```

### Android TV: Java + 原生 View

**选型理由**:
- Android 4.4 = API 19，Kotlin 需要更高 minSdk 的标准库特性
- 纯 Java 兼容性最好
- 不用 Leanback 库（需要 API 17+ 但限制太多，且不需要复杂 TV UI）
- 自定义全屏 ImageView 轮播即可

**核心功能**:
- 启动后全屏播放图片
- 从后端拉取图片列表和播放配置
- 支持渐变切换动画（fadeIn/fadeOut）
- 后台定时同步配置变更
- 无需遥控器交互（纯自动播放）

---

## 数据模型

### photos 表
| 字段 | 类型 | 说明 |
|------|------|------|
| id | INTEGER PK | 自增 |
| filename | TEXT | 存储文件名 |
| original_name | TEXT | 原始文件名 |
| size | INTEGER | 文件大小(bytes) |
| width | INTEGER | 图片宽度 |
| height | INTEGER | 图片高度 |
| sort_order | INTEGER | 排序权重 |
| enabled | BOOLEAN | 是否参与播放 |
| created_at | DATETIME | 上传时间 |

### settings 表 (KV 结构)
| 字段 | 类型 | 说明 |
|------|------|------|
| key | TEXT PK | 配置键 |
| value | TEXT | 配置值(JSON) |

**预置配置项**:
| key | 默认值 | 说明 |
|-----|--------|------|
| display_duration | 5000 | 每张图片停留时间(ms) |
| transition_duration | 1000 | 切换动画时长(ms) |
| play_order | "sequential" | 播放顺序: sequential / random |
| auto_sync_interval | 30000 | TV 端同步间隔(ms) |
| fit_mode | "contain" | 图片适配: contain / cover / fit_width |

---

## API 设计

### 图片管理
```
POST   /api/photos/upload     上传图片(multipart)，支持多文件
GET    /api/photos             获取图片列表(播放用，只返回 enabled=true)
GET    /api/photos/all         获取全部图片(管理用)
DELETE /api/photos/:id         删除图片
PUT    /api/photos/:id         更新图片属性(enabled, sort_order)
PUT    /api/photos/reorder     批量更新排序
```

### 播放设置
```
GET    /api/settings           获取全部设置
PUT    /api/settings           批量更新设置
```

### 静态资源
```
GET    /uploads/:filename      图片文件访问
GET    /                       管理界面(SPA)
```

---

## Web 管理界面设计

**原则**: 原生 HTML + JS + CSS，无框架，无构建工具。极简 DOM，完整功能。

### 布局
```
┌────────────────────────────────────────────┐
│  Family Album                    [Settings]│  ← 顶栏，项目名 + 设置按钮
├────────────────────────────────────────────┤
│  [Upload Photos]                           │  ← 上传区域（拖拽 + 点击）
├────────────────────────────────────────────┤
│  ┌──────┐ ┌──────┐ ┌──────┐ ┌──────┐     │
│  │ img  │ │ img  │ │ img  │ │ img  │     │  ← 图片网格
│  │      │ │      │ │      │ │      │     │     每张图片: 缩略图 + 开关 + 删除
│  │ ☑ 🗑 │ │ ☑ 🗑 │ │ ☐ 🗑 │ │ ☑ 🗑 │     │
│  └──────┘ └──────┘ └──────┘ └──────┘     │
│  ┌──────┐ ┌──────┐                        │
│  │ img  │ │ img  │                        │
│  │ ☑ 🗑 │ │ ☑ 🗑 │                        │
│  └──────┘ └──────┘                        │
└────────────────────────────────────────────┘

Settings 弹窗:
┌────────────────────────────────┐
│  Settings                   ✕  │
│                                │
│  Display Duration    [5   ] s  │
│  Transition Duration [1   ] s  │
│  Play Order    [Sequential ▼]  │
│  Fit Mode      [Contain    ▼]  │
│  Sync Interval       [30  ] s  │
│                                │
│              [Save]            │
└────────────────────────────────┘
```

### 视觉风格
- 背景: `#f5f5f5`，卡片: `#ffffff`
- 文字: `#333`，次要: `#666`
- 主色: `#2563eb` (蓝色，仅按钮/开关)
- 危险色: `#dc2626` (删除)
- 无圆角过度(4px max)，无阴影过度(1px shadow)，无渐变
- 字体: system-ui
- 间距: 8px 基准网格

---

## Android TV 端设计

### 技术规格
- minSdkVersion: 19 (Android 4.4)
- targetSdkVersion: 28
- 语言: Java
- 网络: HttpURLConnection (无第三方库依赖)
- 图片加载: 自实现 LRU 缓存 + 异步加载（Android 4.4 不适合用 Glide 4.x）
- 构建: Gradle (AGP 4.x 兼容)

### 界面
- 单 Activity，全屏黑色背景
- 两个 ImageView 交替显示(双缓冲)实现平滑渐变
- 无 UI 控件，纯自动播放
- 首次启动显示服务器地址配置界面(简单 EditText)

### 配置存储
- SharedPreferences 存储服务器地址
- 运行时从服务器拉取播放设置

---

## 开发计划

### Phase 1: 后端核心 (server/)
1. Go 项目初始化，SQLite model 层
2. 图片上传/管理 API
3. 设置 API
4. Web 管理界面 (嵌入式 SPA)

### Phase 2: Android TV 客户端 (android/)
1. Android 项目初始化 (API 19)
2. 服务器配置界面
3. 图片加载和缓存
4. 全屏轮播播放器
5. 配置同步

### Phase 3: 联调与打包
1. 端到端测试
2. Go 二进制编译
3. APK 签名打包
