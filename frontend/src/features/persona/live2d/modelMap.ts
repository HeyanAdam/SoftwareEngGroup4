/**
 * avatar_key → Live2D 模型配置
 *
 * 后端 persona_setting.avatar_key 只存标识（如 avatar_01），
 * 模型文件是前端静态资源，放在 public/live2d/models/<avatarKey>/ 下。
 * 新增形象只加一行配置，不动表结构（B 文档 5.3 节）。
 */

export interface Live2DModelConfig {
  key: string
  /** 展示名，出现在形象设置里 */
  name: string
  /** model3.json 相对路径（public 下） */
  modelPath: string
  /** 在「整模完整放进画框」基础上的额外放大，1 表示刚好装下 */
  scale: number
  /** 向上偏移比例（0 = 底部对齐），用来把人物抬出画框下沿 */
  offsetY: number
  /** 该模型是否带口型参数，没有就只做动作 */
  hasMouthParam: boolean
}

const DEFAULT_MODEL: Live2DModelConfig = {
  key: 'avatar_01',
  name: 'Haru（Live2D 官方样例）',
  modelPath: '/live2d/models/avatar_01/haru_greeter_t03.model3.json',
  // 1 = 整模刚好吃满画框；Haru 的脚贴下沿，略微收一点避免被裁
  scale: 0.96,
  offsetY: 0,
  hasMouthParam: true,
}

export const LIVE2D_MODELS: Record<string, Live2DModelConfig> = {
  avatar_01: DEFAULT_MODEL,
}

export function resolveModelConfig(avatarKey: string | undefined): Live2DModelConfig {
  if (!avatarKey) return DEFAULT_MODEL
  return LIVE2D_MODELS[avatarKey] ?? { ...DEFAULT_MODEL, key: avatarKey }
}

/** Cubism Core 必须自托管（Live2D 授权要求，不能走 public CDN） */
export const CUBISM_CORE_PATH = '/live2d/core/live2dcubismcore.js'

