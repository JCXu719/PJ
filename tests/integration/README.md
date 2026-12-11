# Integration Tests

跨模块和接口集成测试放在这里，按 `m1-seat`、`m2-classroom`、`m3-repair`、`d-rbac`、`d-space`、`d-notify-audit` 六个模块目录组织，当前为占位目录。

测试必须调用真实接口，不得 mock 掉被测模块的业务逻辑。Postman 集合同样放在本目录下。

`d-rbac` 已按契约完成真实接口手工联调（注册、登录、资料、密码、角色、删除、令牌失效），自动化用例与 Postman 集合待补。
