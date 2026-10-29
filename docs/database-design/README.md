# 数据库设计

## 目录用途

本目录维护校园资源服务平台的数据库表设计，说明业务模块和 D 公共层的表结构、字段约束、表间关系及事务边界，为数据库实现、测试和评审提供依据。


## 目录结构

```text
docs/database-design/
├── README.md
├── modules/                # M1、M2、M3 的数据库表设计
│   ├── m1-reserve-table-design.md
│   ├── m2-classroom-table-design.md
│   └── m3-repair-table-design.md
└── common-layer/           # D 公共层的数据库表设计
    ├── space-seat-table-design.md
    ├── rbac-auth-table-design.md
    └── notify-audit-table-design.md
```

| 目录 | 内容 |
| --- | --- |
| `modules/` | 各业务模块的数据表、字段约束、表间关系和事务边界。 |
| `common-layer/` | D 公共层共享能力的数据表及相关约束。 |
