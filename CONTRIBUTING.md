# 贡献与发布规范

本指南适用于 BetterBackup 的 Git 提交与 GitHub Release。仓库只版本化源码、资源、构建配置、文档和许可证；任何成品 JAR、构建输出或测试数据都不得提交。

## Commit Message 规范

提交信息遵循 [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/)，使用英文书写。格式如下：

```text
<type>(<scope>): <description>

[optional body]

[optional footer]
```

### 标题

- `<type>` 使用小写，取值限定为 `feat`、`fix`、`docs`、`refactor`、`perf`、`test`、`build`、`ci`、`chore`、`revert`。
- `<scope>` 可选；推荐使用 `backup`、`client`、`ui`、`mixin`、`compat`、`build`、`release`、`docs` 等小写模块名。
- `<description>` 使用祈使句，首字母小写（专有名词、类名与标识符除外），结尾不加句号，整行不超过 72 个字符。
- 破坏性变更使用 `<type>!:` 或 `<type>(<scope>)!:`，并在 footer 增加 `BREAKING CHANGE: <说明>`。
- 禁止使用 `update`、`fix bug`、`changes`、`修改了若干问题` 等含义不明确的标题。

示例：

```text
feat(client): add backup list rename action
fix(backup): reject ambiguous case-insensitive lookups
docs: document repository and release policy
chore(release): prepare 0.1.0
```

### 正文与 footer

- 标题与正文之间保留一个空行。
- 正文说明变更动机、行为和影响，不重复罗列文件名；建议每行不超过 72 个字符。
- 关联议题时在 footer 写 `Closes: #12` 或 `Refs: #12`。
- 破坏性变更的 footer 使用 `BREAKING CHANGE: ...`，并说明迁移方式。

示例：

```text
feat(client): add backup list rename action

Add a rename action for stored backups. Names are sanitized through the
vanilla helper and collisions receive an available-name suffix.

Refs: #12
```

### 提交纪律

- 一个提交只包含一个逻辑变更。
- 不要提交 `build/`、`.gradle/`、`Release/`、`work/`、`logs/`、测试存档或成品 JAR；Gradle Wrapper 所需的 `gradle/wrapper/gradle-wrapper.jar` 属于工具链例外。
- 发布前检查提交信息、实际变更与构建结果；不得在提交信息中声称未执行的测试已通过。

## Release 规范

### 版本号与标签

- 版本号使用语义化版本 `MAJOR.MINOR.PATCH`；`0.x` 阶段仍应避免在同一版本内改变已公开的行为。
- Git 标签使用带 `v` 前缀的完整版本号，例如 `v0.1.0`。使用带注释的标签，标签消息为 `BetterBackup 0.1.0`。
- GitHub Release 标题使用 `BetterBackup 0.1.0`，不带 `v` 前缀。
- 发布标签必须指向 `main` 上已完成检查和提交的版本，已发布的标签不得移动或重复使用。需要修正已发布内容时，发布新的补丁版本；仅修正 Release 页面文字时，应在说明中注明。
- 草稿阶段可以使用 Draft；尚不适合正式使用的版本应明确标记为 Pre-release。

发布前同步以下位置的版本号与产物名：

1. `build.gradle` 的 `version`；
2. `build.gradle` 中 `jar` 任务的 `archiveFileName`；
3. `src/main/resources/META-INF/neoforge.mods.toml` 的 `version`；
4. `README.md` 中的当前版本、下载文件名与构建产物名；
5. Git 标签、GitHub Release 标题和 Release 资产文件名。

当前产物命名格式为：

```text
betterbackup-<version>+neoforge-<minecraft-version>.jar
```

### 发布前检查

- 在标签对应的提交上核对发布流程：优先从干净状态重新构建；若沿用已有构建产物，必须确认其版本与源码版本一致、记录 SHA-256，并在验证信息中说明未重新构建。无论采用哪种方式，均须确认产物包含源码对应的类、`META-INF/neoforge.mods.toml`、`backup.mixins.json`、语言资源与 `LICENSE`。
- 核对 Minecraft、NeoForge 与 Java 的最低版本，确认与 `neoforge.mods.toml`、`build.gradle` 和 README 一致。
- 尽量在与发布环境一致的客户端中执行一次冒烟测试：创建、列出、加载、重命名与删除备份。若未执行游戏内测试，必须在 Release 的验证信息中明确说明，不得写成“已通过测试”。
- 记录发布 JAR 的 SHA-256，写入 Release 正文。
- 仓库中不得提交发布 JAR；产物仅作为 GitHub Release 资产上传。

### Release 正文结构

Release 正文使用中文，面向使用者，按以下顺序组织；没有内容的分类可以省略，但不得编造变更：

1. **概述**：一至两句话说明版本目的；破坏性变更放在最显眼的位置。
2. **兼容性**：Minecraft、NeoForge、Java 与运行侧要求。
3. **新增**：用户可感知的新功能。
4. **变更**：现有行为、界面或构建方式的调整。
5. **修复**：已修复的问题；只列真实存在的修复。
6. **已知限制**：仍存在的限制或未覆盖的场景。
7. **安装**：下载的资产名与安装位置。
8. **资产与校验**：资产文件名与 SHA-256。
9. **验证信息**：实际执行的构建、检查与测试；未执行的项目不得声称通过。
10. **许可证**：项目采用的许可证，以及发布产物中的许可证声明。

### 资产与归档

- GitHub Release 只附加当前版本的模组 JAR，并在 Release 正文中给出 SHA-256；不额外上传测试世界、日志、混淆映射或依赖 JAR。
- GitHub 自动生成的 Source code 压缩包无需手工上传，也不代表可安装的模组产物。
- Release 名称、资产名、标签与源码版本必须互相对应；旧版本 JAR 不得混入新版本 Release。
- 兼容性声明必须与 `neoforge.mods.toml` 的版本范围一致，不承诺未验证的 Minecraft 或 NeoForge 版本。

## 仓库内容边界

应提交：

- `src/` 下的 Java 源码与资源；
- `build.gradle`、`settings.gradle`、`gradle.properties`；
- README、贡献/发布规范与其他项目文档；
- `LICENSE` 与相关许可证声明；
- `.gitignore`、`.gitattributes` 等仓库配置。

不得提交：

- 成品 JAR、`build/`、`.gradle/`、`Release/`、`work/`、`logs/`（Gradle Wrapper 工具链除外）；
- 测试世界、备份 ZIP、日志与个人环境配置；
- 任何无法从源码审查的二进制产物。

## 文档与问题报告

- 功能、命令、兼容性或限制发生变化时，同步更新 README。
- 提交问题报告时提供模组版本、Minecraft 与 NeoForge 版本、Java 版本、复现步骤及相关日志；请先移除个人信息与存档内容。

## 许可证

本项目采用 MIT License，完整条款见 [LICENSE](LICENSE)。发布 JAR 应在根目录包含 `LICENSE`，并在 `neoforge.mods.toml` 中声明 `MIT`。
