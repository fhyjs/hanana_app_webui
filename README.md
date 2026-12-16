# hanana_app_webui

`org.eu.hanana.reimu.app.mod.webui:app_webui` —— 把 webui 控制台（`org.eu.hanana.reimu.webui:webui`）接入 hanana App（hnnApp 模组体系）的模组。它在控制台里增加一个「页面」入口，自动列出各已加载模组的配置类，并用 JSONEditor 提供可视化编辑、保存与恢复默认。

当前版本：**1.0.5**（Gradle 版本号；`fabric.mod.json` 里的 `version` 字段仍是模板值 `1.0.0`，只是元数据）

## 核心功能

- **把 webui 钩进应用生命周期**：监听 hnnApp 模组加载器的事件，在应用初始化完成后创建 `WebUi` 实例并启动 HTTP 服务，退出时关闭。
- **配置类自动发现**：读取 `ModLoader` 中所有已加载模组的 `cfgCore.cfgCls`，通过 `/data/settings/wa/config_list.json` 暴露给前端。
- **配置可视化编辑**：`/data/settings/wa/config.json` 提供 `get` / `save` / `default` 三个动作；前端用 JSONEditor 展示配置内容，支持保存和恢复默认。
- **配置结构查询**：`/data/settings/wa/config_structure.json` 用反射给出某个配置类的公开字段与类型（包含嵌套配置类时递归展开）。
- **权限保护**：设置页面 `/static/cp/webui_app/pages/settings*` 需要权限等级 10 以上。
- **控制台扩展入口**：通过 webui 的模块 JS 机制注册 `/data/app/index.js`，首页加载后执行 `addNavButton(...)` 添加「页面」按钮。

## 工作方式与模块结构

- `fabric.mod.json` 的 `main` 入口是 `ModFabric`，它只输出一条 `webui is loaded!` 日志（`webui.mixins.json` 里声明的 `MixinModLoader` 目前是空实现，没有注入逻辑）。
- 真正的模组入口是 `ModMain`：使用 hnnApp 的 `@ModEntry(id = "webui_legacy", name = "webui")` 注册，由 hnnApp 模组加载器加载（因此 `fabric.mod.json` 里的 `custom.legacyMods` 也列了 `webui_legacy`）。
- 启动事件：

  | 事件 | 动作 |
  | --- | --- |
  | `PostInitModsEvent` | `ModLoader.regCfgCore("webui_legacy", new WebuiCfgCore())` 注册本模组的配置类 |
  | `AfterInfoEvent` | 用配置的端口创建 `WebUi`；抛出 `WebUiCreatedEvent`；挂载 4 个 handler；注册设置页权限规则（等级 10）；设置会话过期时间；`open(false)` |
  | `ExitEvent` | 抛出 `WebUiClosingEvent`；关闭 WebUi 与内部调度线程 |

- 两个事件类（`WebUiCreatedEvent(WebUi, int port)`、`WebUiClosingEvent`）放在 `event` 包，方便其它模组监听 WebUi 的创建与关闭。
- 额外提供 `WebuiCfgCore`：hnnApp `CfgCoreBase` 的子类，`init()` 中注册配置类 `WebuiCfgCore.Config`。

## 配置项（控制台设置）

`WebuiCfgCore.Config` 里的静态字段就是配置项，默认值：

| 字段 | 默认值 | 说明 |
| --- | --- | --- |
| `port` | `5160` | WebUi 监听端口；修改后需要重启应用才生效 |
| `session_expire_second` | `10800` | 会话过期时间（秒），默认 3 小时 |

- 配置类带 `@HasName("控制台设置")`，会显示在配置列表的中文名里。
- 配置类带 `@SaveProcessor(Config.Saver.class)`：保存或恢复默认后，`Saver.save()` 返回的提示文本会放进接口响应的 `msg` 字段（当前为「端口修改需要重启」）。
- 配置值保存在各个模组自己的 `cfgDir` 下，文件名是 `<配置类全限定名>.cfg`。

## HTTP 接口

