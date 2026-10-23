# Seed Data

幂等种子数据使用 Flyway repeatable migration，命名格式为：

```text
R__<description>.sql
```

种子数据只用于初始化稳定的基础数据，不在这里放业务测试数据。
