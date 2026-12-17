/**
 * 择校模块类型（成员丁，契约 §6.3）。
 *
 * 后端「缺数据置 null」，所以数值字段一律 `number | null`，
 * 页面统一用 `—` 展示，不用 0 冒充真实分数线。
 */

export interface PageResult<T> {
  items: T[]
  total: number
}

export type SchoolLevel = '985' | '211' | '双一流' | '普通' | string
export type DegreeType = 'ACADEMIC' | 'PROFESSIONAL'

/**
 * 分数线口径。后端按来源区分，前端必须分开措辞，不能把学校门类线写成「院线」：
 * RETEST 院系复试线 / SCHOOL 学校门类线 / NATIONAL 国家线 / null 未收录。
 */
export type LineType = 'RETEST' | 'SCHOOL' | 'NATIONAL'

export const LINE_TYPE_LABEL: Record<LineType, string> = {
  RETEST: '院系复试线',
  SCHOOL: '学校门类线',
  NATIONAL: '国家线',
}

export interface SchoolSummary {
  id: number
  name: string
  province: string
  city: string | null
  level: string | null
  schoolType: string | null
  intro: string | null
  majorNames: string[]
  minRetestLine: number | null
  latestYear: number | null
  nationalLine: number | null
  followsNationalLine: boolean
  lineType: LineType | null
}

export interface AdmissionStat {
  year: number
  plannedEnrollment: number | null
  applicants: number | null
  admitCount: number | null
  retestLine: number | null
  nationalLine: number | null
  lowestAdmittedScore: number | null
  avgAdmittedScore: number | null
  sourceUrl: string | null
  ratio: number | null
  lineType: LineType | null
}

export interface SchoolMajor {
  id: number
  schoolId: number
  schoolName: string
  province: string | null
  level: string | null
  majorCode: string | null
  majorName: string
  degreeType: DegreeType
  collegeName: string | null
  examSubjects: string | null
  admissionStats: AdmissionStat[]
}

export interface SchoolDetail {
  id: number
  name: string
  province: string
  city: string | null
  level: string | null
  schoolType: string | null
  intro: string | null
  majors: SchoolMajor[]
}

export interface MajorCompare {
  schoolMajorId: number
  schoolId: number
  schoolName: string
  province: string | null
  city: string | null
  level: string | null
  majorCode: string | null
  majorName: string
  degreeType: DegreeType
  latestYear: number | null
  retestLine: number | null
  nationalLine: number | null
  plannedEnrollment: number | null
  admitCount: number | null
  applicants: number | null
  lowestAdmittedScore: number | null
  avgAdmittedScore: number | null
  ratio: number | null
  sourceUrl: string | null
  lineType: LineType | null
}

export interface TrendPoint {
  year: number
  retestLine: number | null
  nationalLine: number | null
  admitCount: number | null
  applicants: number | null
  ratio: number | null
}

export type EvaluationLevel = '冲' | '稳' | '保' | null

export interface SchoolEvaluation {
  level: EvaluationLevel
  reasons: string[]
  risks: string[]
  /** 固定为「规则评估，非上岸概率」，页面必须原样展示 */
  basis: string
}

export interface SchoolQuery {
  keyword?: string
  province?: string
  level?: string
  majorName?: string
  minScore?: number | null
  page?: number
  size?: number
}

export const DEGREE_LABEL: Record<DegreeType, string> = {
  ACADEMIC: '学硕',
  PROFESSIONAL: '专硕',
}

export const EVALUATION_META: Record<
  Exclude<EvaluationLevel, null>,
  { label: string; tone: 'rush' | 'steady' | 'safe'; hint: string }
> = {
  冲: { label: '冲', tone: 'rush', hint: '低于近三年院线均分 10 分以上' },
  稳: { label: '稳', tone: 'steady', hint: '在近三年院线均分 −10 ~ +20 之间' },
  保: { label: '保', tone: 'safe', hint: '高于近三年院线均分 20 分以上' },
}

/** 数值兜底展示：null / undefined 一律「—」，避免把空值当 0 分 */
export function dash(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : String(value)
}
