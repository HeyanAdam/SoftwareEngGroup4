// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia, type Pinia } from 'pinia'
import ElementPlus, { ElInput, ElSkeleton, ElTag } from 'element-plus'
import { nextTick } from 'vue'
import AppAsyncState from '../AppAsyncState.vue'
import AppEmptyState from '../AppEmptyState.vue'
import AppErrorState from '../AppErrorState.vue'
import AppPageHeader from '../AppPageHeader.vue'
import AppPermissionButton from '../AppPermissionButton.vue'
import AppSearchInput from '../AppSearchInput.vue'
import AppSectionCard from '../AppSectionCard.vue'
import AppStatusTag from '../AppStatusTag.vue'
import { useAuthStore } from '../../../app/stores/auth'

let pinia: Pinia

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
})

afterEach(() => {
  vi.useRealTimers()
  localStorage.clear()
})

function plugins() {
  return { plugins: [pinia, ElementPlus] }
}

describe('AppStatusTag', () => {
  it('按语义类型渲染标签并显示文案', () => {
    const wrapper = mount(AppStatusTag, {
      props: { type: 'danger', label: '失败' },
      global: plugins(),
    })

    expect(wrapper.text()).toContain('失败')
    expect(wrapper.findComponent(ElTag).props('type')).toBe('danger')
  })

  it('未传文案时渲染默认插槽', () => {
    const wrapper = mount(AppStatusTag, {
      props: { type: 'success' },
      slots: { default: '已发布' },
      global: plugins(),
    })

    expect(wrapper.text()).toContain('已发布')
  })
})

describe('AppEmptyState', () => {
  it('渲染标题、说明与操作按钮插槽', () => {
    const wrapper = mount(AppEmptyState, {
      props: { title: '暂无数据', description: '换个筛选条件试试' },
      slots: { actions: '<button class="custom-action">去添加</button>' },
    })

    expect(wrapper.text()).toContain('暂无数据')
    expect(wrapper.text()).toContain('换个筛选条件试试')
    expect(wrapper.find('.custom-action').exists()).toBe(true)
  })
})

describe('AppErrorState', () => {
  it('展示错误信息并在点击重试时抛出事件', async () => {
    const wrapper = mount(AppErrorState, {
      props: { message: '网络异常，请稍后再试' },
      global: plugins(),
    })

    expect(wrapper.text()).toContain('网络异常，请稍后再试')

    await wrapper.find('button').trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(1)
  })

  it('关闭重试按钮时只展示错误文案', () => {
    const wrapper = mount(AppErrorState, {
      props: { message: '加载失败', showRetry: false },
      global: plugins(),
    })

    expect(wrapper.find('button').exists()).toBe(false)
  })
})

describe('AppAsyncState 四种状态', () => {
  it('loading 时渲染骨架屏，不渲染内容插槽', () => {
    const wrapper = mount(AppAsyncState, {
      props: { loading: true },
      slots: { default: '<p class="content">内容</p>' },
      global: plugins(),
    })

    expect(wrapper.findComponent(ElSkeleton).exists()).toBe(true)
    expect(wrapper.find('.content').exists()).toBe(false)
  })

  it('error 时渲染错误态并透传重试事件', async () => {
    const wrapper = mount(AppAsyncState, {
      props: { error: '请求失败' },
      global: plugins(),
    })

    expect(wrapper.text()).toContain('请求失败')

    await wrapper.find('button').trigger('click')
    expect(wrapper.emitted('retry')).toHaveLength(1)
  })

  it('empty 时渲染空态与自定义操作', () => {
    const wrapper = mount(AppAsyncState, {
      props: { empty: true, emptyTitle: '暂无记录' },
      slots: { 'empty-actions': '<button class="empty-action">新建</button>' },
      global: plugins(),
    })

    expect(wrapper.text()).toContain('暂无记录')
    expect(wrapper.find('.empty-action').exists()).toBe(true)
  })

  it('正常状态渲染内容插槽', () => {
    const wrapper = mount(AppAsyncState, {
      slots: { default: '<p class="content">内容</p>' },
      global: plugins(),
    })

    expect(wrapper.find('.content').exists()).toBe(true)
  })
})

