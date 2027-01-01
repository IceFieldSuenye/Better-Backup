# BetterBackup

BetterBackup 是面向 Minecraft 26.3 的 NeoForge 客户端模组，为单人世界提供原版 ZIP 备份的创建、命名、列表管理、加载、重命名与删除功能。当前版本为 **0.1.0**。

成品 JAR 仅通过 [GitHub Releases](https://github.com/IceFieldSuenye/Better-Backup/releases) 分发，不在Curseforge与Modrinth上发布。问题反馈与功能建议请提交至 [GitHub Issues](https://github.com/IceFieldSuenye/Better-Backup/issues)。

## 兼容性

| 项目 | 要求 |
| --- | --- |
| Minecraft | 26.3（模组元数据范围为 `[26.3, 26.4)`） |
| NeoForge | 26.3.0.119 或更高 |
| Java | 25 |
| 运行环境 | 客户端，仅单人世界（集成服务器） |

本项目不提供专用服务器支持。单人世界开放局域网联机时，备份命令会被拒绝；需要先关闭局域网联机。
注意：本Mod当前仅支持Minecraft 26.3版本。

## 功能

- **命名创建**：在编辑世界界面创建备份或执行无参数的 `/backup` 时先进入命名界面。名称留空使用原版默认名称；`.zip` 会自动追加；非法字符与重名由原版名称工具处理。
- **编辑世界入口**：编辑世界界面原有的备份创建操作进入命名界面；原版“打开备份文件夹”按钮由“备份列表”替代，列表内仍保留“打开备份文件夹”。
- **命令创建**：支持 `/backup`、`/backup new` 与 `/backup latest`。`/backup latest` 在替换当前最新备份前要求确认。
- **备份列表**：显示当前世界的备份，包含世界图标、文件名、大小、修改时间和“最新”标记；支持分页。
- **列表操作**：可在列表中加载、重命名、删除备份，或打开备份文件夹。加载与删除前均显示确认界面。
- **加载保护**：加载备份前可选择先备份当前存档；该选项默认不勾选。
- **界面与提示**：提供英文与简体中文文本；游戏内备份创建成功后，聊天消息中的备份文件名可点击并在系统文件管理器中定位。

## 命令

| 命令 | 行为 |
| --- | --- |
| `/backup` | 打开命名界面，创建当前世界的备份 |
| `/backup new <name>` | 以指定名称创建备份 |
| `/backup latest <name>` | 创建备份并替换当前最新备份；执行前显示确认界面 |
| `/backup list` | 打开当前世界的备份列表 |
| `/backup load` | 打开当前世界的备份列表 |
| `/backup load <name>` | 加载指定名称的备份；`<name>` 支持 Tab 补全 |
| `/backup remove <name>` | 删除指定名称的备份；执行前显示确认界面 |

命令注册在客户端，只在存在单人集成服务器时启用，不需要权限等级。一次只能执行一个备份相关流程；已有流程进行中时会提示操作忙碌。

### 名称规则

- 名称可带空格；命令参数中的 `.zip` 后缀会被移除，写入时再自动追加。
- 创建或重命名备份时，名称先按原版 `FileUtil` 规则清理非法字符；重名时会使用原版可用名称处理，可能追加数字后缀。
- 名称留空时：新建流程使用原版默认名称，列表重命名流程保留当前名称。`/backup new`、`/backup latest` 与 `/backup remove` 的参数清理后为空时会被拒绝；`/backup load` 无名称或清理后为空时打开备份列表。
- 按名称查找时先匹配完整名称，再尝试唯一的大小写不敏感匹配；匹配到多个备份时会报错，并提示使用 `/backup list` 查看完整名称。
- “最新备份”按当前世界 ZIP 文件的修改时间排序，修改时间最新者视为最新；“最新”是计算出的标记，不是特殊文件名。

## 备份位置与格式

备份保存在游戏的备份目录，默认是游戏目录下的 `backups` 文件夹（通常为 `.minecraft/backups`），由原版存储接口定位。

- 列表只显示 ZIP 内包含当前世界文件夹根目录的备份，不显示其他世界的备份。
- 备份采用原版 ZIP 布局：文件位于 `<世界文件夹名>/` 之下，写入时跳过 `session.lock`。
- 游戏内命令创建会等待世界暂停并完成保存，在后台线程写入 ZIP；先在该备份目录中写入临时文件，校验通过后再在同一目录内重命名或替换为正式 ZIP。
- 恢复时只提取备份中的 `<世界文件夹名>/` 内容，跳过 `session.lock`，并校验 `level.dat`；可选的安全备份在解压成功后、替换当前世界前创建。
- 加载时会先关闭当前世界或世界访问句柄，再在临时目录完成解压和校验，最后切换世界目录并重新打开恢复后的世界。恢复过程中出现错误会尽量保留原存档目录。

## 已知限制

- 不支持自动定时备份、启动时自动备份或云同步。
- 不适用于专用服务器；多人服务器与开放局域网的单人世界不在支持范围内。
- 没有配置文件或游戏内设置界面。
- 列表只按 ZIP 条目首段路径是否等于当前世界文件夹名进行过滤；根目录段不匹配的归档不会出现，内部布局异常但根目录段匹配的归档仍可能显示，并在加载时校验失败。

## 安装

1. 为 Minecraft 26.3 安装 NeoForge 26.3.0.119 或更高版本，并使用 Java 25。
2. 从 [Releases](https://github.com/IceFieldSuenye/Better-Backup/releases) 下载 `betterbackup-0.1.0+neoforge-26.3.jar`。
3. 将 JAR 放入游戏目录的 `mods` 文件夹并启动客户端。

## 从源码构建

当前仓库没有 Gradle Wrapper，构建环境使用 JDK 25 与 Gradle 9.5.0。构建需要本机安装 Minecraft 26.3 与 NeoForge 26.3.0.119。

`build.gradle` 直接读取 `mcHome` 指向的 Minecraft 目录中的版本清单和依赖 JAR，并额外加入 `minecraft-client-patched-26.3.0.119.jar` 与 `neoforge-26.3.0.119-universal.jar`。`mcHome` 当前是开发机的绝对路径；在其他机器构建前，需要将它改为本机的游戏目录。

```text
gradle build
```

构建产物为 `build/libs/betterbackup-0.1.0+neoforge-26.3.jar`。`build/` 与成品 JAR 均被忽略，不会进入 Git；`.gitignore` 仅保留 Gradle Wrapper 所需 JAR 的例外规则。

提交信息遵循 Conventional Commits，版本标签、Release 正文、资产命名与校验信息同样有明确规范；完整要求见 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 许可

本项目采用 [MIT License](LICENSE)。`src/main/resources/META-INF/neoforge.mods.toml` 中的许可证字段同步声明为 `MIT`，当前 0.1.0 的发布 JAR 根目录也包含 `LICENSE`。
