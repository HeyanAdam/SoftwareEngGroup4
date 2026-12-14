# Live2D 静态资源目录

> 当前默认数字人为 `models/student_hiyori` 的官方 Free Material 模型 Hiyori（青春学生气质，支持眨眼、口型、动作与眼神跟随）。
> `AvatarFallback.vue` 的校园学生 SVG 保留为 WebGL / Cubism Core / 模型加载失败时的降级形象。

数字人只在这里放两样东西，**都不进 npm 包**。

## 1. Cubism Core（必须自己下载）

```
public/live2d/core/live2dcubismcore.js
```

- 来源：Live2D 官方「Cubism SDK for Web」的 Core（当前入库的是 **Cubism Core 5.1.0**，
  取自 `https://cubism.live2d.com/sdk-web/cubismcore/live2dcubismcore.min.js`，重命名为 `.js`）；
- **不能**用公共 CDN 链接：Live2D 授权要求自行分发自托管；
- 版本必须与渲染引擎匹配：本项目用 `untitled-pixi-live2d-engine`，
  它要求 Core 带 `Live2DCubismCore.Memory.initializeAmountOfMemory`（Cubism 5 才有）。
  换成 Cubism 4 的旧 core 会报 `Failed to load model: TypeError ...`，模型能加载但不显示；
- 文件缺失时前端不会白屏 —— `live2d.runtime.ts` 探测失败会切到 `AvatarFallback` 静态形象，
  并在控制台给出 `缺少 Live2D 运行库` 的提示。

## 2. 模型（按 avatar_key 建目录）

```
public/live2d/models/avatar_01/haru_greeter_t03.model3.json
public/live2d/models/avatar_01/haru_greeter_t03.moc3
public/live2d/models/avatar_01/haru_greeter_t03.physics3.json
public/live2d/models/avatar_01/haru_greeter_t03.2048/texture_00.png
```

当前入库模型：**Haru greeter（Live2D 官方 Free Material，样例目录 `haru_greeter_pro_jp`）**，
24 个文件、约 3.4 MB，来自 npm 包 `live2dcubismcore@1.0.2` 内附的官方样例资源。

- 目录名与后端 `persona_setting.avatar_key` 一一对应，新增形象只加目录 + 在
  `src/features/persona/live2d/modelMap.ts` 的 `LIVE2D_MODELS` 里加一行；
- 官方 Free Material 可用于课程演示与个人项目，**商用形象需另外确认授权**；
- 单个模型纹理 2～5 MB，正式上线建议改成对象存储/部署挂载，不要长期堆在 git 里。

## 3. 模型需要满足的约定

| 项 | 要求 | 不满足时的表现 |
| --- | --- | --- |
| 动作组 | 至少有一个 `Idle`（或 `idle` / `Idle_00`） | 数字人静止不动，不报错 |
| 一次性动作 | 至少有一个 `Use`（当前 Haru 模型符合） | 说话/倾听和切换模式时只改参数、不播放互动动作 |
| 模式参数 | 需要眉毛、眼笑、嘴型、头部与身体角度参数 | 三种模式仍可通过文案和主色区分，但 Live2D 姿态差异会减弱 |
| 口型参数 | 需要 `ParamMouthOpenY` | 朗读时只做点头动作，嘴不动 |

## 4. 已知问题

Haru 的 `motion/haru_g_m07` 与 `haru_g_m22` 两个动作在 Cubism 5.1 core 下解析失败
（`TypeError: Cannot set properties of undefined (setting 'time')`），控制台会打一条
`Failed to load motion`，不影响其余动作与渲染。换模型时若出现同样日志，删掉这两个动作即可。