describe('AppSearchInput', () => {
  it('输入触发 v-model 更新，防抖后触发搜索', async () => {
    vi.useFakeTimers()
    const wrapper = mount(AppSearchInput, {
      props: { modelValue: '', debounce: 300 },
      global: plugins(),
    })

    wrapper.findComponent(ElInput).vm.$emit('update:modelValue', '红黑树')
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual(['红黑树'])
    expect(wrapper.emitted('search')).toBeUndefined()

    vi.advanceTimersByTime(300)
    expect(wrapper.emitted('search')?.[0]).toEqual(['红黑树'])
  })

  it('回车立即提交并跳过防抖', async () => {
    vi.useFakeTimers()
    const wrapper = mount(AppSearchInput, {
      props: { modelValue: '动态规划', debounce: 300 },
      global: plugins(),
    })

    await wrapper.find('input').trigger('keyup.enter')
    expect(wrapper.emitted('search')?.[0]).toEqual(['动态规划'])

    vi.advanceTimersByTime(300)
    expect(wrapper.emitted('search')).toHaveLength(1)
  })

  it('清空时同步空值并触发 clear 与搜索', () => {
    const wrapper = mount(AppSearchInput, {
      props: { modelValue: '进程调度' },
      global: plugins(),
    })

    wrapper.findComponent(ElInput).vm.$emit('clear')
    expect(wrapper.emitted('clear')).toHaveLength(1)
    expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([''])
    expect(wrapper.emitted('search')?.at(-1)).toEqual([''])
  })
})

describe('AppPermissionButton', () => {
  it('无权限时禁用按钮', () => {
    const wrapper = mount(AppPermissionButton, {
      props: { permission: 'file:upload' },
      slots: { default: '上传' },
      global: { ...plugins(), stubs: { ElTooltip: { template: '<div><slot /></div>' } } },
    })

    expect(wrapper.find('button').attributes('disabled')).toBeDefined()
  })

  it('拥有权限后可点击', async () => {
    const auth = useAuthStore()
    auth.permissions = ['file:upload']

    const wrapper = mount(AppPermissionButton, {
      props: { permission: ['file:upload', 'file:delete'] },
      slots: { default: '上传' },
      global: { ...plugins(), stubs: { ElTooltip: { template: '<div><slot /></div>' } } },
    })

    await nextTick()
    expect(wrapper.find('button').attributes('disabled')).toBeUndefined()
  })

  it('loading 状态透传到按钮', () => {
    const auth = useAuthStore()
    auth.permissions = ['file:upload']

    const wrapper = mount(AppPermissionButton, {
      props: { permission: 'file:upload', loading: true },
      slots: { default: '上传' },
      global: { ...plugins(), stubs: { ElTooltip: { template: '<div><slot /></div>' } } },
    })

    expect(wrapper.find('button').classes()).toContain('is-loading')
  })
})

describe('AppPageHeader 与 AppSectionCard', () => {
  it('页头渲染标题、说明与右侧操作', () => {
    const wrapper = mount(AppPageHeader, {
      props: { title: '日志审计', description: '集中查询' },
      slots: { actions: '<button class="head-action">刷新</button>' },
    })

    expect(wrapper.text()).toContain('日志审计')
    expect(wrapper.text()).toContain('集中查询')
    expect(wrapper.find('.head-action').exists()).toBe(true)
  })

  it('卡片渲染标题、说明与内容', () => {
    const wrapper = mount(AppSectionCard, {
      props: { title: '今日任务', description: '共 3 条' },
      slots: { default: '<p class="card-body">任务列表</p>' },
    })

    expect(wrapper.text()).toContain('今日任务')
    expect(wrapper.text()).toContain('共 3 条')
    expect(wrapper.find('.card-body').exists()).toBe(true)
  })
})
