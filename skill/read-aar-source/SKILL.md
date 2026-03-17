---
name: read-aar-source
description: 通过 Android Studio MCP 读取 AAR/JAR 依赖库的源码。当需要分析的类不在代码仓库中、而是通过 AAR/JAR 依赖引入时使用。触发场景：用户要分析某个第三方/内部 SDK 类的实现逻辑或代码流程，但该类无法在本地代码仓库中通过 Grep/Glob 找到。
---

# 通过 AS MCP 读取 AAR/JAR 依赖库源码

使用 Android Studio MCP 工具读取依赖库源码（AS 自动优先 sources JAR，否则 Fernflower 反编译）。

---

## 使用步骤

```
# 1. 按类名关键词搜索，获取全限定类名
search_classes(keyword="RFWAppUtil")

# 2. 拿到全限定类名后获取源码
get_class_source(class_name="com.tencent.biz.richframework.util.RFWAppUtil")

# 3. 可选：列出方法列表
get_methods_of_class(class_name="com.tencent.biz.richframework.util.RFWAppUtil")
```

---

## 注意事项

- 需要 Android Studio 已开启且安装了 AS-MCP 插件（端口 8652）
- 若 MCP 不可用，提示用户启动 Android Studio 后重试
