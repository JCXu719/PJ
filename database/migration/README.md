# Flyway Migrations

版本迁移脚本放在本目录，命名格式为：

```text
V<n>__<description>.sql
```

已经执行过的脚本不得修改或删除。当前 `V1__init_schema.sql` 已包含 D 公共层、M1、M2、M3 的全库 29 张表；后续结构变化新增更高版本脚本，并同步更新数据表设计文档。
