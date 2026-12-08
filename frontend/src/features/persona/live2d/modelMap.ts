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
  /** 模型缩放：不同模型原始画布差别很大，逐个调 */
  scale: number
  /** 垂直偏移（-1 ~ 1），用于把角色放进画框 */
  offsetY: number
  /** 该模型是否带口型参数，没有就只做动作 */
  hasMouthParam: boolean
}

const DEFAULT_MODEL: Live2DModelConfig = {
  key: 'avatar_01',
  name: '默认形象',
  modelPath: '/live2d/models/avatar_01/avatar_01.model3.json',
  scale: 1,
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