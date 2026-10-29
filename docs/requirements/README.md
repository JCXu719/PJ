# 需求文档

## 目录用途

本目录集中维护校园资源服务平台的业务需求，包括 M1、M2、M3、D 公共层及跨模块集成的功能范围、业务规则、验收标准和待确认事项，为需求评审、设计、开发和测试提供统一依据。


## 目录结构

```text
docs/requirements/
├── README.md
├── modules/                # M1、M2、M3 业务需求
│   ├── m1-reserve.md
│   ├── m2-classroom.md
│   └── m3-repair.md
├── common-layer/           # D 公共层需求
│   ├── space-seat.md
│   ├── rbac-auth.md
│   └── notify-audit.md
└── integrations/           # 模块间及模块与公共层的集成要求
    ├── m1-reserve-integration.md
    ├── m2-classroom-intergration.md
    └── m3-repair-integration.md
```

| 目录 | 内容 |
| --- | --- |
| `modules/` | 各业务模块的职责、功能清单、验收标准和核心业务流程。 |
| `common-layer/` | D 公共层共享能力的职责、功能清单、验收标准和核心业务流程。 |
| `integrations/` | 跨模块协作关系、触发场景、处理流程及集成边界要求。 |