### `GET /data/settings/wa/config_list.json`

返回已加载且注册了配置类的模组列表：

```json
[
  {
    "id": "webui_legacy",
    "name": "webui",
    "classes": [
      { "class": "org.eu.hanana.reimu.app.mod.webui.config.WebuiCfgCore$Config", "name": "控制台设置" }
    ]
  }
]
```

`name` 优先取配置类上的 `@HasName`，没有时用类名。

### `/data/settings/wa/config.json?id=<模组id>&class=<配置类全限定名>&action=<动作>`

| `action` | 说明 |
| --- | --- |
| `get` | 读取 `<cfgDir>/<配置类全限定名>.cfg` 的文本，返回 `{status:"success", data:"<配置 JSON 文本>"}` |
| `save` | 请求体是新的配置 JSON 文本；写入配置文件后调用 `mod.cfgCore.readCfgCls()` 与 `saveCfg()` 让配置生效；若该配置类有 `@SaveProcessor`，把提示放进 `msg` 返回 |
| `default` | 通过 ASM 解析配置类 `<clinit>` 中对 `public static` 非 `final` 字段的初始化值，回填到当前类并保存，然后把 `@SaveProcessor` 的提示放进 `msg` 返回 |

- 成功响应：`{"status":"success","msg":"..."}`；失败响应：`{"status":"error","msg":"<异常信息>"}`。
- `save` 失败时会把配置文件恢复为保存前的内容并重新加载配置类。
- `id` 或 `class` 不匹配（模组不存在、配置类不在该模组的 `cfgCls` 中）会返回 `status: "error"` 和中文错误信息。
- `id`、`class`、`action` 都从查询串读取；`save` 动作还会把请求体当作新的配置文本读取，`get` / `default` 不读请求体。GET 调用 `save` 时请求体为空，实际不可用，前端统一用 POST。

### `GET /data/settings/wa/config_structure.json?id=<模组id>&class=<配置类全限定名>`

返回配置类的公开字段结构：

```json
{
  "status": "success",
  "data": [
    { "port": "int" },
    { "session_expire_second": "long" }
  ]
}
```

顶层只遍历 `public static` 字段；字段值属于 hnnApp 的 `Datas.classList`（嵌套配置类）时递归展开为其字段数组，否则返回类型名（如 `int`、`java.lang.String`）。字段值为 `null` 时该接口会报错返回 `status: "error"`。

### `/data/app/index.js`

模块 JS 入口（`AppJsMainHandler`，继承 `AbstractModelJsEntryHandler`，`getName()` 返回 `app`）：请求会被跳转到 `static/cp/webui_app/assets/index.js`。因此它会以 `app` 的名字出现在 `/data/entries.json`，并在控制台首页被自动加载。

## 前端页面与静态资源

资源在 `src/main/resources/webui_app/` 下：

```
webui_app/
├── assets/
│   ├── index.js              # 模块入口脚本：加导航按钮 + 配置列表填充
│   ├── jsoneditor.min.js/.css # JSONEditor 编辑器
│   └── img/jsoneditor-icons.svg
└── pages/app/
    ├── pages.html            # 「页面」页面：配置列表挂载点（ul#links）
    └── settings/
        ├── common.html       # 单个配置的编辑器：读取 / 保存 / 恢复默认
        └── common_list.html  # 配置列表占位页
```

交互流程：

1. 控制台首页读取 `/data/entries.json`，加载 `/data/app/index.js`。
2. `index.js` 调用 `addNavButton("../webui_app/pages/app/pages.html", "页面")` 增加「页面」导航。
3. 在控制台的「设置」页面（`pages/settings.html`）被加载时，`index.js` 监听 iframe `load`，调用 `config_list.json` 把每个模组/配置类填进 `#links`，链接指向 `common.html?id=<模组id>&class=<配置类>`。
4. `common.html` 用 `config.json?action=get` 读取配置，JSONEditor 编辑后「保存」走 `action=save`，「恢复默认」走 `action=default`；结果用 SweetAlert 弹窗展示成功后刷新页面。

