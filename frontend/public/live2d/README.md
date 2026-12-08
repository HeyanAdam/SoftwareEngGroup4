# Live2D 静态资源目录

数字人只在这里放两样东西，**都不进 npm 包**。

## 1. Cubism Core（必须自己下载）

```
public/live2d/core/live2dcubismcore.js
```

- 来源：Live2D 官方「Cubism SDK for Web」，解压后把 `Core/live2dcubismcore.js` 放到上面这个路径；
- **不能**用公共 CDN 链接，也不要用 npm 包：Live2D 授权要求自行分发自托管；
- 文件缺失时前端不会白屏 —— `live2d.runtime.ts` 探测失败会切到 `AvatarFallback` 静态形象，
  并在控制台给出 `缺少 Live2D 运行库` 的提示。

## 2. 模型（按 avatar_key 建目录）

```
public/live2d/models/avatar_01/avatar_01.model3.json
public/live2d/models/avatar_01/avatar_01.moc3
public/live2d/models/avatar_01/avatar_01.physics3.json
public/live2d/models/avatar_01/avatar_01.2048/texture_00.png
```

- 目录名与后端 `persona_setting.avatar_key` 一一对应，新增形象只加目录 + 在
  `src/features/persona/live2d/modelMap.ts` 的 `LIVE2D_MODELS` 里加一行；
- 课程演示可直接用官方 Free Material 模型（如 Hiyori），**商用形象需另外确认授权**；
- 单个模型纹理约 2～5 MB，建议不要直接塞进 git，改成部署时挂载或用对象存储。

## 3. 模型需要满足的约定

| 项 | 要求 | 不满足时的表现 |
| --- | --- | --- |
| 动作组 | 至少有一个 `Idle`（或 `idle` / `Idle_00`） | 数字人静止不动，不报错 |
| 一次性动作 | 建议有 `TapBody` 或 `Flick` | 说话/倾听时只改参数 |
| 表情 | 建议 `scholar` / `gentle` / `strict` 三套 | 表情不切换，模式仍靠文案与主色区分 |
| 口型参数 | 需要 `ParamMouthOpenY` | 朗读时只做点头动作，嘴不动 |