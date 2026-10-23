# Backend

后端采用 Maven 多模块和模块化单体：

- `common`：跨模块共享契约和通用组件。
- `m1-seat`：M1 自习座位预约。
- `m2-classroom`：M2 整教室预约与审批。
- `m3-repair`：M3 物业报修。
- `app`：唯一启动模块。

当前只提供启动类和健康检查，业务功能需在对应需求与 ADR 确认后实现。

## Build

需要 JDK 17 和 Maven 3.9+：

```bash
mvn -f backend/pom.xml verify
```