## 构建与发布

```bash
./gradlew build        # 编译 + 运行测试
./gradlew test         # 只跑测试
./gradlew publish -PlcUsername=<用户名> -PlcPassword=<密码>
```

- 坐标：`org.eu.hanana.reimu.app.mod.webui:app_webui:1.0.5`，发布到 `https://maven.hanana2.link:2053/releases`。
- 字节码目标 Java 21（`options.release = 21`）。
- 依赖仓库：aliyun、Maven Central、fabricmc、私服 `https://maven.hanana2.link:2053/releases`。
- 关键依赖：`org.eu.hanana.reimu.webui:webui:1.0.12`、`hanana-neoloader:1.0-SNAPSHOT`、`compileOnly app:1.0.1`（测试用 `app:1.0.1`）、Gson、Guava、Log4j 3.0.0-beta2、Netty/Reactor Netty、MySQL/SQLite 驱动、Mixin 0.17.3+mixin.0.8.7、asm 9.8、JUnit 5。
- 额外资源 `src/main/resources/webui_app/webui` 目前是空文件（占位）。

> 注意 `Util.java` 继承 webui 的 `core.Util`：因为 webui 1.0.12 新增了 `parseQueryParams(String)->Map<String,List<String>>`，同名不同返回类型会报错，本库把单值语义的解析方法改名为 `parseQueryParamsFlat(String)`；对外仍暴露 `getQueryParam(uri, key)` 和 `getQueryParams(uri)`（`Map<String,String>`）。

## 部署与使用

1. 前提：使用的是支持 hnnApp 模组加载器的 hanana App（`app` 依赖），且 mods 目录里同时存在 webui 库 jar。
2. 把构建出的 `hanana_app_webui-1.0.5.jar` 放进应用的 `mods` 目录（线上为 `/mnt/data/data/hanana/mods/`），与 webui jar 放一起，重启应用。
3. 启动日志应出现 `webui is loaded!`；WebUi 启动后浏览器访问 `http://<主机>:5160/`。
4. 首次使用若没配置数据库，任意非空账号可登录（见 webui 文档）；建议先到「设置 → 数据库」保存一个可用的数据库连接。
5. 在控制台首页进入「设置」页面，`#links` 会列出已发现的配置（如 `webui/控制台设置`），点进去即可编辑或恢复默认。
6. 端口与会话过期生效需要重启应用（端口）；会话过期即时生效。

## 测试

`src/test/java` 下是 JUnit 5 单元测试：

- `UtilTest`：`getQueryParam` / `getQueryParams` / `parseQueryParamsFlat` 的单参数、多参数、URL 解码、空查询串，以及两个已知限制（带 `=` 的值会被丢弃、`key=` 空值会被丢弃）。
- `WebuiCfgCoreTest`：默认端口 `5160`、默认会话过期 `10800`、`@HasName` 为运行时注解且值为「控制台设置」、`@SaveProcessor` 指向的 `Saver` 能实例化并返回「端口修改需要重启」。

## 注意事项

- 本模组的 `fabric.mod.json` 声明 `fabricloader >= 0.13.0`、`java >= 18`，许可证字段为 CC0-1.0；实际构建用 Java 21 字节码，请用 Java 21+ 运行。
- `ConfigHandler` 的 `default` 动作只重置在 `<clinit>` 里被赋值过的 `public static` 非 `final` 字段；如果一个静态字段没有显式初始化，它不会被这次重置覆盖。
- `ConfigHandler` 的 `save` 直接把请求体写入 `.cfg`；格式不对时依赖 `readCfgCls()` 抛异常并回滚，前端仍应以 JSON 格式提交。
- `ConfigStructureHandler` 在字段值为 `null` 时会抛异常，属于当前实现的已知边界。
- 如果要把本模组升到依赖 webui 1.0.14（含 `_` 内部字段过滤约定），修改 `build.gradle` 里的 webui 依赖版本即可，接口仍然兼容。
